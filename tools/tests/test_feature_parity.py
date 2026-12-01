import json
import os
from pathlib import Path
import runpy
from tempfile import TemporaryDirectory
import unittest

PARITY = runpy.run_path(str(Path(__file__).resolve().parents[1] / "verify-feature-parity.py"))


class FeatureParityTest(unittest.TestCase):
    def test_launch_classpath_accepts_vanilla_libs_regardless_of_cache_or_case(self):
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            game, gradle, prism, modrinth, stray = [
                root / p for p in ("loom/26.3/MINECRAFT-CLIENT.jar", "gradle/caches/gson.jar",
                                    "PRISMLAUNCHER/LIBRARIES/BRIGADIER.JAR",
                                    "ModrinthApp/meta/libraries/dataFixerUpper.jar", "game/mods/old-mmm.jar")]
            for path in (game, gradle, prism, modrinth, stray):
                path.parent.mkdir(parents=True, exist_ok=True)
                path.touch()
            libs = ["gson.jar", "brigadier.jar", "datafixerupper.jar"]
            game.with_name("mojang_minecraft_info.json").write_text(json.dumps({
                "id": "26.3", "libraries": [{"downloads": {"artifact": {"path": n}}} for n in libs]}))
            run = root / "26.3-fabric-nonce"
            run.mkdir()
            cp = os.pathsep.join(map(str, [gradle, prism, modrinth, stray, game]))
            (run / "client.args").write_text(f'"-Dprobe.mc=26.3"\n"-cp"\n"{cp}"\n')
            self.assertEqual([game, gradle, prism, modrinth], PARITY["fabric_cp"](root, "26.3-fabric", "26.3"))

    def test_rejects_missing_and_duplicate_audit_targets(self):
        registry = [{"id": "a"}, {"id": "b"}]
        a = "a: PASS 1 passed, 0 skipped, a.jar, SHA256 " + "a" * 64
        b = a.replace("a:", "b:")
        self.assertEqual({"a", "b"}, set(PARITY["expected_hashes"](a + "\n" + b, registry)))
        for body in (a, a + "\n" + b + "\n" + a, a + "\n" + b.replace("PASS", "FAIL")):
            with self.assertRaises(ValueError):
                PARITY["expected_hashes"](body, registry)


if __name__ == "__main__":
    unittest.main()
