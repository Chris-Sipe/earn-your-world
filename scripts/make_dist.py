"""Package everything a release needs into dist/.

Usage: python scripts/make_dist.py   (run after ./gradlew build)

Writes:
  dist/earn-your-world-<version>.jar                   the mod
  dist/Earn-Your-World-<version>+<mc>.mrpack           one-click pack for the Modrinth app
  dist/earn-your-world-lite-<version>+<mc>.zip         the border-only datapack
"""
import hashlib
import json
import re
import shutil
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
props = dict(re.findall(r"^(\w+)\s*=\s*(.+)$", (ROOT / "gradle.properties").read_text(), re.M))
VERSION, MC = props["version"], props["minecraft_version"]
LOADER, FAPI = props["loader_version"], props["fabric_api_version"]


def fabric_api_file():
    query = urllib.parse.urlencode({"game_versions": json.dumps([MC]), "loaders": '["fabric"]'})
    req = urllib.request.Request(f"https://api.modrinth.com/v2/project/fabric-api/version?{query}",
                                 headers={"User-Agent": "earn-your-world-build"})
    versions = json.load(urllib.request.urlopen(req))
    match = next(v for v in versions if v["version_number"] == FAPI)
    f = next(x for x in match["files"] if x["primary"])
    return {
        "path": "mods/" + f["filename"],
        "hashes": {"sha1": f["hashes"]["sha1"], "sha512": f["hashes"]["sha512"]},
        "env": {"client": "required", "server": "required"},
        "downloads": [f["url"]],
        "fileSize": f["size"],
    }


def main():
    dist = ROOT / "dist"
    shutil.rmtree(dist, ignore_errors=True)
    dist.mkdir()
    jar = ROOT / "build" / "libs" / f"earn-your-world-{VERSION}.jar"
    shutil.copy(jar, dist / jar.name)

    index = {
        "formatVersion": 1,
        "game": "minecraft",
        "versionId": VERSION,
        "name": "Earn Your World",
        "summary": "Start on one block in the void. Every advancement reveals more of the world.",
        "files": [fabric_api_file()],
        "dependencies": {"minecraft": MC, "fabric-loader": LOADER},
    }
    pack = dist / f"Earn-Your-World-{VERSION}+{MC}.mrpack"
    with zipfile.ZipFile(pack, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("modrinth.index.json", json.dumps(index, indent=2))
        # Bundled until the mod has its own Modrinth listing; then it moves into "files".
        z.write(jar, f"overrides/mods/{jar.name}")

    lite = dist / f"earn-your-world-lite-{VERSION}+{MC}.zip"
    with zipfile.ZipFile(lite, "w", zipfile.ZIP_DEFLATED) as z:
        for p in sorted((ROOT / "datapack").rglob("*")):
            if p.is_file():
                z.write(p, p.relative_to(ROOT / "datapack").as_posix())

    for p in sorted(dist.iterdir()):
        print(f"{p.name}  {p.stat().st_size} bytes  sha1 {hashlib.sha1(p.read_bytes()).hexdigest()}")


if __name__ == "__main__":
    main()
