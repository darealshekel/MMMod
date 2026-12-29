# Changelog

## 1.0.26 - Local preview

- Mining visuals > First person: resize either hand and its held items independently (0-150%), turn off Hand View, or hide only bare arms.

- Settings > Tools > Summary and saved runs in History now open Full details directly. Use Replay for a recorded dig. Ending a session still opens the flyover first.

- Review your mining area in a session flyover. Open Full details for pace, activity and the searchable block breakdown.
- Follow the trail of mined blocks through turns, a slow close-up and a final pullback. Blocks break in order with brief gold flashes and textured chips.
- An automatic wide timelapse restores the starting terrain and shows the excavation from a single fixed angle.
- The flyover shows your most mined block, its item icon and its percentage of all blocks mined in the session.
- Hear the materials breaking during both passes without wind or sweep sounds. A 200,000-block replay takes about 23 seconds, including the pullback and final timelapse.
- Flights open with the full recorded terrain. Use Cutaway to see buried sections, or reopen the latest short dig locally via Session History without adding it to synced stats.
- Compare Before and After from the same angle, even for older recordings without break order.

## 1.0.25 - 2026-12-15

- Adjust first-person mining swing speed under Visuals (-20 to +20 animation ticks/s, default 0). Block-breaking speed is unchanged.

- Move HUD: split, drag and resize individual HUD features, or join them back to the main HUD. Keep the HUD visible in inventory.
- Remove the collection overlay's solid background in gameplay and Move HUD.
- Add optional shulker autofill with an editable item list and a configurable hotkey.
- Show the same Blocks/hr rate in the HUD and in sync.

## 1.0.24 - Release candidate

- Ignore breaks while Tweakeroo Fast Left Click applies to the held item, without adding them back on sync. Keep mining counters responsive during ordinary digging.

## 1.0.23 - Settings and Collections

- New Settings and Collections boards, with a direct Website Link and a vanilla book icon.

## 1.0.22 - Shared core

- Build shared MMM code from one repository while preserving this version's existing features.
- Keep Minecraft/loader integrations in version-specific adapters.
- No new sync rules or required extra mod installation.

## 1.0.20.1 - 2026-10-03

- Linking enables personal progress sync without canary access; public source changes still require approval.
- Creative, Spectator and unknown game modes cannot upload mining data. Unsafe old queue items are discarded.
- Personal progress and ended sessions can sync during the public source cooldown.
- Added pending-review backoff and clearer personal/public sync receipts. Public updates follow the UTC daily reset.
- Existing version-specific features remain unchanged.

## 1.0.20 - 2026-09-16

See [the release summary](RELEASE-1.0.20.md) for all new 1.0.20 features.

- Added collection rank and Top % to details, tooltips, and pinned HUD progress using synced MMM block rankings.
- Added intermediate tiers for low-cap collections, set Scaffolding to 1M, and made every completion tier accessible with red/green glass panes.

- Fixed rank estimates using old spreadsheet ranks instead of current profile-aligned totals. Both lookups now request current data and reject unverified fallback rows.

- Added Rank Overtake Estimate under Settings > HUD Content for Minecraft 1.21.
- Shows the next manual leaderboard player, the remaining block gap, and estimated active mining time using the HUD Blocks/hr pace.
- Estimated ranks advance with new local mining before sync. The official website rank stays separate; local progress is saved and reconciled against newly published increases.
- Website targets refresh in the background every five minutes and after successful sync. Pauses are excluded from pace.

## 1.0.19 - 2026-08-19

### Added

- Added an MMM tab to Minecraft Advancements for session hours, mining streaks, Best Hour speed, endurance, and consistent-session goals.
- Added live advancement progress, MMM advancement toasts, and advancement announcements for linked MMM Chat players.
- Added an optional MMM Chat slur filter, an ignored-player list in Settings, and `/mmm chat ignore`, `unignore`, and `ignored` commands.
- Added verified Minecraft UUID evidence to source scoreboard rows when the player is present in Tab.
- Added client-side filtering for confirmed Carpet fake players in complete source scoreboard snapshots.

### Changed

- Source sync cooldowns now reset per source at `00:00 UTC` instead of using a rolling 24-hour timer.
- Session Best Hour is now stored with each session and lifetime advancement progress is rebuilt from shared cross-version session history.
- Expanded the shared block breakdown catalog and kept the mod, sessions, timer stats, and website payloads on the same accepted block list.

### Fixed

- Fixed session summaries and speed advancements losing the saved Best Hour after a restart.
- Fixed fake or duplicate scoreboard rows remaining in the source total after they are removed from a full sync snapshot.
- Fixed MMM Chat remaining selected after the chat screen closes.
- Fixed No Swinging Animation not covering hoes and shears.

## 1.0.18.1 - 2026-07-29

### Added

- Added Minecraft and MMM channel tabs directly above the normal chat input.
- Added global MMM Chat for website-linked players without sending messages to the current server.
- Added global daily-goal milestones from linked players across servers and singleplayer worlds.
- Added separate settings for MMM Chat messages and milestone messages.
- Added a saved 0-100% MMM menu background opacity slider.

### Changed

- Menu opacity now updates live without dimming text, controls, or borders.
- In singleplayer, active sessions now pause while ESC is open or Minecraft is paused, then resume when play continues.
- Session History and Summary now separate active **Session IGT** from total **Session Time**, including pauses.

## 1.0.18 - 2026-07-29

### Changed

- Reduced temporary allocations in mining history, HUD, scoreboard, and breaking-indicator updates.
- Coalesced repeated background saves so slow storage cannot build an unbounded queue.
- Changed the session hotkey to explicitly start or end and save a session.
- Session summaries now show the best hour reached during that session.
- Sessions with at least 10,000 blocks are saved without requiring a minimum duration.

### Fixed

- Reduced long-session memory use, garbage-collection stutters, and frame-time spikes.
- Fixed qualifying short sessions being discarded when ended from the hotkey.
## 1.0.17 - 2026-07-28

### Added

- Bundled Fabric API, so MMMod now only requires Fabric Loader.
- Added colored breaking indicators that replace the vanilla crack overlay.
- Added Move Scoreboard, Transparent Tab, Tab-list commas, and scoreboard appearance controls.
- Added a per-source sync scoreboard selector.
- Added a searchable hotkey screen with two-key chords and `Escape` to unbind.
- Added a configurable Perimeter Wall Helper block list.
- Added tests for config storage, sync scoreboard selection, timers, and rolling mining speed.

### Changed

- Replaced the old config and hotkey libraries with MMMod-owned settings, color picker, hotkeys, and render helpers.
- Moved mining helpers into Settings and Visuals, and removed the separate Feature Toggles screen.
- Updated the Scoreboard screen with MMM-styled toggles, sliders, paging, movement, and editing tools.
- Moved periodic session, timer, calendar, config, and sync-queue saves off Minecraft's render thread.
- Replaced repeated mining-metric scans with a fixed-size rolling buffer.
- Reduced scoreboard evidence scans and source-identity refreshes without delaying visible values.
- Disabled hidden Speed Graph sampling while the feature remains unavailable.

### Removed

- Removed MaLiLib and Tweakeroo dependencies.
- Removed the duplicate Feature Toggles screen.

### Fixed

- Reduced stutters and freeze frames caused by disk writes, scoreboard scans, and metric recalculation.
- Fixed World Total switching between unrelated objectives or drifting from the selected source total.
- Fixed scoreboard changes inflating active session totals.
- Fixed website sync selecting project or non-mining scoreboards.
- Fixed Tier / Name Tag decorations being mistaken for server scores.
- Fixed `X + V` and other ordered two-key hotkeys.
- Fixed breaking indicators for normal and instant-mined blocks.
- Fixed settings, colors, and hotkeys not persisting correctly.

## 1.0.16 - 2026-07-24

### Added

- Added a Minecraft 1.21.6 build with the complete 1.0.16 feature set.
- Added `/mmm timer pause` to pause the timer and its run stats.
- Added Red Sand, Moss Block, Mud, and Coarse Dirt to block breakdowns.
- Added clearer sync messages for linking, cooldowns, uploads, and retries.
- Added daily-goal chat messages and pickaxe animations at every 25% milestone beyond 100%.
- Typing anywhere in MMMod Settings now starts a search automatically.

### Changed

- The 24-hour sync cooldown now applies separately to each source.
- World Total and website sync now use the validated mining scoreboard exactly, with supported tool-use totals as the fallback.
- Settings, sessions, calendars, and queued syncs now recover more safely after interrupted or malformed saves.

### Fixed

- Fixed unrelated scoreboards, such as sprint distance, replacing mining totals.
- Fixed World Total drifting after local mining and refusing corrected lower scoreboard values.
- Fixed the settings hotkey typing into search and made search properly editable.
- Fixed expired website links getting stuck in queued or retrying states.
- Fixed stale daily and weekly progress while keeping lifetime personal records.
- Fixed existing 1.0.15 settings not carrying over correctly.

## 1.0.15 - 2026-07-15

### Added

- Added a complete Scoreboard screen with sorting, paging, layout, opacity, export, record, and operator editing tools.
- Added score and Tab-list commas, score abbreviation, scoreboard visibility, team-chat, and scoreboard hotkeys.
- Added optional milestone sharing between linked MMMod players on the same server.
- Added Tier / Name Tags that show a player's website total before their name in chat, Tab, scoreboards, and world nametags.
- Added a hotkey for No Swinging Animation.

### Changed

- Website totals used by Tier / Name Tags now share the exact milestone colors used on MMM profiles and leaderboards.
- Minecraft team prefixes and suffixes are replaced by the MMM tag only when a matching website player is found.
- Tier / Name Tag totals keep one useful decimal without trailing zeroes, for example `18.5M` or `16M`.
- Tier / Name Tags load directly from the live canonical leaderboard API and report a concise result in the client log.
- Tier / Name Tags keep their last verified value through Tab-list refreshes and ignore older totals.
- Goal milestone messages were rewritten to be shorter and more natural.
- The settings sidebar now includes the dedicated Scoreboard screen below Summary.

### Removed

- No existing MMMod features were removed in this release.

## 1.0.14 - 2026-07-14

### Added

- Added a search bar to settings.
- Added an optional Daily Goal bar to the main HUD. It is off by default.
- Added `mmmToggleTab` and a hotkey for keeping the player list open.
- Added translucent lava with adjustable opacity.

### Changed

- World Total now uses supported tool scoreboards when a server has no total scoreboard.
- Timer and Block Stats controls are now grouped under HUD Content and HUD Layout.
- HUD modules can scale down to 25%, and their move boxes now fit their content.
- Lava opacity changes now apply correctly.

### Removed

- Removed the separate Timer and Block Stats settings cards.
- Hid the unfinished Speed Graph and removed unused HUD move boxes.

## 1.0.13 - 2026-07-10

### Daily goals and notifications

- Replaced editable notification thresholds with fixed 25%, 50%, 75%, and 100% milestones.
- Added independent custom OGG sounds for every milestone, with preview and reset controls.
- Added built-in success sounds for 25%/50%/75% and a completion sound for 100%.
- Added configurable whole-number or 1-3 decimal-place goal percentages.
- Made the daily `00:00 UTC` reset mandatory and removed its disable toggle.
- Added the vanilla-style goal XP bar and daily-goal line below the Tab player list.
- Added continuous red-to-green progress coloring and hue cycling beyond 100%.
- Matched milestone chat colors to the live goal percentage color.
- Rewrote milestone messages in clearer, more natural language.

### Settings and interface

- Rebuilt MMMod settings around the MMM black/red design system.
- Added responsive layouts for different Minecraft GUI scales.
- Unified remaining vanilla buttons with MMMod's settings-button styling.
- Removed duplicate controls from the Feature Toggles screen.
- Added menu, HUD, graph, and Block ESP color controls.
- Added draggable/resizable HUD modules and detailed visibility settings.

### Sessions, timer, and mining statistics

- Added automatic session start, idle pause, and resume behavior.
- Added rolling Blocks/sec, Blocks/hr, Blocks/min, current-hour, and best-hour statistics.
- Added the session-backed 1-second-to-24-hour challenge timer and boss-bar HUD.
- Added timer block statistics and a top-five completion screen.
- Improved cross-version session, daily, weekly, and personal-record storage.
- Improved disconnect/shutdown session persistence and deferred session synchronization.

### Mining tools

- Added adjustable Small Dig Items rendering.
- Added No Swinging Animation while keeping the held tool visible.
- Improved Block ESP, Flat Digger, and Perimeter Wall Dig Helper behavior.
- Added local repeated-position and mining-rate sanity checks.

### Website synchronization

- Disabled website synchronization by default for new installs.
- Added delta-based payload storage and queued retry handling.
- Improved scoreboard refresh, source totals, player rows, source identity, and block-breakdown payloads.
- Improved shared account linking and cross-version state handling.

### Fixes

- Fixed a cancellation-sensitive item-render matrix leak that could cause `Pose stack not empty` crashes in larger modpacks.
- Fixed MMMod screens colliding or overflowing at larger GUI scales.
- Fixed stale daily/weekly values and generated development runs leaking into saved history.
- Fixed timer, HUD visibility, color persistence, and project-screen issues.

## 1.0.11 - 2026-07-09

- Released the Minecraft 1.21 build.
- Improved full scoreboard refresh before sync payload creation.
- Improved authoritative source and player total synchronization.
- Fixed first-person no-swing rendering behavior and local record repair.

## 1.0.5 - 2026-04-16

- Added website account linking, queued cloud synchronization, source scanning, scoreboard parsing, and server favicon evidence.
- Restyled Website Link, Summary, Session History, Projects, and HUD panels.
- Improved session storage, pace visualization, and project management.

Older release notes remain available in [`CHANGELOG-1.0.5.md`](CHANGELOG-1.0.5.md).
