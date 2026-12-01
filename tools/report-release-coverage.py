"""Report existing 1.0.24 artifact evidence without invoking Gradle or staging files."""
import argparse
from datetime import datetime, timezone
import json
from pathlib import Path
import runpy
import xml.etree.ElementTree as ET
from zipfile import BadZipFile, ZipFile


ROOT = Path(__file__).resolve().parents[1]
GATE = runpy.run_path(str(ROOT / "tools/stage-feature-release.py"))
FEATURES = ("event/UnearthedEvent", "mixin/UnearthedBossBarHudMixin",
            "sync/SupporterRoles", "tags/AnimatedNameColor", "tags/ActiveDiggerTabName")


def inspect(wrapper, baseline):
    target, mc = wrapper["id"], wrapper["minecraft"]
    project = ROOT / "versions" / target
    suffix = "-liteloader.litemod" if target.endswith("-liteloader") else ".jar"
    artifact = project / "build/libs" / f"mmm-1.0.24+{mc}{suffix}"
    row = {"target": target, "artifact": artifact.relative_to(ROOT).as_posix()}
    try:
        row.update(bytes=artifact.stat().st_size, sha256=GATE["digest"](artifact))
        if target in baseline:
            row["changedFromBaseline"] = row["sha256"] != baseline[target]
        counts = dict.fromkeys(("tests", "failures", "errors", "skipped"), 0)
        suites = sorted((project / "build/test-results/test").glob("TEST-*.xml"))
        for suite in suites:
            xml = ET.parse(suite).getroot()
            for key in counts:
                counts[key] += int(xml.get(key, 0))
        row["currentJUnitXml"] = dict(suites=len(suites), **counts)
        with ZipFile(artifact) as jar:
            row["missingReferenceClasses"] = [
                name for name in FEATURES if f"com/mmm/{name}.class" not in jar.namelist()]
        selected = GATE["read_json"](project / "source-set.json")
        row["missingReferenceSelections"] = [
            name for name in FEATURES if f"com/mmm/{name}.java" not in selected["main"]]
        stale = []
        for kind in ("main", "test", "resources"):
            for logical, source in selected.get(kind, {}).items():
                original = ROOT / source
                assembled = project / "build/shared-sources" / kind / logical
                if not original.is_file() or not assembled.is_file() or original.read_bytes() != assembled.read_bytes():
                    stale.append(f"{kind}/{logical}")
        row["staleOrMissingAssembledInputs"] = stale
        _, result = GATE["verify"]("1.0.24", wrapper)
        if result["sha256"] != row["sha256"]:
            raise ValueError("artifact changed during report")
        row.update(screenGate="pass", passed=result["tests"] - result["skipped"],
                   skipped=result["skipped"], failures=result["failures"], errors=result["errors"])
    except (OSError, ValueError, KeyError, BadZipFile, ET.ParseError) as exc:
        row["error"] = str(exc)
    return row


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("--baseline", type=Path, help="compare hashes with an earlier report")
    args = parser.parse_args()
    if args.baseline and args.baseline.resolve() == args.output.resolve():
        parser.error("output must not overwrite the baseline")
    baseline = {row["target"]: row["sha256"] for row in GATE["read_json"](args.baseline)["targets"]
                if "sha256" in row} if args.baseline else {}
    wrappers = [w for w in GATE["read_json"](ROOT / "versions.json") if w["id"] != "1.21.10-fabric"]
    rows = [inspect(wrapper, baseline) for wrapper in wrappers]
    report = {"observedUTC": datetime.now(timezone.utc).isoformat(), "release": "1.0.24",
              "scope": "Existing archives and XML/receipts only; no rebuild, mining or HUD runtime test. "
                       "Current XML may be from targeted tests; a changed hash is not proof of a full build. "
                       "Class checks compare 1.21 names, not alternate implementations or behavior.",
              "baseline": str(args.baseline) if args.baseline else None,
              "targets": rows}
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    for row in rows:
        print(row["target"], row.get("error", row.get("screenGate")),
              "reference classes missing:", len(row.get("missingReferenceClasses", [])),
              "assembled input mismatches:", len(row.get("staleOrMissingAssembledInputs", [])))
    return int(any("error" in row for row in rows))


if __name__ == "__main__":
    raise SystemExit(main())
