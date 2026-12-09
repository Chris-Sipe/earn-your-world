"""Scout seeds in rounds and check each round's hits in real worlds, so the list grows while the sweep runs.

Usage: python scripts/sweep.py <rounds> <seeds per round> [--jobs N]

Each round starts the dev server, runs `/eyw scout`, stops it, then hands the round's file to verify_seeds.py
with --keep. Stopping the sweep loses only the round in progress. Round files are kept in run/sweep/.
"""
import pathlib
import subprocess
import sys
import time

ROOT = pathlib.Path(__file__).resolve().parent.parent
RUN = ROOT / "run"


def scout(count):
    out = RUN / "eyw-scout.tsv"
    out.unlink(missing_ok=True)
    gradlew = "gradlew.bat" if sys.platform == "win32" else "./gradlew"
    process = subprocess.Popen(
        [str(ROOT / gradlew), "runServer", "--console=plain"], cwd=ROOT, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace", shell=sys.platform == "win32",
    )
    finished = f"Scouted {count} of {count} seeds"
    asked = False
    for line in process.stdout:
        if "Done (" in line and not asked:
            asked = True
            process.stdin.write(f"eyw scout {count}\n")
            process.stdin.flush()
        elif finished in line or "Failed to start" in line:
            print(line.strip(), flush=True)
            process.stdin.write("stop\n")
            process.stdin.flush()
    process.wait()
    return out


def main():
    argv = sys.argv[1:]
    jobs = "8"
    if "--jobs" in argv:
        at = argv.index("--jobs")
        jobs = argv[at + 1]
        del argv[at:at + 2]
    if len(argv) != 2:
        sys.exit(__doc__)
    rounds, count = int(argv[0]), int(argv[1])
    keep = RUN / "sweep"
    keep.mkdir(parents=True, exist_ok=True)
    for index in range(1, rounds + 1):
        print(f"Round {index} of {rounds}: scouting {count} seeds", flush=True)
        scouted = scout(count)
        if not scouted.exists():
            sys.exit("The scout wrote nothing; see run/logs/latest.log")
        target = keep / f"round-{time.strftime('%Y%m%d-%H%M%S')}.tsv"
        scouted.replace(target)
        subprocess.run([sys.executable, "-u", str(ROOT / "scripts" / "verify_seeds.py"), str(target), "--keep", "--jobs", jobs],
            cwd=ROOT, check=True)
        print(f"Round {index} of {rounds} done", flush=True)


if __name__ == "__main__":
    main()
