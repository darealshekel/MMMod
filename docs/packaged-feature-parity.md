# Packaged event and name parity

Run from the project root **after** wrapper owners finish their builds. The matrix is the passing
`matrix.txt` from `verify-anti-flc.py --audit-built`, not the old staging manifest:

```powershell
python tools/verify-feature-parity.py --jdk "C:/Program Files/Java/jdk-26" --matrix build/verify-anti-flc/20261201-103606/matrix.txt
```

The default selection is all of `versions.json`, including LiteLoader and 1.21.10. For a single
retry, append e.g. `--target 1.21.10-fabric`. Each run creates its own JSON under
`build/feature-parity/`. Exit 0 means **all selected packaged fixtures and static checks passed**,
not that every feature rendered in-game. UI receipts are reported separately, not required for this exit code.

Requires Python 3.10+, a JDK 25+ for the complete matrix, JUnit 5.11.4/Platform 1.11.4 in the
warm `--gradle-home`, and the previous packaged verifier's `client.args` and game jars under
`build/verification/1.0.24/runs` (or `--client-runs`). The argument files are read as classpath
data, never executed. The resolver accepts Mojang manifest libraries in Gradle, Prism, Modrinth or
other cache paths, and uses each 1.x Fabric run's remapped client. For LiteLoader supply the
installed 1.12.2 Prism tree with `--prism-root` if not at the default. No downloads, Gradle,
game launches, staging, or publishing. An unavailable prerequisite is not a passing test.

| Evidence | What it measures |
| --- | --- |
| Event | The shared `UnearthedEventTest` runs against packaged parser/poller classes: progress vs raw/goal, invalid counters and envelopes, event window, single-flight, throttle, stale and out-of-order responses. Clock and HTTP result are fixtures. |
| Tier payload | The shared `PlayerTagPayloadTest` checks parsed totals/colors, abbreviation, lookup boundaries and fallback payloads. |
| Supporter roles | Offline role parsing, normalized lookup, opt-out, admin/owner/plus handling, expiry, exact palette stops and timed samples. Only the cache is seeded. |
| Name components | Calls the packaged formatter on real game text. Checks a username split across styled nodes, affixes, missing/ambiguous names, tier-only and supporter-only modes, duplicate decoration, static tier/divider and animated glyph colors. Legacy exercises flattened vanilla formatting and its marker sampler. |
| Static hooks | Checks packaged mod identity, declared client mixins and constant-pool references for event rendering and color sampling. Not an executed injection. |
| Screens | Identifies existing packaged screen receipts matching this SHA, including candidate receipts. These cover menus, not event rendering. Receipt metadata lookup, not a new client run. |

Each target gets a private archive snapshot and disposable fixture JVMs. Only tests/launcher are
compiled; the runner checks subject code sources and never uses loose QA production classes.
The SHA is checked against the optional audit pin, again after testing the wrapper, and for all
targets after the matrix finishes. A rebuild invalidates that target's result.

**Remaining in-world check:** use the exact reported SHA (both loader modes on 1.12.2). With a
controlled live event snapshot, check title/progress and clamped fill with zero and multiple
vanilla bars, HUD-hidden, disabled, stale and cutoff states. Check team/tab/chat/active-digger
names with tier only, role only, both and neither, checking that only the username animates.
Record loader, SHA, fixture/time, render surface, images or framebuffer assertions and logs.
The headless fixture does not exercise those render paths, network transport, or server integration.
