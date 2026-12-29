"""Run the offline Windows CI matrix. See --help for local toolchain overrides."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from zipfile import BadZipFile, ZipFile


ROOT = Path(__file__).resolve().parents[1]
HOME = Path(os.environ.get("MMM_GRADLE_HOME", ROOT / ".gradle/verify-anti-flc"))
SCOOP = Path.home() / "scoop/apps"
IDS = [row["id"] for row in json.loads((ROOT / "versions.json").read_text())]
POLICY = "com.mmm.tracker.SourceTotalPolicy"


def disassemble(java, artifact, caller, verbose=False):
    return subprocess.run([str(Path(java) / "bin/javap.exe"), "-classpath", str(artifact),
                           "-p", "-v" if verbose else "-c", caller], capture_output=True,
                          text=True, errors="replace", check=True).stdout


def verify_mixin(java, artifact, target):
    legacy = target.endswith("-liteloader")
    mixin = "com.mmm." + ("legacy.mixin.LegacyMiningMixin" if legacy else "mixin.ClientPlayerInteractionManagerMixin")
    with ZipFile(artifact) as jar:
        metadata = json.loads(jar.read("litemod.json" if legacy else "fabric.mod.json"))
        configs = metadata["mixinConfigs" if legacy else "mixins"]
        registered = set()
        for entry in configs:
            if isinstance(entry, dict) and entry.get("environment") == "server":
                continue
            config = json.loads(jar.read(entry if isinstance(entry, str) else entry["config"]))
            for role in ("client", "mixins"):
                registered.update(config["package"] + "." + name for name in config.get(role, []))
    if mixin not in registered:
        raise ValueError(f"{artifact.name}: loader metadata does not register {mixin}")
    hand = "com.mmm." + ("legacy.visual." if legacy else "") + "mixin.HandViewMixin"
    if hand not in registered or "Method com/mmm/feature/HandView.scale:" not in disassemble(java, artifact, hand):
        raise ValueError(f"{artifact.name}: missing registered hand scaling hook")
    if not legacy:
        recorder = "com.mmm.flight.FlightRecorder"
        if (recorder not in metadata["entrypoints"]["client"] or
                "Method com/mmm/tracker/MiningStats.setSessionObserver:" not in disassemble(java, artifact, recorder)):
            raise ValueError(f"{artifact.name}: missing session recorder entrypoint")
    ack = "com.mmm." + ("legacy.mixin.LegacyBreakAckMixin" if legacy else "mixin.ClientWorldMixin")
    if ack not in registered or not re.search(
            r"(?m)^\s*\d+: invokestatic\s+#\d+\s+// Method com/mmm/timer/MmmBlockBreakDetector\.acknowledged:",
            disassemble(java, artifact, ack)):
        raise ValueError(f"{artifact.name}: missing registered server acknowledgment hook {ack}")
    methods = re.split(r"(?m)^  (?=(?:public|private|protected) )", disassemble(java, artifact, mixin, True))
    paired = legacy or target in ("1.21-fabric", "1.21.10-fabric", "1.21.11-fabric")
    hooks = [("HEAD", "beginBreak" if paired else "trackAttack"),
             ("RETURN", "completeBreak" if paired else "localBreakCompleted")]
    for at, method in hooks:
        call = rf"(?m)^\s*\d+: invokestatic\s+#\d+\s+// Method com/mmm/timer/MmmBlockBreakDetector\.{method}:"
        if not any(re.search(call, body) and "org.spongepowered.asm.mixin.injection.Inject(" in body
                   and f'value="{at}"' in body and (at != "RETURN" or "CallbackInfoReturnable.getReturnValueZ:()Z" in body)
                   for body in methods):
            raise ValueError(f"{artifact.name}: missing {mixin} {at} injection calling {method}")


def verify_calls(java, artifact, legacy):
    stats = "tracker.MiningStats"
    detector = "timer.MmmBlockBreakDetector"
    held = "tracker.FastLeftClickHeldItem"
    guard = "tracker.FastLeftClickGuard"
    edges = [(stats, guard if legacy else held, "blocksMining"),
             (detector, stats if legacy else held, "blocksCurrentBreak" if legacy else "blocksMining"),
             (guard, "tracker.FastLeftClickPolicy", "skipsBreak"), (detector, stats, "recordBlockMined")]
    if not legacy:
        edges.append((held, guard, "blocksMining"))
    capture = "flight/FlightRecorder" if legacy else "tracker/MiningStats$SessionObserver"
    stats_code = disassemble(java, artifact, "com.mmm." + stats)
    for hook in ("record", "reset", "checkpoint", "restore", "finish"):
        if f"Method com/mmm/{capture}.{hook}:" not in stats_code:
            raise ValueError(f"{artifact.name}: MiningStats missing {capture}.{hook}")
    for caller, callee, method in edges:
        instructions = stats_code if caller == stats else disassemble(java, artifact, "com.mmm." + caller)
        owner = callee.replace(".", "/")
        call = rf"^\s*\d+: invokestatic\s+#\d+\s+// Method com/mmm/{owner}\.{method}:"
        if not re.search(call, instructions, re.MULTILINE):
            raise ValueError(f"{artifact.name}: no call from {caller} to {callee}.{method}")


def java_home(target):
    jv = "26" if target.startswith("26.") else "21"
    return os.getenv("JAVA_HOME_" + jv) or str(
        Path("C:/Program Files/Java/jdk-26") if jv == "26" else SCOOP / "temurin21-jdk/current")


def toolchain(target):
    legacy = target.endswith("-liteloader")
    modern = target.startswith("26.")
    gv = "8.7" if legacy else "9.7.0" if modern else "9.4.1"
    if target in ("26.4-fabric", "26.4.1-fabric"):
        gv = "9.9.0"
    jv = "26" if modern else "21"
    launchers = [SCOOP / "gradle" / gv / "bin/gradle.bat"]
    distro = SCOOP / "gradle/current/.gradle/wrapper/dists" / f"gradle-{gv}-bin"
    launchers.extend(distro.glob(f"*/gradle-{gv}/bin/gradle.bat"))
    if target in ("26.4-fabric", "26.4.1-fabric"):
        launchers.append(ROOT / "versions" / target / "gradlew.bat")
    if legacy:
        launchers.append(ROOT.parent / "MMMod-1.12.2-LiteLoader-v1.0.20/tools/gradle-8.7/bin/gradle.bat")
    gradle = os.getenv("GRADLE_" + gv.replace(".", "_")) or next(
        (str(path) for path in launchers if path.is_file()), None)
    java = java_home(target)
    if not gradle or not Path(gradle).is_file():
        raise ValueError(f"Missing Gradle {gv} launcher")
    if not all((Path(java) / "bin" / tool).is_file() for tool in ("java.exe", "javac.exe", "javap.exe")):
        raise ValueError(f"Missing JDK {jv} under {java}")
    return gradle, java


def legacy_client():
    client = HOME / "caches/fabric-loom/1.12.2/minecraft-client.jar"
    if hashlib.sha1(client.read_bytes()).hexdigest() != "0f275bc1547d01fa5f56ba34bdc87d981ee12daf":
        raise ValueError("Cached official 1.12.2 client SHA-1 mismatch")
    return client


def preflight(target):
    gradle, java = toolchain(target)
    mc = target.split("-")[0]
    cache = HOME / "caches"
    required = [cache / "modules-2/files-2.1", cache / "fabric-loom" / mc]
    if target.endswith("-liteloader"):
        required.append(cache / "unimined")
        legacy_client()
    for path in required:
        if not path.is_dir():
            raise ValueError(f"Missing dependency cache: {path}")
    return f"{gradle} | {java} | {cache}"


def run(target, log_path, final, online):
    project = ROOT / "versions" / target
    legacy = target.endswith("-liteloader")
    gradle, java = toolchain(target)
    env = dict(os.environ, JAVA_HOME=java, GRADLE_USER_HOME=str(HOME),
               MMM_COLLECTIONS_LIVE="false", MMM_LEADERBOARD_LIVE="false")
    cmd = [gradle, "-p", str(project), "--no-daemon", "--console=plain",
           "--max-workers=2", "test", "--rerun", "releaseLiteMod" if legacy else "build"]
    if not online:
        cmd.insert(1, "--offline")
    if legacy:
        # The project's download task opens a URL even in offline mode.
        client = legacy_client()
        dest = project / "build/searge-refmap/client-1.12.2.jar"
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(client, dest)
        cmd.extend(["-x", "downloadOfficialClient"])
    with log_path.open("w", encoding="utf-8") as log:
        print(f"JAVA_HOME={java}\nGRADLE_USER_HOME={HOME}\n{cmd!r}", file=log, flush=True)
        code = subprocess.run(cmd, cwd=project, env=env, stdout=log, stderr=subprocess.STDOUT).returncode
    if code:
        raise ValueError(f"Gradle exited {code}")
    return verify_output(target, final)


def verify_output(target, final):
    project = ROOT / "versions" / target
    legacy = target.endswith("-liteloader")
    cases = [case for xml in (project / "build/test-results/test").glob("TEST-*.xml")
             for case in ET.parse(xml).getroot().findall("testcase")]
    if any(case.find("failure") is not None or case.find("error") is not None for case in cases):
        raise ValueError("Wrapper JUnit XML contains failed tests")
    skipped = sum(case.find("skipped") is not None for case in cases)
    tested = {case.get("classname") for case in cases if not any(
        case.find(tag) is not None for tag in ("skipped", "failure", "error"))}
    required = {POLICY + "Test"}
    if final:
        required.update({"com.mmm.tracker.FastLeftClickPolicyTest", "com.mmm.tracker.TweakerooFastLeftClickTest"})
        if not legacy:
            required.add("com.mmm.sync.ExcludedMiningEvidenceTest")
    if required - tested:
        raise ValueError(f"No passing cases for: {', '.join(sorted(required - tested))}")
    release = next(line.split("=", 1)[1] for line in (ROOT / "release.properties").read_text().splitlines()
                   if line.startswith("mod_version="))
    name = target if legacy else target.removesuffix("-fabric")
    artifact = project / "build/libs" / f"mmm-{release}+{name}.{'litemod' if legacy else 'jar'}"
    with ZipFile(artifact) as jar:
        bytecode = jar.read(POLICY.replace(".", "/") + ".class")
        if bytecode[:4] != bytes.fromhex("cafebabe"):
            raise ValueError("Release does not contain valid policy class header")
    if final:
        verify_calls(java_home(target), artifact, legacy)
        verify_mixin(java_home(target), artifact, target)
        manifest = json.loads((project / "source-set.json").read_text(encoding="utf-8-sig"))
        for kind in ("main", "test", "resources"):
            for logical, source in manifest.get(kind, {}).items():
                assembled = project / "build/shared-sources" / kind / logical
                if assembled.read_bytes() != (ROOT / source).read_bytes():
                    raise ValueError(f"Stale assembled {kind} input: {source}")
    digest = hashlib.sha256(artifact.read_bytes()).hexdigest()
    return f"{len(cases) - skipped} passed, {skipped} skipped, {artifact.name}, SHA256 {digest}"


def main():
    parser = argparse.ArgumentParser(description=__doc__, epilog=(
        "Seed .gradle/verify-anti-flc/caches from your offline Gradle home. Set JAVA_HOME_21, "
        "JAVA_HOME_26 and GRADLE_8_7, GRADLE_9_4_1, GRADLE_9_7_0, GRADLE_9_9_0 (launcher paths) "
        "to override installation discovery."))
    parser.add_argument("targets", nargs="*", metavar="WRAPPER")
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--preflight", action="store_true", help="Inspect local tools and cache directories; no Gradle invocation, dependency resolution or writes")
    parser.add_argument("--final", action="store_true", help="Require anti-FLC tests and packaged invocation chain")
    modes.add_argument("--audit-built", action="store_true", help="Audit existing final outputs without running Gradle")
    parser.add_argument("--online", action="store_true", help="Allow Gradle to resolve missing dependencies")
    args = parser.parse_args()
    if set(args.targets) - set(IDS):
        parser.error("unknown wrapper")
    if args.preflight:
        if args.final or args.online:
            parser.error("--preflight cannot be combined with --final or --online")
        failed = False
        for target in args.targets or IDS:
            try:
                print(f"{target}: FOUND {preflight(target)}")
            except (ValueError, OSError) as exc:
                print(f"{target}: MISSING {exc}")
                failed = True
        return int(failed)
    logs = ROOT / "build/verify-anti-flc" / time.strftime("%Y%m%d-%H%M%S")
    logs.mkdir(parents=True)
    print(logs, flush=True)
    failed = False
    for target in args.targets or IDS:
        path = logs / (target + ".log")
        print("Auditing" if args.audit_built else "Running", target, flush=True)
        try:
            result = verify_output(target, True) if args.audit_built else run(target, path, args.final, args.online)
            detail = "PASS " + result
        except (OSError, ValueError, KeyError, ET.ParseError, BadZipFile, subprocess.CalledProcessError) as exc:
            detail = f"FAIL {exc}"
            failed = True
        line = f"{target}: {detail}"
        with (logs / "matrix.txt").open("a", encoding="utf-8") as summary:
            print(line, file=summary)
        print(line, flush=True)
    return int(failed)


if __name__ == "__main__":
    sys.exit(main())
