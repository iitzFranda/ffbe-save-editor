"""Build and verify the Android debug APK using the installed JDK and SDK."""

import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent
HOME = Path.home()
IS_WINDOWS = os.name == "nt"
BUILD_TOOLS = "35.0.0"
TARGET = "android-36"
OUTPUT = ROOT / "build" / "lapis-editor-debug.apk"


def run(*command, **kwargs):
    subprocess.run([str(argument) for argument in command], check=True, **kwargs)


def main():
    default_sdk = (
        HOME / "AppData" / "Local" / "Android" / "Sdk"
        if IS_WINDOWS else HOME / "Library" / "Android" / "sdk"
    )
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or default_sdk)
    tools = sdk / "build-tools" / BUILD_TOOLS
    android_jar = sdk / "platforms" / TARGET / "android.jar"
    java_home = os.environ.get("JAVA_HOME")
    signing_env = {**os.environ, "LAPIS_DEBUG_STORE_PASSWORD": "android"}

    def java_tool(name):
        return Path(java_home) / "bin" / name if java_home else name

    def sdk_tool(name):
        if IS_WINDOWS:
            extension = ".bat" if name in {"d8", "apksigner"} else ".exe"
            return tools / (name + extension)
        return tools / name

    if not tools.is_dir() or not android_jar.is_file():
        raise SystemExit(f"Android SDK packages required: platforms;{TARGET}, build-tools;{BUILD_TOOLS}. SDK: {sdk}")

    keystore = HOME / ".android" / "debug.keystore"
    if not keystore.exists():
        keystore.parent.mkdir(parents=True, exist_ok=True)
        run(java_tool("keytool"), "-genkeypair", "-keystore", keystore,
            "-storepass:env", "LAPIS_DEBUG_STORE_PASSWORD",
            "-keypass:env", "LAPIS_DEBUG_STORE_PASSWORD", "-alias", "androiddebugkey",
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
        run(sdk_tool("aapt2"), "link", "-I", android_jar, "--manifest",
            ROOT / "AndroidManifest.xml", "-o", unsigned)
        with ZipFile(unsigned, "a") as archive:
            archive.write(work / "classes.dex", "classes.dex")

        aligned = work / "aligned.apk"
        signed = work / "signed.apk"
        run(sdk_tool("zipalign"), "-f", "4", unsigned, aligned)
        run(sdk_tool("apksigner"), "sign", "--ks", keystore, "--ks-key-alias", "androiddebugkey",
            "--ks-pass", "env:LAPIS_DEBUG_STORE_PASSWORD", "--key-pass", "env:LAPIS_DEBUG_STORE_PASSWORD",
            "--out", signed, aligned, env=signing_env)
        run(sdk_tool("apksigner"), "verify", "--verbose", signed)
        signed.replace(OUTPUT)
    print(OUTPUT)


if __name__ == "__main__":
    main()
