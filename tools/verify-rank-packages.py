"""Check existing rank release packages and per-wrapper Gradle JUnit XML. Needs javap on PATH."""
import argparse
import json
import re
import subprocess
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path
from zipfile import BadZipFile, ZipFile


ROOT = Path(__file__).resolve().parents[1]
LEDGER = "com/mmm/sync/RankProjectionLedger"
SUITE = LEDGER.replace("/", ".") + "Test"
CASES = {
    "sourceSuccessAloneIsNotAnUploaderReceipt",
    "migrates5hekelSnapshotWithoutCountingConfirmedTwice",
    "receiptAndPublicationCanArriveInEitherOrder",
    "ignoresStaleReceiptsAfterResetAndUnrelatedWebsiteGrowth",
    "oldUnscopedCacheDoesNotConsumeNewMining",
    "legacyQueueReceiptCannotRetireMiningAfterMigration",
    "reorderedUploadsAndRestartsAcrossWorldsConserveEveryUnsyncedBlock",
}
CLASS = re.compile(r"^.*\bclass (com\.mmm\.[\w.$]+)\b")
METHOD = re.compile(r"^  \S.*?([\w$]+)\([^)]*\)(?: throws [^;]+)?;$")
INVOKE = re.compile(r'// (?:Interface)?Method (?:([\w/$]+)\.)?([\w$]+):(\S+)$')
INSTRUCTION = re.compile(r"^\s*(\d+): ([a-z]\w*)\s*(.*)$")


def bytecode(package, classes, bodies=None):
    """Read declared methods, call descriptors and optionally their control flow."""
    proc = subprocess.run(["javap", "-classpath", str(package), "-p", "-c", "-s",
                           *(c.replace("/", ".") for c in sorted(classes))],
                          capture_output=True, text=True, errors="replace")
    if proc.returncode:
        raise ValueError("javap: " + proc.stderr.strip())
    calls = {}
    owner = method = current = None
    switch = None
    for line in proc.stdout.splitlines():
        if match := CLASS.match(line):
            owner = match[1].replace(".", "/")
        if line.startswith("  ") and not line.startswith("   "):
            match = METHOD.match(line)
            method = match[1] if match else None
            current = None
        elif method and line.startswith("    descriptor: "):
            current = (owner, method, line.split()[-1])
            calls[current] = set()
            switch = None
            if bodies is not None:
                bodies[current] = ({}, set())
        elif current and (match := INSTRUCTION.match(line)):
            pc, op, args = int(match[1]), match[2], match[3].strip()
            ref = INVOKE.search(args) if op.startswith("invoke") else None
            target = (ref[1] or owner, ref[2], ref[3]) if ref else None
            if target:
                calls[current].add(target)
            if bodies is not None:
                switch = [] if op.endswith("switch") else None
                bodies[current][0][pc] = (op, args, target, switch)
        elif current and bodies is not None:
            if switch is not None and (match := re.fullmatch(r"\s*(?:-?\d+|default):\s+(\d+)", line)):
                switch.append(int(match[1]))
            elif match := re.fullmatch(r"\s*\d+\s+\d+\s+(\d+)\s+(?:Class .+|any)", line):
                bodies[current][1].add(int(match[1]))
    return calls


def rejected_path(body, predicates):
    """Possible calls and non-false returns with every recognized predicate false."""
    code, handlers = body
    offsets = list(code)
    following = dict(zip(offsets, offsets[1:]))
    pending = [*offsets[:1], *handlers]
    seen, invoked = set(), set()
    can_return_true = False
    while pending:
        pc = pending.pop()
        if pc in seen:
            continue
        seen.add(pc)
        op, args, target, switch = code[pc]
        nxt = following.get(pc)
        if target:
            invoked.add(target)
        # Consume the actual false result, not just a nearby branch. A jump
        # directly to that branch still explores both outcomes independently.
        if (target in predicates or op == "iconst_0") and nxt is not None:
            branch, dest, _, _ = code[nxt]
            if branch == "ireturn":
                continue
            if branch in ("ifeq", "ifne"):
                pending.append(int(dest) if branch == "ifeq" else following[nxt])
                continue
        if op in ("jsr", "jsr_w", "ret"):
            raise ValueError("unsupported subroutine in rank acceptance path")
        if op == "ireturn":
            can_return_true = True
        if switch is not None:
            pending.extend(switch)
        elif op.startswith(("goto", "if")):
            pending.append(int(args))
            if op.startswith("if"):
                pending.append(nxt)
        elif nxt is not None and not op.endswith("return") and op != "athrow":
            pending.append(nxt)
    return invoked, can_return_true


def acceptance_errors(sync, client, calls, bodies):
    predicates = {key for key in calls if key[:2] == (LEDGER, "accepted")
                  and re.fullmatch(r"\(L[\w/]+/JsonObject;\)Z", key[2])}
    if not predicates:
        return ["missing packaged RankProjectionLedger.accepted(JsonObject)"]
    # Accept boolean helpers only if they call a proven predicate and cannot
    # return true on rejection. This includes helpers that parse the response.
    while True:
        extra = {key for key, targets in calls.items() if key not in predicates
                 and key[2].endswith(")Z") and targets & predicates
                 and not rejected_path(bodies[key], predicates)[1]}
        if not extra:
            break
        predicates.update(extra)
    errors = []
    for key, targets in calls.items():
        acks = {t for t in targets if t[:2] == (client, "acknowledge")}
        if key[0] != sync or not acks:
            continue
        reachable, _ = rejected_path(bodies[key], set())
        if not reachable & predicates or not acks <= reachable:
            errors.append(f"{sync}.{key[1]} lacks a reachable acceptance gate and acknowledgement")
        elif rejected_path(bodies[key], predicates)[0] & acks:
            errors.append(f"{sync}.{key[1]} can acknowledge without RankProjectionLedger.accepted")
    return errors


def check_package(package, legacy, expected):
    stats = "com/mmm/tracker/MiningStats"
    hud = "com/mmm/hud/MiningHudRenderer"
    sync = "com/mmm/sync/CloudSyncManager"
    tick = "com/mmm/legacy/LegacyClient" if legacy else "com/mmm/event/ClientTickHandler"
    entry = "com/mmm/liteloader/LiteModMMM"
    with ZipFile(package) as jar:
        meta = json.loads(jar.read("litemod.json" if legacy else "fabric.mod.json"))
        if meta.get("version") != expected:
            raise ValueError(f"expected metadata version {expected}, got {meta.get('version')}")
        classes = {n[:-6] for n in jar.namelist() if n.endswith(".class")}

    callers = {stats, hud, sync, tick} | ({entry} if legacy else set())
    layout = "com/mmm/hud/HudLayout" if "com/mmm/hud/HudLayout" in classes else hud
    callers.add(layout)
    problems = [f"missing {c}" for c in sorted((callers | {LEDGER}) - classes)]
    bodies = {}
    calls = bytecode(package, callers & classes, bodies) if callers & classes else {}
    edges = defaultdict(set)
    for (owner, method, _), targets in calls.items():
        edges[owner, method].update(targets)
        edges[owner, None].update(targets)

    # Follow the renderer through the shared row builder, including the 26.x render adapter.
    reachable = set()
    pending = [key for key in calls if key[:2] == (hud, "render")]
    while pending:
        key = pending.pop()
        if key in reachable:
            continue
        reachable.add(key)
        pending.extend(t for t in calls[key] if t[0] in (hud, layout) and t in calls)
    if not any(key[:2] == (layout, "buildHudLines") for key in reachable):
        problems.append("HUD render does not reach buildHudLines")
    hooks = [(stats, "recordBlockMined", "onAcceptedBlock"), (layout, "buildHudLines", "hudLines"),
             (tick, "tick" if legacy else "onClientTick", "onClientTick"),
             (sync, None, "syncReceipt"), (sync, None, "acknowledge")]
    if legacy:
        for source, target, method in [("onTick", tick, "tick"), ("onPostRenderHUD", hud, "render")]:
            if not any(t[:2] == (target, method) and t in calls for t in edges[entry, source]):
                problems.append(f"missing LiteModMMM.{source} -> {target}.{method}")

    # Identify the client by the mining/HUD contract, not by its filename. All five
    # hooks must resolve to declared methods on the same packaged implementation.
    clients = {c for owner, source, hook in hooks[:2] for c, m, _ in edges[owner, source]
               if m == hook and c.startswith("com/mmm/")}
    if not clients:
        clients = {"com/mmm/sync/RankOvertakeClient"}
    if len(clients) != 1:
        return problems + ["mining/HUD hooks disagree on rank client: " + ", ".join(sorted(clients))]
    client, = clients
    if client not in classes:
        problems.append(f"missing {client}")
    # Include packaged boolean helpers directly called by sync; unrelated
    # predicates in other wrappers or in test classes cannot satisfy the gate.
    with ZipFile(package) as jar:
        helpers = {c for c, _, desc in edges[sync, None]
                   if c in classes and c not in callers and desc.endswith(")Z")
                   and LEDGER.encode() in jar.read(c + ".class")}
    relevant = ({client, LEDGER} | helpers) & classes
    implementations = bytecode(package, relevant, bodies) if relevant else {}
    for owner, source, hook in hooks:
        if not any(t[:2] == (client, hook) and t in implementations for t in edges[owner, source]):
            problems.append(f"{owner.rsplit('/', 1)[1]}.{source or '*'} -> {client.rsplit('/', 1)[1]}.{hook} missing")
    if client in classes and LEDGER in classes:
        problems.extend(acceptance_errors(sync, client, calls | implementations, bodies))
        used = {m for (c, _, _), targets in implementations.items() if c == client
                for t in targets for o, m, _ in [t] if o == LEDGER and t in implementations}
        for method in sorted({"mined", "total", "receipt", "acknowledge"} - used):
            problems.append(f"no {client} -> RankProjectionLedger.{method} call")
    return problems


def check_junit(project):
    path = project / "build/test-results/test" / f"TEST-{SUITE}.xml"
    if not path.is_file():
        raise ValueError(f"missing {path.name}")
    suite = ET.parse(path).getroot()
    cases = suite.findall("testcase")
    if (suite.tag != "testsuite" or suite.get("name") != SUITE
            or int(suite.get("tests", -1)) != len(cases) or not cases
            or any(int(suite.get(k, -1)) != 0 for k in ("failures", "errors", "skipped"))
            or any(c.get("classname") != SUITE or any(c.find(k) is not None
                   for k in ("failure", "error", "skipped")) for c in cases)):
        raise ValueError("invalid, empty, failed or skipped ledger test suite")
    missing = CASES - {c.get("name", "").removesuffix("()") for c in cases}
    if missing:
        raise ValueError("missing ledger tests: " + ", ".join(sorted(missing)))
    return len(cases)


def main():
    versions = json.loads((ROOT / "versions.json").read_text(encoding="utf-8-sig"))
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=[v["id"] for v in versions], action="append",
                        help="check only this target (repeatable; default: all)")
    args = parser.parse_args()
    release = next(line.split("=", 1)[1].strip() for line in
                   (ROOT / "release.properties").read_text().splitlines() if line.startswith("mod_version="))
    failed = False
    for version in versions:
        target = version["id"]
        if args.target and target not in args.target:
            continue
        project = ROOT / "versions" / target
        legacy = target.endswith("-liteloader")
        expected = f"{release}+{version['minecraft']}" + ("-liteloader" if legacy else "")
        package = project / "build/libs" / ("mmm-" + expected + (".litemod" if legacy else ".jar"))
        try:
            errors = check_package(package, legacy, expected)
        except (OSError, BadZipFile, ValueError, KeyError) as exc:
            errors = [str(exc)]
        print(f"{'FAIL' if errors else 'PASS'} {target} package: {package.name}", flush=True)
        for error in errors:
            print(f"  {error}")
        failed |= bool(errors)
        try:
            count = check_junit(project)
            print(f"PASS {target} ledger JUnit: {count} tests")
        except (OSError, ET.ParseError, ValueError) as exc:
            print(f"FAIL {target} ledger JUnit: {exc}")
            failed = True
    return int(failed)


if __name__ == "__main__":
    raise SystemExit(main())
