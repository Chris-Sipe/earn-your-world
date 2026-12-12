"""Check scouted seeds in real worlds and write the ones that pass to src/main/resources/eyw/seeds.json.

Usage: python scripts/verify_seeds.py <eyw-scout.tsv> [more.tsv ...] [--keep] [--jobs N] [--out FILE]

Seeds come from `/eyw scout <count>` on a dev server (`./gradlew runServer`), which appends to run/eyw-scout.tsv.
Each complete one gets a new world here; it is kept when the full report (blocks counted) still says that only
nether/fast_travel is out of reach. About a minute per seed. --keep adds to the seeds already in the list
instead of replacing it. --jobs runs that many servers at once, each in its own folder run/verify-<n>.
The list in the source tree is only written at the end, and after every 25 seeds as a checkpoint.
--out writes the result to FILE and leaves the shipped list alone, for checking the list again after the
requirements change: `--out` with a file made from seeds.json and no --keep.
"""
import json
import pathlib
import queue
import re
import shutil
import subprocess
import sys
import threading

ROOT = pathlib.Path(__file__).resolve().parent.parent
SEEDS = ROOT / "src" / "main" / "resources" / "eyw" / "seeds.json"
RUN = ROOT / "run"
CANDIDATES = RUN / "verify-candidates.json"
ALLOWED_MISSING = {"nether/fast_travel"}


def write(seeds, path=SEEDS):
    lines = ",\n".join(f'    ["{seed}", {x}, {z}]' for seed, x, z in seeds)
    path.write_text(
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


def prepare(job):
    """A run folder for one worker: the dev server's settings on a port of its own."""
    folder = RUN / f"verify-{job}"
    # Start clean: a run that was killed can leave half-written files that stop every later server in this folder.
    shutil.rmtree(folder, ignore_errors=True)
    folder.mkdir(parents=True, exist_ok=True)
    shutil.copy(RUN / "eula.txt", folder / "eula.txt")
    if (RUN / "config").exists():
        shutil.copytree(RUN / "config", folder / "config", dirs_exist_ok=True)
    text = (RUN / "server.properties").read_text(encoding="utf-8")
    text = re.sub(r"(?m)^server-port=.*$", f"server-port={25600 + job}", text)
    (folder / "server.properties").write_text(text, encoding="utf-8")
    return folder


def check(seed, folder):
    props = folder / "server.properties"
    text = props.read_text(encoding="utf-8")
    props.write_text(re.sub(r"(?m)^level-seed=.*$", f"level-seed={seed}", text), encoding="utf-8")
    shutil.rmtree(folder / "world", ignore_errors=True)
    gradlew = "gradlew.bat" if sys.platform == "win32" else "./gradlew"
    process = subprocess.Popen(
        [str(ROOT / gradlew), "runServer", "--console=plain", f"-PeywRunDir={folder.relative_to(ROOT).as_posix()}",
         f"-PeywCandidateSeeds={CANDIDATES.as_posix()}"],
        cwd=ROOT, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace", shell=sys.platform == "win32",
    )
    lines = []
    stopped = threading.Event()

    def stop():
        if not stopped.is_set():
            stopped.set()
            try:
                process.stdin.write("stop" + chr(10))
                process.stdin.flush()
            except OSError:
                pass

    for line in process.stdout:
        lines.append(line)
        # The report comes a few seconds after the server is up, later still on a busy machine, so stopping at the
        # ready line can cut it off. Stop at the report; the ready line only starts a timer in case none comes.
        if "advancements are reachable" in line or "Failed to start" in line:
            stop()
        elif "Done (" in line:
            timer = threading.Timer(90, stop)
            timer.daemon = True
            timer.start()
    process.wait()
    log = "".join(lines)
    count = re.search(r"From this centre (\d+) of (\d+) advancements are reachable", log)
    start = re.search(r"New world starts on the column at x=(-?\d+), z=(-?\d+)", log)
    if "on the verified list" not in log or not count or not start:
        # Keep the output: this is a failed run, not a verdict on the seed.
        (RUN / f"verify-failed-{seed}.log").write_text(log, encoding="utf-8")
        return None, "world was not created as expected"
    missing = set()
    reasons = []
    for found in re.finditer(r"Out of reach: (.*?) \((.*)\)\s*$", log, re.MULTILINE):
        names = set(found.group(1).split(", "))
        missing.update(names)
        if names - ALLOWED_MISSING:
            reasons.append(f"{len(names)} for want of {found.group(2)}")
    extra = sorted(missing - ALLOWED_MISSING)
    summary = f"{count.group(1)}/{count.group(2)} at x={start.group(1)}, z={start.group(2)}"
    return not extra, summary + (" missing " + ", ".join(extra) + " | " + "; ".join(reasons) if extra else "")


def main():
    argv = sys.argv[1:]
    jobs = 1
    if "--jobs" in argv:
        at = argv.index("--jobs")
        jobs = max(1, int(argv[at + 1]))
        del argv[at:at + 2]
    out = SEEDS
    if "--out" in argv:
        at = argv.index("--out")
        out = pathlib.Path(argv[at + 1]).resolve()
        del argv[at:at + 2]
    args = [a for a in argv if a != "--keep"]
    if not args:
        sys.exit(__doc__)
    kept = []
    if "--keep" in argv and SEEDS.exists():
        kept = [(int(s), x, z) for s, x, z in json.loads(SEEDS.read_text(encoding="utf-8"))["seeds"]]
    todo = [c for c in candidates(args) if c[0] not in {k[0] for k in kept}]
    print(f"{len(todo)} candidate(s) to check, {len(kept)} already kept", flush=True)
    # Compile once here: several servers starting at the same moment would otherwise all try to, and trip over each other.
    gradlew = "gradlew.bat" if sys.platform == "win32" else "./gradlew"
    subprocess.run([str(ROOT / gradlew), "classes", "-q"], cwd=ROOT, check=True, shell=sys.platform == "win32")
    # A candidate has to be known to the mod for its world to start at the scouted centre.
    write(todo, CANDIDATES)
    work = queue.Queue()
    for candidate in todo:
        work.put(candidate)
    lock = threading.Lock()
    done = [0]

    def worker(job):
        folder = prepare(job)
        while True:
            try:
                candidate = work.get_nowait()
            except queue.Empty:
                return
            try:
                ok, summary = check(candidate[0], folder)
                if ok is None:
                    # The server never got as far as a verdict (a build hiccup, a port still closing): once more.
                    ok, summary = check(candidate[0], folder)
            except Exception as error:  # one broken run must not end the sweep
                ok, summary = None, f"check failed: {error}"
            with lock:
                done[0] += 1
                print(f"[{done[0]}/{len(todo)}] {candidate[0]}: {'kept' if ok else 'dropped'} ({summary})", flush=True)
                if ok:
                    kept.append(candidate)
                if done[0] % 25 == 0:
                    write(kept, out)

    threads = [threading.Thread(target=worker, args=(job,)) for job in range(min(jobs, max(1, len(todo))))]
    try:
        for thread in threads:
            thread.start()
        for thread in threads:
            thread.join()
    finally:
        with lock:
            write(kept, out)
    print(f"{len(kept)} seed(s) in {out}")


if __name__ == "__main__":
    main()
