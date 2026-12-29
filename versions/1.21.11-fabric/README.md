# MMMod for Minecraft 1.21.11

Current release: **1.0.26**. Install `mmm-1.0.26+1.21.11.jar`.

[Download](https://github.com/darealshekel/MMMod/releases/download/v1.0.26/mmm-1.0.26%2B1.21.11.jar) | [Full guide](../../README.md) | [Release notes](https://github.com/darealshekel/MMMod/releases/tag/v1.0.26)

## Install

Use Minecraft **1.21.11**, Fabric Loader **0.19.2 or newer**, and Java **21 or newer**. The matching Fabric API is bundled; Mod Menu is optional. Remove the previous MMM file and put this release JAR in the instance's `mods` folder. Do not install a source or development JAR, or a separate core mod.

Open MMM with `X + V`. Existing settings and saved progress are retained. Local mining/session tracking does not need a website account. Website source sync is off by default and requires both a linked account and owner-granted canary access.

## Build and Verify

Keep the entire shared-core repository together. This wrapper reads shared files outside this directory.

Use **JDK 21 and Gradle 9.4.1** for building, even though the packaged mod targets Java 21:

```text
gradle clean test build
```

Local preview: `mmm-1.0.26+1.21.11.jar` in `build/libs/`. Session flights are saved locally, not synced to the website.

**Session History > Short replay** reopens the last recorded dig below 10,000 blocks. The next short run replaces it. Only sessions with a recording can show the flyover. Flights start in **Full terrain** with the original block textures. Use **Cutaway** to see a dig under a roof.

The flyover follows a fading trail of block breaks, not the player's footsteps. After the last break the camera pulls back, the original terrain sweeps into view, and a fixed-camera timelapse replays the excavation automatically. Select **Skip** to go straight to the final view.

Drag to rotate, scroll to zoom, and switch between **Before** and **After** to compare the recorded area. Older recordings without a timeline support comparison but cannot replay the original order.

See the [release verification report](../../docs/1.0.26-verification.md) for this version's tested scope. The shared-core refactor preserves this wrapper's existing behavior; it does not promise every feature from newer Minecraft versions.
