"""Check active source edges, loader registrations and isolated compiled overlay calls."""
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[3]
STATE = "com/mmm/hud/MinedBlockOverlayState.java"


def audit(target):
    version = ROOT / "versions" / target
    mapping = json.loads((version / "source-set.json").read_text())["main"]
    resources = version / "src/main/resources"
    legacy = target.endswith("liteloader")
    native = "com/mmm/hud/MinedBlockOverlayRenderer.java" in mapping
    evidence = {}

    def edge(name, pattern):
        path = mapping["com/mmm/" + name + ".java"]
        code = (ROOT / path).read_text(encoding="utf-8")
        match = re.search(pattern, code)
        if not match:
            raise ValueError(f"{path}: missing {pattern}")
        evidence[f"{name}: {match.group().strip()}"] = f"{path}:{1 + code.count(chr(10), 0, match.start())}"

    assert mapping[STATE] == "core/src/main/java/" + STATE
    meta = json.loads((resources / ("litemod.json" if legacy else "fabric.mod.json")).read_text())
    registered = set()
    for entry in meta["mixinConfigs" if legacy else "mixins"]:
        if isinstance(entry, dict) and entry.get("environment") == "server":
            continue
        mix = json.loads((resources / (entry if isinstance(entry, str) else entry["config"])).read_text())
        registered.update(mix["package"] + "." + n for kind in ("client", "mixins") for n in mix.get(kind, []))
    attack = "legacy/mixin/LegacyMiningMixin" if legacy else "mixin/ClientPlayerInteractionManagerMixin"
    ack = "legacy/mixin/LegacyBreakAckMixin" if legacy else "mixin/ClientWorldMixin"
    for name in (attack, ack):
        assert "com.mmm." + name.replace("/", ".") in registered, name
    edge(attack, r"MmmBlockBreakDetector\.(?:beginBreak|trackAttack)\(")
    edge(attack, r"MmmBlockBreakDetector\.(?:completeBreak|localBreakCompleted)\(")
    edge(ack, r"MmmBlockBreakDetector\.acknowledged\(")
    edge("timer/MmmBlockBreakDetector", r"MiningStats\.recordBlockMined\(")
    edge("tracker/MiningStats", r"LiveCollections\.mined\(")
    edge("tracker/MiningStats", r"(?:MinedBlockOverlayRenderer\.onBlockMined|OVERLAY\.mined)\(")
    if legacy:
        edge("liteloader/LiteModMMM", r"implements Tickable, HUDRenderListener")
        edge("liteloader/LiteModMMM", r"LegacyClient\.tick\(")
        edge("legacy/LegacyClient", r"LiveCollections\.tick\(")
        edge("legacy/SettingsBoard", r"HudEditorScreen::new")
        edge("legacy/settings/HudModules", r"HudModuleId\.values\(")
        edge("legacy/settings/HudEditorScreen", r"module\.move\(")
    else:
        assert "com.mmm.MMM" in meta["entrypoints"]["client"]
        edge("MMM", r"registerModHandlers\(")
        edge("InitHandler", r"(?:HudRenderCallback\.EVENT\.register|HudElementRegistry\.addLast)\(")
        edge("InitHandler", r"RenderHandler\.renderHud\(")
        edge("InitHandler", r"ClientTickEvents\.END_CLIENT_TICK\.register\(")
        tick = "InitHandler" if "LiveCollections.tick(" in (ROOT / mapping["com/mmm/InitHandler.java"]).read_text() else "event/ClientTickHandler"
        edge(tick, r"LiveCollections\.tick\(")
        editor = "hud/HudMoveScreen"
        if "com/mmm/hud/HudLayout.java" in mapping:
            edge(editor, r"HudLayout\.Editor")
            editor = "hud/HudLayout"
        edge(editor, r"(?:return new HudModuleId\[\]|MODULES =).*HudModuleId\.MINED_BLOCKS")
        edge(editor, r"TimerHudRenderer\.setModulePosition\(")
        edge(editor, r"TimerHudRenderer\.adjustScale\(")
    dispatch = "liteloader/LiteModMMM" if legacy else "event/RenderHandler"
    renderer = "hud/MinedBlockOverlayRenderer" if native else "timer/TimerHudRenderer"
    edge(dispatch, r"(MinedBlockOverlayRenderer\.render|TimerHudRenderer\.renderCollectionOverlay)\(")
    edge(renderer, r"(?:context\.drawText|drawText\(context,)")
    edge("timer/TimerHudRenderer", r"case MINED_BLOCKS -> Configs\.Generic\.MINED_BLOCK_OVERLAY\.setBooleanValue")
    for axis in ("X", "Y", "SCALE"):
        edge("timer/TimerHudRenderer", rf"case MINED_BLOCKS -> Configs\.Generic\.MINED_BLOCK_OVERLAY_{axis};")
    edge("config/Configs", r'readConfigBase\(root, "Generic", Generic\.PERSISTED_OPTIONS')
    edge("config/Configs", r'writeConfigBase\(root, "Generic", Generic\.PERSISTED_OPTIONS')
    if native:
        edge("event/ClientTickHandler", r"MinedBlockOverlayRenderer\.tick\(")
        edge(renderer, r"Progress\.from\(STATE\.blockId\(\), LiveCollections\.counts\(null\)\)")
    else:
        edge("tracker/LiveCollections", r"OVERLAY\.sample\(System\.nanoTime\(\), progress::counts")
        edge("tracker/LiveCollections", r"CollectionRankClient\.get\(id,")
    # Verify instructions, not imports, resource strings or the existence of a class.
    classes = version / "build/classes/java/main"
    types = ["tracker/MiningStats", renderer, dispatch]
    required = (["MinedBlockOverlayRenderer.onBlockMined:", "LiveCollections.counts:", "MinedBlockOverlayRenderer.render:"]
                if native else ["MinedBlockOverlayState$Display.mined:", "MinedBlockOverlayState$Display.frame:", "TimerHudRenderer.renderCollectionOverlay:"])
    javap = shutil.which("javap") or "C:/Program Files/Java/jdk-26/bin/javap.exe"
    code = subprocess.check_output([javap, "-p", "-c", "-classpath", str(classes),
                                    *["com.mmm." + t.replace("/", ".") for t in types]], text=True, errors="replace")
    for ref in required:
        assert any("invoke" in line and ref in line for line in code.splitlines()), ref
    return {"source_edges": evidence, "compiled_calls": required}


if __name__ == "__main__":
    result = {}
    for row in json.loads((ROOT / "versions.json").read_text()):
        target = row["id"]
        try:
            result[target] = audit(target)
            print(target, "PASS", len(result[target]["source_edges"]), "source edges; 3 compiled calls")
        except Exception as error:
            print(target, "FAIL", str(error))
            result[target] = {"error": str(error)}
    output = ROOT / "build/overlay-check/hookup.json"
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(result, indent=2) + "\n")
    sys.exit(int(any("error" in item for item in result.values())))
