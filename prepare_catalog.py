"""Build a private, offline editor catalogue from the project's r54 inputs."""
import argparse
from collections import Counter, defaultdict
import io
import json
from pathlib import Path
import re
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parent
WORKSPACE = ROOT.parent
R54 = WORKSPACE / "local-assets/offline/r54"
CATALOG = ROOT / "build/r54-catalog.zip"

# type, master table, primary key
TYPES = [(20, "ITEM", "tL6G9egd"), (23, "IMPORTANT_ITEM", "2dfixko3"),
         (22, "MATERIA", "H5jBL0Vf"), (21, "EQUIP_ITEM", "J1YX9kmM"),
         (10, "UNIT", "3HriTp6B")]
TABLES = {t for _, t, _ in TYPES} | {"UNIT_EXP_PATTERN", "ICON"}
ART = re.compile(r"native/common_lang/sd/(item/Ver\d+_item\w*|unit/Ver\d+_unit\d+\w*)\.cpk$")


def index_bundle(bundle):
    """Later packs override earlier revisions of a file, as in the game."""
    tables, art = {}, {}
    for pack in bundle.namelist():
        with bundle.open(pack) as raw, ZipFile(raw) as inner:
            for name in inner.namelist():
                if ART.fullmatch(name):
                    art[name] = pack
                elif name.startswith("static/mst_decoded/F_") and name.endswith("_MST.ndjson"):
                    table = name[len("static/mst_decoded/F_"):-len("_MST.ndjson")]
                    if table in TABLES:
                        tables[table] = (pack, name)
    if tables.keys() != TABLES:
        raise ValueError(f"Missing master tables: {TABLES - tables.keys()}")
    return tables, art


def clean(value):
    return " ".join(re.sub(r"<[^>\n]*>", " ", value or "").split())


def generate(args):
    sys.path[:0] = [str(args.scripts), str(args.data / "deps"),
                    str(WORKSPACE / "local-assets/zh-cn-options/analysis/python")]
    from ffbe_cpk import extract_files_from_cpk, list_cpk_filenames
    from extend_unit_catalog import english_index
    from PIL import Image

    zh = json.loads((args.data / "out/mst-text.json").read_text(encoding="utf8"))
    en = english_index((args.data / "verified-inputs/mst_text.bin").read_bytes())
    CATALOG.parent.mkdir(exist_ok=True)
    with ZipFile(args.bundle) as bundle, TemporaryDirectory(dir=CATALOG.parent) as tmp:
        tables, art = index_bundle(bundle)

        def rows(table):
            pack, name = tables[table]
            with bundle.open(pack) as raw, ZipFile(raw) as inner, inner.open(name) as stream:
                yield from map(json.loads, stream)

        icons = {r["0HUPxDf1"]: r["qtkvrS60"] for r in rows("ICON")}
        patterns = defaultdict(dict)
        for r in rows("UNIT_EXP_PATTERN"):
            patterns[r["0W7g6YXS"]][int(r["7wV3QZ80"])] = int(r["93fnYUJG"])
        xp = []
        for pattern, curve in patterns.items():
            total = 0
            values = [0]
            for level in range(2, max(curve) + 1):
                if level not in curve or curve[level] < 0:
                    break
                total += curve[level]
                values.append(total)
            xp.append("\t".join([pattern, *map(str, values)]))

        entries = {}
        for kind, table, field in TYPES:
            for row in rows(table):
                ident = row[field]
                key = f"MST_{table}_NAME_{ident}"
                title, english = clean(zh.get(key)), clean(en.get(key))
                if not (ident.isdecimal() and int(ident) > 0 and (title or english)):
                    continue
                if (kind, ident) in entries:
                    raise ValueError(f"Duplicate ID: {kind}/{ident}")
                if kind == 10:
                    cap = int(row["aU3o2D4t"])
                    pattern = row["0W7g6YXS"]
                    # Pots, doors and cactuars share a series icon ID, but r54 ships
                    # distinct thumbnails per grade. Use the actual material's master ID.
                    material = (ident.startswith("90") and row.get("2odVXyT8") == "1"
                                and row.get("27GkYdEu") in {"9", "12", "13"})
                    icon = f"unit_icon_{ident if material else row['woghJa61']}.png"
                    detail = f"{row['9fW0TePj']}★" if row["9fW0TePj"] != "7" or row.get("JPW8Vs40", "0") == "0" else "NV"
                else:
                    cap = int(row.get("Do3sv8yH" if kind == 23 else "9J6uRe8f") or 0)
                    pattern = ""
                    icon = icons.get(row.get("0HUPxDf1"), "")
                    detail = clean(zh.get(f"MST_{table}_SHORTDESCRIPTION_{ident}"))
                entries[kind, ident] = [str(kind), ident, title or english, english, str(cap),
                                        pattern, detail, icon.lower()]

        wanted = {row[-1] for row in entries.values()} - {""}
        found = set()
        out = Path(tmp) / "catalog.zip"
        with ZipFile(out, "w", ZIP_DEFLATED) as result:
            # Retain only small thumbnails. The game's archive files stay outside the editor.
            for file, pack in reversed(list(art.items())):
                path = Path(tmp) / "art.cpk"
                with bundle.open(pack) as raw, ZipFile(raw) as inner:
                    path.write_bytes(inner.read(file))
                needed = (wanted - found) & list_cpk_filenames(path)
                for name, blob in sorted(extract_files_from_cpk(path, needed).items()):
                    if not re.fullmatch(r"[a-z0-9_.-]+\.png", name):
                        continue
                    try:
                        with Image.open(io.BytesIO(blob)) as source:
                            source.thumbnail((96, 96), Image.Resampling.LANCZOS)
                            icon = source.convert("RGBA")
                    except OSError:
                        # A few r54 entries have a PNG suffix but no readable thumbnail.
                        continue
                    data = io.BytesIO()
                    icon.save(data, format="WEBP", quality=90, method=3)
                    result.writestr("icons/" + name[:-4] + ".webp", data.getvalue())
                    found.add(name)
            missing = Counter()
            lines = []
            for (kind, ident), row in entries.items():
                if row[-1] not in found:
                    row[-1] = ""
                    missing[kind] += 1
                else:
                    row[-1] = row[-1][:-4]
                lines.append("\t".join(row))
            if len(lines) < 15000 or len(found) < 3000:
                raise ValueError("Incomplete r54 catalogue or artwork")
            result.writestr("catalog.tsv", "\n".join(lines))
            result.writestr("levels.tsv", "\n".join(xp))
        out.replace(CATALOG)
        print("Entries", Counter(k for k, _ in entries), "Icons", len(found),
              "Fallback rows", dict(missing), "Curves", len(patterns))
        print(CATALOG, CATALOG.stat().st_size)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bundle", type=Path, default=R54 / "phone/Exvius-r54-full.zip")
    parser.add_argument("--data", type=Path, default=R54 / "development/zh-units")
    parser.add_argument("--scripts", type=Path, default=WORKSPACE / "FFBE_localization/scripts")
    generate(parser.parse_args())
