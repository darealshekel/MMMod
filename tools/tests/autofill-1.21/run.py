"""Run the 1.21 integrated-client shulker checks. Supply the cached Gradle executable and JDK 21."""
import argparse
import os
from pathlib import Path
import subprocess
import uuid


HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[2] / "versions" / "1.21-fabric"
CASES = ("OFF_BOX", "OFF_CHEST", "ON_CHEST", "SKIP_LIGHT_BLUE", "DEPOSIT", "PARTIAL", "FULL", "UNSOLICITED")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gradle", type=Path, required=True)
    parser.add_argument("--java-home", type=Path, required=True)
    parser.add_argument("--timeout", type=int, default=480)
    args = parser.parse_args()
    relative = "build/autofill-smoke/" + uuid.uuid4().hex
    root = PROJECT / relative
    if not root.resolve().is_relative_to((PROJECT / "build").resolve()):
        raise SystemExit("Unsafe smoke root")
    root.mkdir(parents=True, exist_ok=False)
    (root / "hosts").write_text("127.0.0.1 localhost\n::1 localhost\n", encoding="ascii")
    env = dict(os.environ, JAVA_HOME=str(args.java_home.resolve()),
               PATH=str(args.java_home.resolve() / "bin") + os.pathsep + os.environ["PATH"],
               MMM_COLLECTIONS_LIVE="false", MMM_LEADERBOARD_LIVE="false",
               JAVA_TOOL_OPTIONS="-XX:ActiveProcessorCount=2")
    command = [str(args.gradle.resolve()), "--offline", "--no-daemon", "--console=plain",
               "--max-workers=1", "-Dorg.gradle.jvmargs=-Xmx1536m -XX:ActiveProcessorCount=2",
               "-I", str(HERE / "init.gradle"), "-PsmokeTest", "-PsmokeRunRoot=" + relative, "runClient"]
    print("Smoke evidence:", root, flush=True)
    with (root / "gradle.log").open("w", encoding="utf-8") as log:
        proc = subprocess.Popen(command, cwd=PROJECT, env=env, stdout=log, stderr=subprocess.STDOUT)
        try:
            status = proc.wait(timeout=args.timeout)
        except (subprocess.TimeoutExpired, KeyboardInterrupt):
            if os.name == "nt":
                subprocess.run(["taskkill", "/PID", str(proc.pid), "/T", "/F"], check=False)
            else:
                proc.kill()
            proc.wait()
            raise
    report = root / "game" / "autofill-result.txt"
    lines = report.read_text(encoding="utf-8").splitlines() if report.is_file() else []
    print("\n".join(lines))
    if status or lines != ["PASS " + case for case in CASES] + ["PASS AUTOFILL_1_21"]:
        raise SystemExit(f"Smoke failed (Gradle exit {status}); inspect {root}")


if __name__ == "__main__":
    main()
