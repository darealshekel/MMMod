"""Offline SHA-bound fixtures against production wrapper jars; never builds or launches Minecraft."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from zipfile import ZipFile, BadZipFile

ROOT = Path(__file__).resolve().parents[1]
QA = ROOT / "tools/tests/feature-parity"
SHARED = ROOT / "shared-tests/src/test/java/com/mmm"
SUITES = {
    "event": (SHARED / "event/UnearthedEventTest.java", "com.mmm.event.UnearthedEventTest",
              ["com.mmm.event.UnearthedEvent", "com.mmm.event.UnearthedEvent$Poller"]),
    "tierPayload": (SHARED / "tags/PlayerTagPayloadTest.java", "com.mmm.tags.PlayerTagPayloadTest",
                    ["com.mmm.tags.PlayerTagPayload", "com.mmm.tags.PlayerTagData"]),
    "supporterRoles": (QA / "RoleParityTest.java", "com.mmm.sync.RoleParityTest",
                       ["com.mmm.sync.SupporterRoles", "com.mmm.sync.SupporterRoles$Style"]),
    "nameComponents": (QA / "ComponentParityTest.java", "ComponentParityTest",
                       ["com.mmm.tags.TierNameFormatter", "com.mmm.tags.AnimatedNameColor"]),
}
LEGACY_COMPONENTS = (QA / "LegacyComponentParityTest.java", "qa.LegacyComponentParityTest",
                     ["com.mmm.tags.LegacyNameFormatter", "com.mmm.tags.LegacyNameColor"])
SESSION_SUITES = {
    "handView": (SHARED / "feature/HandViewTest.java", "com.mmm.feature.HandViewTest",
                 ["com.mmm.feature.HandView"]),
    "flight": (SHARED / "flight/FlightStoreTest.java", "com.mmm.flight.FlightStoreTest",
               ["com.mmm.flight.FlightStore", "com.mmm.flight.FlightLog", "com.mmm.flight.FlightPlayback"]),
}


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def expected_hashes(matrix, wrappers):
    expected = {}
    for line in matrix.splitlines():
        m = re.fullmatch(r"([^:]+): PASS \d+ passed, \d+ skipped, [^,]+, SHA256 ([0-9a-f]{64})", line)
        if not m or m[1] in expected:
            raise ValueError("invalid, non-passing, or duplicate audit row: " + line)
        expected[m[1]] = m[2]
    if set(expected) != {w["id"] for w in wrappers}:
        raise ValueError("audit matrix and versions.json target sets differ")
    return expected


def junit(home):
    modules = home / "caches/modules-2/files-2.1"
    result = []
    for group, version, names in (
            ("org.junit.platform", "1.11.4", ["launcher", "engine", "commons"]),
            ("org.junit.jupiter", "5.11.4", ["engine", "api"]),
            ("org.opentest4j", "1.3.0", ["opentest4j"]),
            ("org.apiguardian", "1.1.2", ["apiguardian-api"])):
        for name in names:
            artifact = "junit-" + group.split(".")[-1] + "-" + name if group.startswith("org.junit.") else name
            matches = sorted((modules / group / artifact / version).glob(f"*/{artifact}-{version}.jar"))
            if not matches:
                raise ValueError(f"missing fixture dependency {group}:{artifact}:{version} under {home}")
            result.append(matches[0])
    return result


def fabric_cp(runs, target, mc):
    # Consume classpath data ONLY, never VM options, launcher code or a previous run's mod.
    for args in sorted(runs.glob(target + "-*/client.args"), key=lambda p: p.stat().st_mtime, reverse=True):
        lines = [s.strip('"') for s in args.read_text().splitlines()]
        if f"-Dprobe.mc={mc}" not in lines or "-cp" not in lines:
            continue
        entries = [Path(s) for s in lines[lines.index("-cp") + 1].split(os.pathsep)]
        vanilla = next((p for p in entries if p.name.casefold() == "minecraft-client.jar" and p.parent.name == mc), None)
        if not vanilla or not vanilla.with_name("mojang_minecraft_info.json").is_file():
            continue
        info = read(vanilla.with_name("mojang_minecraft_info.json"))
        if info["id"] != mc:
            continue
        # Some Mojang libraries live in Prism rather than the Gradle cache.
        # Accept only vanilla manifest artifacts, not mod/loader/probe classes.
        library_names = {Path(artifact["path"]).name.casefold() for lib in info["libraries"]
                         if (artifact := lib.get("downloads", {}).get("artifact"))}
        libs = [p for p in entries if p.name.casefold() in library_names]
        if mc.startswith("1."):
            game = list(args.parent.glob(f"game/.fabric/remappedJars/minecraft-{mc}-*/client-intermediary.jar"))
        else:
            game = [vanilla]
        if len(game) == 1 and all(p.is_file() for p in [*game, *libs]) and libs:
            return [*game, *libs]
    raise ValueError(f"no usable {mc} packaged-client classpath under {runs}")


def legacy_cp(prism):
    meta = read(prism / "meta/net.minecraft/1.12.2.json")
    def path(coord):
        group, name, version, *classifier = coord.split(":")
        return prism / "libraries" / group.replace(".", "/") / name / version / (
            "-".join([name, version, *classifier]) + ".jar")
    game = path(meta["mainJar"]["name"])
    if not game.is_file():
        raise ValueError("missing production 1.12.2 client " + str(game))
    return [game, *(p for entry in meta["libraries"] if (p := path(entry["name"])).is_file())]


def tool(jdk, command, args, work):
    argfile = work / f"{command}.args"
    def quote(a):
        s = a.as_posix() if isinstance(a, Path) else str(a)
        return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'
    argfile.write_text("\n".join(map(quote, args)), encoding="utf-8")
    result = subprocess.run([str(jdk / "bin" / command), "@" + str(argfile)], cwd=work,
                            capture_output=True, text=True, errors="replace", timeout=90)
    log = result.stdout + result.stderr
    if result.returncode:
        raise ValueError(log.strip()[-5000:] or f"{command} exited {result.returncode}")
    return log


def screen(receipt, target, digest):
    if not receipt.is_file():
        return "no receipt"
    r = read(receipt)
    if r.get("sha256") != digest:
        return "different SHA"
    legacy = target.endswith("-liteloader")
    ok = (r.get("wrapper") == target and r.get("status") == "pass" and r.get("exitCode") == 0
          and r.get("scope") == "screens" and r.get("loader") == ("liteloader" if legacy else "fabric")
          and (not legacy or set(r.get("modes", [])) == {"liteloader", "liteloader+forge"}))
    return "matching screen pass receipt" if ok else "invalid receipt"


def screens(evidence, target, digest):
    name = target + "-packaged.json"
    results = {p.relative_to(ROOT).as_posix(): screen(p, target, digest)
               for p in [evidence / name, *sorted(evidence.glob("candidates/*/" + name))] if p.is_file()}
    return results


def static_hooks(z, meta, legacy):
    registered = {}
    for config in meta.get("mixinConfigs" if legacy else "mixins", []):
        if isinstance(config, dict) and config.get("environment") == "server":
            continue
        cfg = json.loads(z.read(config if isinstance(config, str) else config["config"]))
        for cls in cfg.get("client", []) + cfg.get("mixins", []):
            path = (cfg["package"] + "." + cls).replace(".", "/") + ".class"
            registered[path] = z.read(path)
    if legacy:
        overlay = "com/mmm/legacy/LegacyEventBar"
        linked = b"com/mmm/legacy/LegacyEventBar" in z.read("com/mmm/liteloader/LiteModMMM.class")
        renderers = {overlay: z.read(overlay + ".class")} if linked else {}
    else:
        renderers = registered
    event = [path for path, code in renderers.items()
             if b"com/mmm/event/UnearthedEvent" in code and b"SHOW_UNEARTHED_BOSS_BAR" in code]
    sampler = b"com/mmm/tags/" + (b"LegacyNameColor" if legacy else b"AnimatedNameColor")
    colors = [path for path, code in registered.items() if sampler in code
              and (b"rgb" if legacy else b"drawRgb") in code]
    return dict(eventRenderReferences=event, nameSamplerReferences=colors, passed=bool(event and colors))


def inspect(args, wrapper, junit_cp, parent, expected):
    target, mc = wrapper["id"], wrapper["minecraft"]
    legacy = target.endswith("-liteloader")
    version = args.release + "+" + mc + ("-liteloader" if legacy else "")
    source = ROOT / "versions" / target / "build/libs" / ("mmm-" + version + (".litemod" if legacy else ".jar"))
    evidence = ROOT / "build/verification" / args.release
    row = dict(target=target, artifact=source.relative_to(ROOT).as_posix(), suites={},
               screens="not checked", inWorld="not tested", passed=False)
    try:
        work = parent / target
        work.mkdir()
        archive = work / "candidate.jar"
        shutil.copyfile(source, archive)
        digest = row["sha256"] = sha(archive)
        if expected:
            row["auditSHA256"] = expected[target]
            if expected[target] != digest:
                raise ValueError("packaged SHA-256 differs from pinned audit")
        row["screens"] = screens(evidence, target, digest)
        with ZipFile(archive) as z:
            names = set(z.namelist())
            meta = json.loads(z.read("litemod.json" if legacy else "fabric.mod.json"))
            if (meta.get("name" if legacy else "id") != "mmm" or meta["version"] != version
                    or (meta["mcversion"] if legacy else meta["depends"]["minecraft"]) != mc):
                raise ValueError("wrong embedded mod/game version")
            row["staticHooks"] = static_hooks(z, meta, legacy)
        cp_error = None
        try:
            game_cp = legacy_cp(args.prism_root.resolve()) if legacy else fabric_cp(
                (args.client_runs or evidence / "runs").resolve(), target, mc)
        except (ValueError, OSError) as exc:
            game_cp, cp_error = [], str(exc)
        classes = work / "fixtures"
        classes.mkdir()
        cp = os.pathsep.join(p.as_posix() for p in [classes, archive, *junit_cp, *game_cp])
        compile_args = ["-proc:none", "-implicit:none", "-sourcepath", str(classes), "-cp", cp, "-d", classes]
        tool(args.jdk, "javac", [*compile_args, QA / "FixtureLauncher.java"], work)
        suites = SUITES.copy()
        if legacy:
            suites["nameComponents"] = LEGACY_COMPONENTS
        if tuple(map(int, args.release.split("."))) >= (1, 0, 26):
            suites.update(SESSION_SUITES)
        for key, (fixture, test, subjects) in suites.items():
            check = row["suites"][key] = {}
            missing = [s for s in subjects if s.replace(".", "/") + ".class" not in names]
            if missing:
                check.update(status="missing", reason=", ".join(missing))
            elif cp_error and (not legacy or key == "nameComponents"):
                check.update(status="blocked", reason=cp_error)
            else:
                try:
                    tool(args.jdk, "javac", [*compile_args, fixture], work)
                    out = tool(args.jdk, "java", ["-XX:ActiveProcessorCount=2", "-Djava.awt.headless=true",
                               "-Dfixture.mc=" + mc, "-cp", cp, "qa.FixtureLauncher", archive, test, *subjects], work)
                    marker = re.search(r"^PACKAGED_FIXTURES_PASS (\d+)$", out, re.M)
                    if not marker:
                        raise ValueError("missing fixture pass marker")
                    check.update(status="pass", tests=int(marker[1]))
                except (ValueError, subprocess.TimeoutExpired) as exc:
                    check.update(status="failed", reason=str(exc))
        if sha(source) != digest:
            raise ValueError("wrapper rebuilt during verification; rerun this target")
        row["passed"] = row["staticHooks"]["passed"] and all(s["status"] == "pass" for s in row["suites"].values())
    except (OSError, ValueError, KeyError, BadZipFile, subprocess.TimeoutExpired) as exc:
        row["error"] = str(exc)
    return row


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", action="append", choices=[w["id"] for w in read(ROOT / "versions.json")])
    parser.add_argument("--release", default=(ROOT / "release.properties").read_text().strip().split("=", 1)[1])
    parser.add_argument("--matrix", type=Path, help="pin exact archive hashes to a verify-anti-flc matrix.txt")
    parser.add_argument("--jdk", type=Path, default=os.environ.get("JAVA26_HOME") or os.environ.get("JAVA_HOME"))
    parser.add_argument("--gradle-home", type=Path, default=os.environ.get("GRADLE_USER_HOME") or Path.home() / ".gradle")
    parser.add_argument("--client-runs", type=Path, help="existing packaged probe runs (read only)")
    parser.add_argument("--prism-root", type=Path, default=Path(os.environ.get("APPDATA", ".")) / "PrismLauncher")
    args = parser.parse_args()
    if not args.jdk:
        parser.error("supply --jdk (JDK 25+ for the complete matrix)")
    registry = read(ROOT / "versions.json")
    matrix = args.matrix.read_bytes() if args.matrix else None
    expected = expected_hashes(matrix.decode("utf-8-sig"), registry) if matrix is not None else {}
    wrappers = [w for w in registry if not args.target or w["id"] in args.target]
    dest = ROOT / "build/feature-parity"
    dest.mkdir(parents=True, exist_ok=True)
    libs = junit(args.gradle_home)
    with tempfile.TemporaryDirectory(dir=dest) as scratch:
        rows = []
        for w in wrappers:
            row = inspect(args, w, libs, Path(scratch), expected)
            rows.append(row)
            print(row["target"], *(k + "=" + v["status"] for k, v in row["suites"].items()),
                  "staticHooks=" + str(row.get("staticHooks", {}).get("passed")), row.get("error", ""), flush=True)
    for row in rows:
        try:
            row["matchesAtMatrixEnd"] = row.get("sha256") == sha(ROOT / row["artifact"])
        except OSError:
            row["matchesAtMatrixEnd"] = False
        if not row["matchesAtMatrixEnd"]:
            row.update(passed=False, error="artifact unavailable or changed during matrix; rerun")
    now = datetime.now(timezone.utc)
    output = dest / (now.strftime("%Y%m%dT%H%M%S%fZ") + ".json")
    report = dict(observedUTC=now.isoformat(), release=args.release, jdk=str(args.jdk),
                  matrix=str(args.matrix) if args.matrix else None,
                  matrixSHA256=hashlib.sha256(matrix).hexdigest() if matrix is not None else None,
                  scope="Headless packaged fixture execution. Screens are prior receipts only. No in-world render.",
                  targets=rows)
    with output.open("x", encoding="utf-8") as stream:
        json.dump(report, stream, indent=2)
        stream.write("\n")
    print(output)
    return int(not all(r["passed"] for r in rows))


if __name__ == "__main__":
    raise SystemExit(main())
