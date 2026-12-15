"""Check that each local build packages and references the shulker autofill feature.

Static checks complement, but do not replace, server-authoritative inventory tests.
"""
import argparse
import json
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
POLICY = "com/mmm/inventory/AutoFillItems"
EDITOR = POLICY + "Editor"


def check(version, release):
    legacy = version["id"].endswith("-liteloader")
    suffix = "-liteloader.litemod" if legacy else ".jar"
    mc = version["minecraft"]
    package = ROOT / "versions" / version["id"] / "build/libs" / f"mmm-{release}+{mc}{suffix}"
    with ZipFile(package) as jar:
        meta = json.loads(jar.read("litemod.json" if legacy else "fabric.mod.json"))
        expected = f"{release}+{mc}" + ("-liteloader" if legacy else "")
        if meta["version"] != expected:
            raise ValueError(f"metadata version {meta['version']} != {expected}")
        classes = {p[:-6]: jar.read(p) for p in jar.namelist()
                   if p.startswith("com/mmm/") and p.endswith(".class")}
        intent = "com/mmm/inventory/ShulkerOpenIntent"
        for required in (POLICY, POLICY + "$Container", EDITOR, intent):
            if required not in classes:
                raise ValueError(f"missing {required}")
        if b"toggleColor" not in classes[EDITOR] or b"skipsBox" not in classes[intent]:
            raise ValueError("missing color selection or shulker exclusion check")
        click = b"(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)V"
        if not any(intent.encode() in data and b"click" in data and click in data
                   for name, data in classes.items() if name != intent):
            raise ValueError("no adapter passes the shulker block ID to the shared policy")
        # Check callers outside the implementation; the policy always has its own method names.
        for target, method in [(POLICY, "configure"), (POLICY, "toggle"),
                               (POLICY, "transferAndClose"), (EDITOR, "build")]:
            if not any(target.encode() in data and method.encode() in data
                       for name, data in classes.items() if name not in (POLICY, EDITOR)):
                raise ValueError(f"no external reference to {target}.{method}")
    return package.name


if __name__ == "__main__":
    versions = json.loads((ROOT / "versions.json").read_text(encoding="utf-8-sig"))
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", action="append", choices=[v["id"] for v in versions])
    args = parser.parse_args()
    release = (ROOT / "release.properties").read_text().strip().split("=", 1)[1]
    failed = False
    for version in versions:
        if args.target and version["id"] not in args.target:
            continue
        try:
            print("PASS", check(version, release))
        except (OSError, KeyError, ValueError) as exc:
            print("FAIL", version["id"], exc)
            failed = True
    raise SystemExit(int(failed))
