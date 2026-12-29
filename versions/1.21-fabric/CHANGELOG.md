# Changelog

## 1.0.26 - Unreleased

- Replay recorded digs locally, review session details and see the most mined block.
- Resize or hide first-person hands and held items independently.

## 1.0.25 - 2026-12-15

- Add optional shulker autofill with an editable item list and a configurable hotkey.
- Show the same Blocks/hr rate in the HUD and in sync.

## 1.0.24 - Release candidate

- Ignore breaks while Tweakeroo Fast Left Click applies to the held item, without adding them back on sync. Keep mining counters responsive during ordinary digging.
- Tier name tags show the total and username without team labels, preserving the server's name color. Website supporter names shimmer in their role gradient, including in Active Diggers.

## 1.0.23 - Settings and Collections

- New Settings and Collections boards, with a direct Website Link and a vanilla book icon.

## 1.0.22 - Shared core

- Build shared MMM code from one repository while preserving this version's existing features.
- Keep Minecraft/loader integrations in version-specific adapters.
- No new sync rules or required extra mod installation.

## 1.0.21 - Minecraft 1.21

See `docs/1.0.21-fixes.md` and `docs/1.0.21-verification.md` for the released reliability fixes and verification scope.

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
