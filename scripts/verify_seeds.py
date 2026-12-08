"""Check scouted seeds in real worlds and write the ones that hold up to src/main/resources/eyw/seeds.json.

Usage: python scripts/verify_seeds.py <eyw-scout.tsv> [more.tsv ...] [--keep]

Seeds come from `/eyw scout <count>` on a dev server (`./gradlew runServer`), which appends to run/eyw-scout.tsv.
The scout judges a seed from its noise alone and estimates structures, so each candidate is then given a real world
here: the dev server creates it, the full feasibility pass runs, and the seed is kept only if nothing but
nether/fast_travel is out of reach. About a minute per seed. --keep adds to the seeds already in the list
instead of starting it again. Run after a game update: world generation changes move everything.
"""
import json
import pathlib
import re
import shutil
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SEEDS = ROOT / "src" / "main" / "resources" / "eyw" / "seeds.json"
RUN = ROOT / "run"
ALLOWED_MISSING = {"nether/fast_travel"}


def write(seeds):
    lines = ",\n".join(f'    ["{seed}", {x}, {z}]' for seed, x, z in seeds)
    SEEDS.write_text(
        '{\n  "_comment": "Seeds with a centre from which every advancement but nether/fast_travel is in reach. '
        'Made by scripts/verify_seeds.py; each entry is seed, x, z.",\n  "seeds": [\n' + lines + "\n  ]\n}\n",
        encoding="utf-8", newline="\n",
    )


def candidates(paths):
    out = {}
    for path in paths:
        for line in pathlib.Path(path).read_text(encoding="utf-8").splitlines():
            cols = line.split("\t")
            if len(cols) >= 7 and int(cols[3]) > 0 and (len(cols) < 8 or not cols[7].strip()):
                out[int(cols[0])] = (int(cols[0]), int(cols[1]), int(cols[2]))
    return list(out.values())


def check(seed):
    props = RUN / "server.properties"
    text = props.read_text(encoding="utf-8")
    props.write_text(re.sub(r"(?m)^level-seed=.*$", f"level-seed={seed}", text), encoding="utf-8")
    shutil.rmtree(RUN / "world", ignore_errors=True)
    gradlew = "gradlew.bat" if sys.platform == "win32" else "./gradlew"
    process = subprocess.Popen(
        [str(ROOT / gradlew), "runServer", "--console=plain"], cwd=ROOT, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace", shell=sys.platform == "win32",
    )
    lines = []
    for line in process.stdout:
        lines.append(line)
        # A stop sent before the server is up is lost, so wait for its ready line.
        if "Done (" in line or "Failed to start" in line:
            process.stdin.write("stop" + chr(10))
            process.stdin.flush()
    process.wait()
    log = "".join(lines)
    count = re.search(r"From this centre (\d+) of (\d+) advancements are reachable", log)
    start = re.search(r"New world starts on the column at x=(-?\d+), z=(-?\d+)", log)
    if "on the verified list" not in log or not count or not start:
        return False, "world was not created as expected"
    missing = set()
    for found in re.finditer(r"Out of reach: (.*?) \(", log):
        missing.update(found.group(1).split(", "))
    extra = sorted(missing - ALLOWED_MISSING)
    summary = f"{count.group(1)}/{count.group(2)} at x={start.group(1)}, z={start.group(2)}"
    return not extra, summary + (" missing " + ", ".join(extra) if extra else "")


def main():
    args = [a for a in sys.argv[1:] if a != "--keep"]
    if not args:
        sys.exit(__doc__)
    kept = []
    if "--keep" in sys.argv and SEEDS.exists():
        kept = [(int(s), x, z) for s, x, z in json.loads(SEEDS.read_text(encoding="utf-8"))["seeds"]]
    todo = [c for c in candidates(args) if c[0] not in {k[0] for k in kept}]
    original = (RUN / "server.properties").read_text(encoding="utf-8")
    print(f"{len(todo)} candidate(s) to check, {len(kept)} already kept")
    try:
        for i, candidate in enumerate(todo, 1):
            # The seed has to be on the list for the world to start at the scouted centre.
            write(kept + [candidate])
            ok, summary = check(candidate[0])
            print(f"[{i}/{len(todo)}] {candidate[0]}: {'kept' if ok else 'dropped'} ({summary})", flush=True)
            if ok:
                kept.append(candidate)
    finally:
        write(kept)
        (RUN / "server.properties").write_text(original, encoding="utf-8")
    print(f"{len(kept)} seed(s) in {SEEDS.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
