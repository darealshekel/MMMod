# Collection overlay: working-tree evidence

The baseline is the selected working-tree source at intake, not a count of Java files or a claim about a released jar. Three wrappers already dispatched a mined-block overlay. Ten had accepted-block collection accounting, but no overlay selection, sampling, HUD dispatch, or movable module. A pinned collection in the main HUD is a different feature.

| Minecraft | Before | After: render / editor | Hook audit (source edges + compiled calls) | Other differences **at intake only** |
| --- | --- | --- | --- | --- |
| 1.12.2 LiteLoader | Missing | Post-HUD listener / module provider | 22 + 3 | C, T, G |
| 1.17.1 Fabric | Missing | Matrix-backed DrawContext / Move HUD | 24 + 3 | C, S, W, G |
| 1.19.4 Fabric | Missing | Matrix-backed DrawContext / Move HUD | 24 + 3 | C, T, G |
| 1.20.1 Fabric | Missing | DrawContext / Move HUD | 24 + 3 | C, S, W, G |
| 1.21 Fabric | Wired | Existing dedicated renderer / Move HUD | 24 + 3 | G |
| 1.21.1 Fabric | Missing | DrawContext / Move HUD | 24 + 3 | C, T, G |
| 1.21.4 Fabric | Missing | DrawContext / Move HUD | 24 + 3 | C, T, G |
| 1.21.6 Fabric | Missing | GUI matrix stack / Move HUD | 24 + 3 | C, T, G |
| 1.21.10 Fabric | Wired | Existing dedicated renderer / Move HUD | 24 + 3 | G |
| 1.21.11 Fabric | Wired | Existing dedicated renderer / Move HUD | 24 + 3 | G |
| 26.1.2 Fabric | Missing | GuiGraphicsExtractor / Move HUD | 24 + 3 | C, S, G |
| 26.2 Fabric | Missing | GuiGraphicsExtractor / Move HUD | 24 + 3 | C |
| 26.3 Fabric | Missing | GuiGraphicsExtractor / Move HUD | 24 + 3 | C |

## What was checked

- **Trigger:** loader-declared interaction and acknowledgment mixins -> break detector -> accepted MiningStats path. The overlay does not use a raw click, a scoreboard delta or the timer aggregate. It is downstream of existing mining filters. The synthetic non-instant-deepslate counter is not another overlay trigger.
- **Progress:** the ten ports sample the same grouped counts used by live collections. Rank lookup runs only for a stable visible selection; a render frame never initiates it. Sampling is throttled, same-type breaks extend visibility, and disabling or changing worlds clears live state on the collection tick.
- **Render:** traced the Fabric initializer to its registered HUD callback (or HUD element). On LiteLoader the entry point is LiteModMMM.onPostRenderHUD, not the modern RenderHandler excluded by its build. Disassembly checked actual method invocations for selection, progress/frame creation, and render dispatch in each target. The audit did not execute a Minecraft mixin injection or draw a framebuffer.
- **Editor and persistence:** the Fabric module list dispatches preview, bounds, toggle, drag, scale and reset. LiteLoader's active SettingsBoard opens HudEditorScreen, whose provider enumerates HudModuleId and delegates to TimerHudRenderer. The visibility, X, Y and scale keys are present in the persisted options, not just declared as fields.
- **Registration:** all 13 select the same core MinedBlockOverlayState under its existing logical path. Added its ten missing consumers to the existing ownership record and included that class in LiteLoader's compile filter. No new standalone input was needed.

## Current status after the original matrix

- **Active Diggers:** all 13 targets receive live presence and have HUD dispatch. The ten backports provide an independent, default-off panel in Move HUD. On 1.17.1 and 26.1.2 it consumes the linked account's social stream, clears on disconnect and honors the friends filter; the panel is not a second copy of the tab list.
- **Achievements:** all 13 have unlock notifications. The three reference builds keep their custom card; the backports use native notifications. On 1.17.1 and 26.1.2, new session evidence is stored per player, previously unlocked awards are imported silently, and historical sessions with no owner are not attributed to the current player. Their native notification is not a port of the full advancement-tree interface.
- **World playtime:** the ten backports add an independent above-hotbar display. It waits for the server's native playtime statistic, advances between samples while playing, and does not carry a baseline across connections. This is world time, not session length. The reference versions additionally track cumulative MMMod and all-worlds playtime.
- **T (before only):** the table records which wrappers had the older ladder. All 13 now select `core/src/main/java/com/mmm/tracker/CollectionProgress.java`, with the shared 1.21 16-tier ladder and its collection-specific caps. The parent owner reports the core save-migration test passed. This HUD pass did not change progression or entitlement.
- **S (resolved in source):** 1.17.1, 1.20.1 and 26.1.2 now offer **MMM Leaderboard** in Scoreboard > Display. It defaults off. Choose a website ranking there; Blocks uses the pinned collection, or stone if none is pinned. A nonempty result replaces the display only. While disabled, loading, empty, or failed, the ordinary scoreboard uses its existing visibility and layout settings. Website paging is separate from objective paging; sync and export still read the real objective. LiteLoader already had a separate provider.
- **W (before only):** 1.17.1 and 1.20.1 now refresh linked-player collection snapshots, present local milestones, and persist a bounded public-chat outbox. Sending is gated by the visible **Collection Milestones** preference and the chat switch. Local progress and the overlay rank lookup do not depend on successfully sending a message. No live authenticated delivery was tested in the HUD pass.
- **G:** all 13 now have session sampling, a reachable graph renderer and a settings control. Previously, even the two reachable Fabric render branches had no sampled history. The old default-true, ineffective flag is not interpreted as permission to display a newly functional graph; those targets use the default-off `mmmMiningHudSpeedGraphEnabled` preference and require a one-time opt-in. The three targets with the existing default-off preference retain it. Rendering still requires the mining tracker, a visible HUD and session data.
- All selected mining HUDs consult pinned-collection state and the displayed mining rate; all selected timer states delegate the estimated hourly rate to MiningStats. These are source observations, not new timer, sync, or server-side acceptance tests.

## Tests and limits

The C/G check compiled selected production classes directly against each wrapper's cached game dependencies, without occupying a Gradle slot. Run `python tools/tests/collection-overlay/check-hud.py`. All 13 passed the default-off and compiled sampler/renderer call checks; all 11 with an advancement manager passed first-use versus historical backfill; all eight new panels passed opt-in, tab independence, friends filtering, pagination and empty-live-panel checks. Disassembly is under `build/hud-parity/<target>/calls.txt`. These are not in-game screenshots.

All three build owners received [the C/G source freeze](../build/hud-parity/cg-freeze.json), SHA-256 `8c3267f02dd67f2318cad5d5397d9eec2a23b039b4b3ec8a5cc0655f84aa653f`. It records per-target selected paths and raw file hashes, not a package digest or a freeze of other owners' work.

The isolated wrapper check uses each version's cached game classpath and compiled dependencies; 26.1.2 can use its cached unobfuscated jar for unchanged dependencies. It is not a substitute for compiling the whole dirty tree or validating a packaged SHA. The hookup pass captured the actual selected source paths and line numbers in [hookup.json](../build/overlay-check/hookup.json).

Two offline JUnit fixtures passed on each wrapper (26 passes). One exercises grouped counts, actual-vs-grouped icon, sample throttling, delayed rank, idle expiry, completion, layout bounds and world clearing. The other writes and reads the real persisted config list in memory and verifies TimerHudRenderer.isVisible plus the restored X, Y and scale. No settings file, mod installation, publish task, or live website request is needed.

From the repository root, with the existing offline build caches populated:

```powershell
python tools/tests/collection-overlay/run.py
python tools/tests/collection-overlay/audit.py
python tools/tests/collection-overlay/run.py --fixture-only
```

Per-target fixture output is in `build/overlay-check/<target>.fixture.log`. A later full-source retry ran concurrently with edits to competition mining and encountered unresolved competition dependencies; use the owner's final wrapper matrix for combined-build status.

**Visual exceptions:** the ten new ports fade the panel and text but draw the native item icon at full opacity until dismissal. Their idle editor sample uses stone when there is no selected block. They expose the toggle through Move HUD; a separate settings-board row was not added in shared settings-owner files. No new in-world mining run, pixel comparison, mouse drag, authenticated rank request, or LiteLoader+Forge launch was performed for this change.
