"""Generate a synthetic archive, run the Java editor core and compare every field."""
from pathlib import Path
import hashlib
import json
import os
import subprocess
import zipfile
import sys

ROOT = Path(__file__).resolve().parents[1]
CHECK = ROOT / "build/check-020"
DEMO = CHECK / "ExviusDemo.zip"
OUTPUT = CHECK / "Edited.zip"


def fixture():
    def unit(number, master):
        return dict(instance_id=str(number), master_id=str(master), level=2, exp=3, total_exp=13,
                    lb_level=1, lb_exp=0, nv_ex_level=0, equipment={}, materia=[], storage_state=0)

    roster = [unit(10001, 100000102), unit(10002, 100000202), unit(10003, 810002007),
              unit(10004, 100000102)]
    roster[0].update(equipment={"1": "302000100", "3": "404000200"},
                     shift_equipment={"1": "302000100", "2": "302000100"},
                     materia=["504010010", "0"], shift_materia=["504010010"])
    roster[1]["equipment"] = {"1": "302000100"}
    inventory = dict(
        items=[dict(item_id=i, item_type=k, count=n) for k, i, n in [
            (20, 101000100, 12), (20, 101000200, 8), (20, 101000300, 4), (20, 101000400, 36),
            (20, 101001200, 3), (20, 290050200, 15), (20, 882000325, 50),
            (23, 180, 10), (22, 504010010, 1), (55, 180, 7)]],
        equipment=[{"item_id": 406000100, "count": 5}],
        carry_items=[{"disp_order": 1, "item_id": 101000100, "count": 3}])
    return dict(version=1, meta={"untouched": [1, False, None, "多语言"]},
                identity={"handle_name": "Rain"}, rank={"level": 24},
                currencies={"lapis_free": 12500, "lapis_paid": 77, "gil": 360000, "friend_point": 4567},
                inventory=inventory, roster=roster, party={"active_deck": 0}, progress={"switches": [3, 5]})


def write(path, data, corrupt=False):
    entries = {"campaign.json": json.dumps(data, ensure_ascii=False).encode(),
               "client/gamedata.xml": b'<?xml version="1.0"?><map/>',
               "client/LKCBK.dat": bytes(range(128))}
    meta = {k: {"sha256": hashlib.sha256(v).hexdigest(), "length": len(v)} for k, v in entries.items()}
    meta["client/auth.xml"] = None
    if corrupt:
        meta["client/gamedata.xml"]["length"] = 0
    manifest = dict(game="exvius.offline", format="exvius-save-1", entries=meta, profile_name="QA")
    with zipfile.ZipFile(path, "w") as archive:
        for k, v in {"manifest.json": json.dumps(manifest), **entries}.items():
            # Fixed timestamps let device round trips compare the original byte for byte.
            archive.writestr(zipfile.ZipInfo(k), v, compress_type=zipfile.ZIP_DEFLATED)


def check_copy(path, expected, original=DEMO):
    with zipfile.ZipFile(original) as source, zipfile.ZipFile(path) as out:
        assert source.namelist() == out.namelist() and out.testzip() is None
        old = json.loads(source.read("manifest.json"))
        new = json.loads(out.read("manifest.json"))
        raw = out.read("campaign.json")
        old["entries"]["campaign.json"].update(length=len(raw), sha256=hashlib.sha256(raw).hexdigest())
        assert old == new
        for name in out.namelist():
            if name not in ("campaign.json", "manifest.json"):
                assert source.read(name) == out.read(name)
        assert json.loads(raw) == expected


def main():
    CHECK.mkdir(exist_ok=True, parents=True)
    write(DEMO, fixture())
    write(CHECK / "Damaged.zip", fixture(), corrupt=True)
    with zipfile.ZipFile(CHECK / "Resource.zip", "w") as wrong:
        wrong.writestr("r54/data-001.zip", b"not a save")
    duplicate = fixture()
    duplicate["inventory"]["items"].append(duplicate["inventory"]["items"][0])
    write(CHECK / "Duplicate.zip", duplicate)
    minimal = fixture()
    minimal["inventory"] = {}
    minimal["roster"] = []
    write(CHECK / "Empty.zip", minimal)
    populated = fixture()
    populated["exvius_unit_points"] = {"banks": {"0": {"jWS57HG3": "321", "extra": 99},
                                                  "207002407": {"jWS57HG3": 987}}, "other": True}
    write(CHECK / "PointBanks.zip", populated)
    jar = Path(os.environ.get("ANDROID_JSON_JAR", ROOT / "build/release-010/android-json.jar")).resolve()
    if not jar.is_file():
        sys.exit("Set ANDROID_JSON_JAR to the Android org.json implementation.")
    package = "dev.fangda.lapiseditor"
    sources = ROOT / "src" / package.replace(".", "/")
    original = DEMO.read_bytes()
    subprocess.run(["javac", "--release", "11", "-encoding", "UTF-8", "-classpath", str(jar),
                    "-d", str(CHECK), *(str(sources / f"{name}.java") for name in
                    ("Catalog", "Enhancement", "EditSession", "SaveArchive")), str(ROOT / "tests/EditorTest.java")], check=True)
    subprocess.run(["java", "-ea", "-cp", os.pathsep.join([str(CHECK), str(jar)]),
                    package + ".EditorTest"], check=True, cwd=CHECK)
    assert original == DEMO.read_bytes()
    expected = fixture()
    expected["currencies"].update(lapis_free=1000000, gil=888)
    bag = expected["inventory"]
    bag["items"][0]["count"] = 65
    bag["items"][7]["count"] = 23
    bag["items"][8]["count"] = 2
    bag["items"].append(dict(item_id=250001100, count=4, item_type=20))
    bag["equipment"][0]["count"] = 0
    bag["equipment"].append(dict(item_id=302000100, count=4))
    expected["roster"][0].update(level=3, exp=0, total_exp=58)
    check_copy(OUTPUT, expected)
    material = fixture()
    material["exvius_unit_points"] = {"banks": {"0": {
        "XeRVw3s2": 100000, "jWS57HG3": 200000, "LD4UJaf0": 50, "ui34MYgo": 15,
        "5sNq90o6": 10, "0xgsDY9E": 10, "VSL4Wj9z": 10, "y7Z5AmhC": 10, "h5s68EtJ": 30,
        "eu2DXK4I": 10, "8RUQtk4i": 5, "8cj19yhb": 5, "rjK5oB1H": 5, "16NCtrGw": 5}}}
    check_copy(CHECK / "Materials.zip", material)
    populated["exvius_unit_points"]["banks"]["0"]["jWS57HG3"] = "0"
    check_copy(CHECK / "Zeroed.zip", populated, CHECK / "PointBanks.zip")
    print("All 14 material balances, ZIP/linked mode, other banks and unchanged roster OK.")
    print("Round trip OK. All untouched fields, ZIP members, lengths and hashes match.")


if __name__ == "__main__":
    main()
