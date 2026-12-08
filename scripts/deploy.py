"""Build the mod and drop it straight into the Modrinth app instance, so testing a change is: run this, press Play.

Usage: python scripts/deploy.py [--instance NAME]

The jar gets a build stamp in its version (0.1.0+b1208.0131). The advancement list screen shows it in the corner, so
it is easy to confirm which build the game is running. Worlds in the instance are left alone.
"""
import argparse
import datetime
import os
import pathlib
import shutil
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--instance", default=None, help="Modrinth instance folder name; default: the one that already holds the mod")
    args = parser.parse_args()

    profiles = pathlib.Path(os.environ["APPDATA"]) / "ModrinthApp" / "profiles"
    if args.instance:
        mods = profiles / args.instance / "mods"
    else:
        found = [p for p in profiles.glob("*/mods") if list(p.glob("earn-your-world-*.jar"))]
        if len(found) != 1:
            print(f"Expected one Modrinth instance with the mod, found {len(found)}. Pass --instance NAME.")
            return 1
        mods = found[0]
    if not mods.is_dir():
        print(f"No mods folder at {mods}")
        return 1

    base = next(line.split("=", 1)[1].strip() for line in (ROOT / "gradle.properties").read_text().splitlines() if line.startswith("version="))
    version = f"{base}+b{datetime.datetime.now():%m%d.%H%M}"
    gradlew = str(ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew"))
    # Compile and package only; the game tests are for before a commit, not for every try.
    subprocess.run([gradlew, "jar", "-q", f"-Pversion={version}"], cwd=ROOT, check=True)
    jar = ROOT / "build" / "libs" / f"earn-your-world-{version}.jar"

    try:
        for old in mods.glob("earn-your-world-*.jar"):
            old.unlink()
    except PermissionError:
        print("The game is still running and has the old jar open. Close Minecraft and run this again.")
        return 1
    shutil.copy2(jar, mods / jar.name)
    print(f"Installed build {version} into '{mods.parent.name}'. Press Play in the Modrinth app.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
