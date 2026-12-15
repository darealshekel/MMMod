"""Offline C/G probe. Uses named game jars and wrapper dependencies without invoking Gradle."""
import json
import os
from pathlib import Path
import runpy
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[3]
qa = runpy.run_path(str(ROOT / "tools/verify-feature-parity.py"))
matrix = runpy.run_path(str(ROOT / "tools/verify-anti-flc.py"))
cache = matrix["HOME"] / "caches/modules-2/files-2.1"


def check(target):
    project = ROOT / "versions" / target
    main = json.loads((project / "source-set.json").read_text())["main"]
    selected = {Path(k).stem: ROOT / v for k, v in main.items()}
    legacy = target.endswith("liteloader")
    native = "ActiveDiggersHudRenderer" in selected
    diggers = "ActiveDiggerManager" in selected
    build = ROOT / "build/hud-parity" / target
    build.mkdir(parents=True, exist_ok=True)
    jdk = Path(matrix["java_home"](target))
    if legacy:
        deps = qa["legacy_cp"](Path(os.environ["APPDATA"]) / "PrismLauncher")[1:]
        deps = list((cache / "com.google.code.gson/gson/2.10.1").rglob("gson-2.10.1.jar")) + deps
        deps += list((cache / "org.lwjgl.lwjgl/lwjgl").rglob("lwjgl-2*.jar"))
        game = list((project / ".gradle/unimined/local/minecraft").rglob("*-feather.jar"))
        deps += list((project / ".gradle/unimined/local/modTransform").glob("*liteloader*feather.jar"))
    else:
        runtime_game, *deps = qa["fabric_cp"](ROOT / "build/verification/1.0.24/runs", target, target.split("-")[0])
        game = [runtime_game] if target.startswith("26.") else list((project / ".gradle/loom-cache/minecraftMaven").rglob("*.jar"))
        deps += [p for p in (project / ".gradle/loom-cache/remapped_mods").rglob("*.jar")
                 if not p.name.endswith(("-sources.jar", "-javadoc.jar"))]
    if not game:
        raise ValueError("Missing named Minecraft compile jar")
    deps += [p for p in (cache / "net.fabricmc/fabric-loader").rglob("*.jar") if not p.name.endswith("-sources.jar")]
    deps += list((cache / "net.fabricmc/sponge-mixin").rglob("*.jar"))
    classes = project / "build/classes/java/main"
    cp = os.pathsep.join(map(str, [build, project / "build/overlay-check/fixture-classes", classes, *game, *deps]))
    names = ["Configs", "FeatureToggle", "HudModuleId", "MiningSpeedTracker", "TimerHudRenderer"]
    names += ["LiteModMMM"] if legacy else ["ClientTickHandler", "RenderHandler", "HudMoveScreen"]
    if diggers:
        names += ["MmmAdvancementManager", "ActiveDiggerManager", "ActiveDiggersPanel"]
    if native:
        names.append("ActiveDiggersHudRenderer")
    if "WebsiteSidebar" in selected:
        names += ["WebsiteSidebar", "LeaderboardClient", "LeaderboardData"]
    sources = [selected[n] for n in names]
    qa["tool"](jdk, "javac", ["-encoding", "UTF-8", "-proc:none", "-cp", cp, "-d", build, *sources,
                               Path(__file__).with_name("HudParityProbe.java").resolve()], build)
    options = ["-Djava.library.path=" + str(project / "build/smoke-natives")] if legacy else []
    qa["tool"](jdk, "java", [*options, "-cp", cp, "HudParityProbe", "native" if native else "port" if diggers else "none"], build)
    tick = "com.mmm.legacy.LegacyClient" if legacy else "com.mmm.event.ClientTickHandler"
    render = "com.mmm.liteloader.LiteModMMM" if legacy else "com.mmm.event.RenderHandler"
    instructions = subprocess.check_output([str(jdk / "bin/javap"), "-classpath", os.pathsep.join(map(str, [build, classes])),
                                            "-c", "-p", tick, render], text=True, errors="replace")
    for call in ("MiningSpeedTracker.tick:", "SpeedGraphRenderer.render:"):
        assert any(call in l and "invokestatic" in l for l in instructions.splitlines()), call
    (build / "calls.txt").write_text(instructions)
    return "graph tick/render + opt-in" + ("; first-use/backfill" if diggers else "") + (
        "; panel opt-in/filter/pagination" if diggers and not native else "")


failed = False
for target in sys.argv[1:] or matrix["IDS"]:
    try:
        print(target, "PASS", check(target), flush=True)
    except Exception as exc:
        print(target, "FAIL", str(exc), flush=True)
        failed = True
sys.exit(int(failed))
