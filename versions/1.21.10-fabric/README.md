# MMMod for Minecraft 1.21.10

Current release: **1.0.24**. [Release page](https://github.com/darealshekel/MMMod/releases/tag/v1.0.24).

With JDK 21 and Gradle 9.4.1, run `gradle -p versions/1.21.10-fabric test build`
from the repository root. The installable jar is `mmm-1.0.24+1.21.10.jar`
in this wrapper's `build/libs/`. Use Fabric Loader 0.19.2 or later on Minecraft 1.21.10.
Fabric API is bundled; Mod Menu is optional.

See the [full guide](../../README.md) for configuration and the [changelog](CHANGELOG.md) for this wrapper.

## 1.0.24 matrix handoff

The release jar is 6,637,679 bytes, SHA-256
`670ea5bf08a71853fe52249fb32fbfff2264c664a14c99a299d3ec240d9ad15b`.
Gradle: 388 passed, 2 live website tests skipped. The packaged-client receipt
is under `build/verification/1.0.24/1.21.10-fabric-packaged.json` at the repository
root (title, Settings, Collections, return to title, clean exit). Its console log
also records `MMM_SESSION_ORIGIN_PASS`: the installed serializer preserves an
earlier origin and omits unknown origins for both active and ended sessions.
This is not an in-world Tweakeroo mining test.

Use `python tools/verify-anti-flc.py --audit-built 1.21.10-fabric` to recheck
the paired attack/completion hooks, acknowledgment hook and assembled inputs.
If shared mining code changes, rebuild and repeat the packaged check for the new hash.
The full matrix should include this wrapper alongside the twelve historical imports.
