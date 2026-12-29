# Changelog

## 1.0.26 - Unreleased

- Replay recorded digs locally, review session details and see the most mined block.
- Resize or hide first-person hands and held items independently.

## 1.0.25 - 2026-12-15

- Add optional shulker autofill with an editable item list and a configurable hotkey.
- Show the same Blocks/hr rate in the HUD and in sync.

## 1.0.24 - First Minecraft 1.21.10 release

- First Fabric wrapper for Minecraft 1.21.10, including the shared anti-FLC mining and sync rules.
- Active checkpoints and finished history retain the session-start mod version.
  Sync sends it as `session.mod_version`; unknown origins are omitted, never inferred from the uploader.
