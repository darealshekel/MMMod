"""Run the integrated scenarios with the final 1.21 jar, never production classes from Loom."""
import argparse
import json
import os
from pathlib import Path
import runpy
import shutil
import subprocess
import uuid
import zipfile

from run import CASES, HERE, PROJECT


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gradle", type=Path, help="Only needed to build a fresh probe for 1.21")
    parser.add_argument("--minecraft", choices=("1.21", "1.21.1"), default="1.21")
    parser.add_argument("--reuse-probe-run", type=Path, help="Use a successful 1.21 packaged run, without Gradle")
    parser.add_argument("--java-home", type=Path, required=True)
    parser.add_argument("--gradle-home", type=Path, required=True, help="Warm production runtime cache")
    parser.add_argument("--library-root", type=Path, action="append", default=[])
    args = parser.parse_args()
    lib = runpy.run_path(str(HERE.parents[1] / "verify-packaged-fabric.py"))
    require, digest = lib["require"], lib["digest"]
    release = lib["properties"](PROJECT.parents[1] / "release.properties")["mod_version"]
    mc = args.minecraft
    wrapper = mc + "-fabric"
    project = PROJECT.parent / wrapper
    require(args.reuse_probe_run or (mc == "1.21" and args.gradle), "supply a verified 1.21 probe run or --gradle for 1.21")
    jar = project / "build/libs" / f"mmm-{release}+{mc}.jar"
    sha = digest(jar)
    with zipfile.ZipFile(jar) as z:
        meta = json.loads(z.read("fabric.mod.json"))
        require(meta["id"] == "mmm" and meta["version"] == f"{release}+{mc}", "unexpected candidate metadata")
    cp, natives, _, _, main_class, assets, index, mapping = lib["runtime"](args, wrapper, mc)
    relative = "build/autofill-smoke/" + uuid.uuid4().hex
    root = PROJECT / relative
    root.mkdir(parents=True, exist_ok=False)
    print(f"Evidence: {root}\nJar: {jar}\nSHA-256: {sha}", flush=True)
    java = args.java_home.resolve() / "bin/java.exe"
    env = dict(os.environ, JAVA_HOME=str(args.java_home.resolve()))
    expected = ["PASS " + case for case in CASES] + ["PASS AUTOFILL_1_21"]
    if args.reuse_probe_run:
        prior = args.reuse_probe_run.resolve()
        receipt = json.loads((prior / "packaged-result.json").read_text())
        require(receipt["result"] == expected and receipt["mode"] == "non-development Fabric"
                and Path(receipt["jar"]).name.endswith("+1.21.jar"), "not a verified 1.21 gameplay run")
        probe = prior / "game/mods/probe.jar"
        require(digest(probe) == digest(prior / "probe.jar"), "prior probe changed")
        shutil.copyfile(probe, root / "probe.jar")
    else:
        with (root / "probe-build.log").open("xb") as log:
            subprocess.run([str(args.gradle.resolve()), "--offline", "--no-daemon", "--console=plain", "--max-workers=1",
                            "-Dorg.gradle.jvmargs=-Xmx1536m -XX:ActiveProcessorCount=2", "-I", str(HERE / "init.gradle"),
                            "-PsmokeTest", "-PpackagedAutofillSmoke", "-PsmokeRunRoot=" + relative, "remapAutofillProbe"],
                           env=env, cwd=PROJECT, stdout=log, stderr=subprocess.STDOUT, check=True, timeout=300)
    game, mods, home, tmp = root / "game", root / "game/mods", root / "home", root / "tmp"
    for directory in (mods, home, tmp, root / "appdata", root / "localappdata", root / "natives"):
        directory.mkdir(parents=True, exist_ok=False)
    staged = mods / jar.name
    shutil.copyfile(jar, staged)
    shutil.copyfile(root / "probe.jar", mods / "probe.jar")
    with zipfile.ZipFile(mods / "probe.jar") as probe:
        require(all(p.startswith("com/mmm/smoke/") for p in probe.namelist() if p.endswith(".class")),
                "probe contains classes outside the fixture")
    require(digest(staged) == sha, "final jar changed before launch")
    if mapping:
        with zipfile.ZipFile(root / "intermediary.jar", "x") as z:
            z.write(mapping, "mappings/mappings.tiny")
        cp.insert(1, root / "intermediary.jar")
    for native in natives:
        with zipfile.ZipFile(native) as z:
            for name in z.namelist():
                if name.lower().endswith(".dll"):
                    (root / "natives" / Path(name).name).write_bytes(z.read(name))
    require(all(p.is_file() and p.suffix == ".jar" for p in cp), "non-jar production classpath")
    (root / "hosts").write_text("127.0.0.1 localhost\n::1 localhost\n", encoding="ascii")
    (game / "options.txt").write_text("onboardAccessibility:false\nfullscreen:false\n", encoding="ascii")
    env = {k: os.environ[k] for k in ("SYSTEMROOT", "WINDIR", "COMSPEC", "PROCESSOR_ARCHITECTURE",
                                      "NUMBER_OF_PROCESSORS", "SystemDrive") if k in os.environ}
    env.update(PATH=os.pathsep.join([str(java.parent), str(Path(os.environ["SYSTEMROOT"]) / "System32")]),
               APPDATA=str(root / "appdata"), LOCALAPPDATA=str(root / "localappdata"), USERPROFILE=str(home),
               HOME=str(home), TEMP=str(tmp), TMP=str(tmp), MMM_COLLECTIONS_LIVE="false", MMM_LEADERBOARD_LIVE="false")
    vm = ["-Xmx2g", "-XX:ActiveProcessorCount=" + ("1" if args.reuse_probe_run else "2"),
          f"-Dmmm.autofillSmokeRoot={root}", f"-Dmmm.autofillSmokeJar={staged}",
          f"-Duser.home={home}", f"-Djava.io.tmpdir={tmp}", f"-Djdk.net.hosts.file={root / 'hosts'}",
          "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9", "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
          f"-Djava.library.path={root / 'natives'}", "-cp", os.pathsep.join(map(str, cp)), main_class,
          "--gameDir", str(game), "--assetsDir", str(assets), "--assetIndex", index,
          "--username", "SmokeMiner", "--uuid", "a9e222a1-57d2-3cdc-89b8-cabb51c08f1b", "--accessToken", "0",
          "--version", mc, "--versionType", "release"]
    argfile = root / "client.args"
    argfile.write_text("\n".join('"' + arg.replace("\\", "/").replace('"', '\\"') + '"' for arg in vm), encoding="utf-8")
    console = root / "console.log"
    with console.open("xb") as log:
        subprocess.run([str(java), "@" + str(argfile)], env=env, cwd=game, stdout=log, stderr=subprocess.STDOUT,
                       check=True, timeout=420)
    lines = (game / "autofill-result.txt").read_text().splitlines()
    require(lines == expected, f"unexpected gameplay result: {lines}")
    output = console.read_text(errors="replace")
    require("Loading Minecraft " + mc + " with Fabric Loader" in output, "unexpected Minecraft runtime")
    require("MMM_AUTOFILL_PACKAGED_ORIGIN " + str(staged) in output,
            "missing packaged runtime class-origin evidence")
    require(digest(jar) == digest(staged) == sha, "jar changed during verification")
    receipt = dict(minecraft=mc, jar=str(jar), sha256=sha, loadedFrom=str(staged), mode="non-development Fabric",
                   probeSha256=digest(mods / "probe.jar"),
                   result=lines, completed=lib["timestamp"]())
    (root / "packaged-result.json").write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
