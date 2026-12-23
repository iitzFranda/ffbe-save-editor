"""Package the local catalogue and the offline Android save editor."""

import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED
from prepare_catalog import CATALOG

ROOT = Path(__file__).resolve().parent
HOME = Path.home()
IS_WINDOWS = os.name == "nt"
OUTPUT = ROOT / "build" / "lapis-editor-v0.2.0.apk"


def run(*command, **kwargs):
    subprocess.run([str(argument) for argument in command], check=True, **kwargs)


def main():
    default_sdk = (
        HOME / "AppData" / "Local" / "Android" / "Sdk"
        if IS_WINDOWS else HOME / "Library" / "Android" / "sdk"
    )
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or default_sdk)
    tools = next((sdk / "build-tools" / v for v in ("36.0.0", "35.0.0")
                  if (sdk / "build-tools" / v).is_dir()), None)
    android_jar = next((p for version in range(36, 32, -1)
                        if (p := sdk / "platforms" / f"android-{version}" / "android.jar").is_file()), None)
    java_home = os.environ.get("JAVA_HOME")
    signing_env = os.environ.copy()

    def java_tool(name):
        return Path(java_home) / "bin" / name if java_home else name

    def sdk_tool(name):
        if IS_WINDOWS:
            extension = ".bat" if name in {"d8", "apksigner"} else ".exe"
            return tools / (name + extension)
        return tools / name

    if tools is None or not android_jar:
        raise SystemExit(f"Need Android platform 33–36 and build-tools 35.0.0 or 36.0.0 in {sdk}")
    if not CATALOG.is_file():
        raise SystemExit("Run prepare_catalog.py first.")
    if "LAPIS_EDITOR_KEYSTORE" in os.environ:
        keystore = Path(os.environ["LAPIS_EDITOR_KEYSTORE"])
        if not keystore.is_file() or not signing_env.get("LAPIS_EDITOR_PASSWORD"):
            raise SystemExit("Provide the editor signing key and LAPIS_EDITOR_PASSWORD.")
        alias = os.environ.get("LAPIS_EDITOR_ALIAS")
    else:
        keystore = HOME / ".android" / "debug.keystore"
        signing_env["LAPIS_EDITOR_PASSWORD"] = "android"
        alias = "androiddebugkey"
        if not keystore.exists():
            keystore.parent.mkdir(parents=True, exist_ok=True)
            run(java_tool("keytool"), "-genkeypair", "-keystore", keystore,
                "-storepass:env", "LAPIS_EDITOR_PASSWORD",
                "-keypass:env", "LAPIS_EDITOR_PASSWORD", "-alias", alias,
                "-keyalg", "RSA", "-keysize", 2048, "-validity", 10000,
                "-dname", "CN=Android Debug,O=Android,C=US", env=signing_env)

    OUTPUT.parent.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUTPUT.parent) as work:
        work = Path(work)
        class_dir = work / "classes"
        class_dir.mkdir()
        sources = sorted((ROOT / "src").rglob("*.java"))
        run(java_tool("javac"), "--release", "11", "-encoding", "UTF-8",
            "-classpath", android_jar, "-d", class_dir, *sources)

        class_archive = work / "classes.jar"
        with ZipFile(class_archive, "w") as archive:
            for class_file in class_dir.rglob("*.class"):
                archive.write(class_file, class_file.relative_to(class_dir))
        run(sdk_tool("d8"), "--min-api", "30", "--lib", android_jar,
            "--output", work, class_archive)

        unsigned = work / "unsigned.apk"
        compiled = work / "resources.zip"
        run(sdk_tool("aapt2"), "compile", "--dir", ROOT / "res", "-o", compiled)
        run(sdk_tool("aapt2"), "link", "-I", android_jar, "--manifest",
            ROOT / "AndroidManifest.xml", compiled, "-o", unsigned)
        with ZipFile(unsigned, "a") as archive, ZipFile(CATALOG) as catalog:
            archive.write(work / "classes.dex", "classes.dex")
            for name in catalog.namelist():
                if name in ("catalog.tsv", "levels.tsv"):
                    archive.writestr("assets/" + name, catalog.read(name), ZIP_DEFLATED)
                elif name.startswith("icons/") and name.endswith(".webp") and ".." not in name:
                    archive.writestr("assets/" + name, catalog.read(name))

        aligned = work / "aligned.apk"
        signed = work / "signed.apk"
        run(sdk_tool("zipalign"), "-f", "4", unsigned, aligned)
        run(sdk_tool("apksigner"), "sign", "--ks", keystore, *(["--ks-key-alias", alias] if alias else []),
            "--ks-pass", "env:LAPIS_EDITOR_PASSWORD", "--key-pass", "env:LAPIS_EDITOR_PASSWORD",
            "--v4-signing-enabled", "false",
            "--out", signed, aligned, env=signing_env)
        run(sdk_tool("apksigner"), "verify", "--verbose", signed)
        run(sdk_tool("zipalign"), "-c", "4", signed)
        signed.replace(OUTPUT)
    print(OUTPUT)


if __name__ == "__main__":
    main()
