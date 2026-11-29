# Website competition sync (anti-cheat, weekly Fastest 100K, Push Tokens)

What the mod sends and reads for the website's Mining Rating, weekly payouts and session quarantine.
The website is authoritative: it derives flags, validates runs and decides whether a Push Token is spent.

## Payload additions

`session.anti_cheat` (every synced session, current session only):

```json
{ "fast_left_click_blocks": 1200, "no_click_blocks": 14, "fast_left_click_active_seconds": 420 }
```

- `fast_left_click_blocks`: blocks broken while Tweakeroo's Fast Left Click toggle was on (read by reflection
  from `fi.dy.masa.tweakeroo.config.FeatureToggle.TWEAK_FAST_LEFT_CLICK`; false when Tweakeroo is absent).
  The website removes them from manual totals.
- `no_click_blocks`: blocks broken while the attack key was not held and FLC was off.
- `fast_left_click_active_seconds`: time FLC stayed on during active mining (gaps over 5 s are not counted).

The website flags the session (`NO_CLICK_BREAKS` at >= 500 blocks and >= 2 % of the session;
`FAST_LEFT_CLICK_EXTENDED` at >= 30 min of FLC) and holds it for admin review. A held session counts toward
nothing (ratings, leaderboards, Fastest 100K, MMMoney) until an admin approves it.

`mining_records.weekly_fastest_100k` (only when there is a run to report):

```json
{ "seconds": 6120, "started_at": "2026-11-24T10:00:00Z", "finished_at": "2026-11-24T11:42:00Z",
  "session_key": "sess_1764...", "paused_seconds": 40 }
```

- Fastest 100,000 consecutive blocks inside one session, wall-clock time, pauses inside the run <= 180 s.
- Runs under 5,000 s (20 blocks/s) are ignored. A run belongs to the Monday-Sunday UTC week it finished in.
- Last week's run is still sent during the first 24 h of the new week (the website's grace window).
- The in-memory window restarts when the game restarts or a session is restored.

## Push Tokens

- Bought on the website (150 MMMoney). Every sync response carries `push_tokens`,
  `last_push_token_used_at` and `push_token_available_at`; `PushTokenState` mirrors them.
- `/mmm push` queues ONE full source sync as a forced queue item (`QueuedSyncItem.forcePush`, saved with the
  queue). Only that item is sent with `?force=true`; older queued sessions are never forced. If a newer live
  payload replaces the queued item, it stays forced.
- Only the forced item's own answer completes the push (`completeForcedPush`). Other answers just mirror the
  balance. A push whose item is dropped, or that stays unanswered for 15 minutes, stops blocking `/mmm push`.
- The client's daily cadence timer is not touched. The website spends a token only if today's source sync was
  already used, at most one per hour.

## Input timing for the anti-cheat counters

The attack-key and Fast Left Click state are captured when the block is hit (`trackAttack` / `beginBreak`)
and carried to the confirmed break, so releasing the key between the hit and the break confirmation is not
counted as a no-click break.

## Kill switches (JVM flags, all on by default)

| Flag | Effect |
| --- | --- |
| `-Dmmm.sessionAntiCheat=false` | Stop sending `session.anti_cheat`. Developer-only on purpose: the website holds sessions from builds that should send it but don't, so this is not a way around the checks. |
| `-Dmmm.weeklyFastest100k=false` | Stop sending `mining_records.weekly_fastest_100k`. |
| `-Dmmm.pushTokens=false` | `/mmm push` refuses to run. |

## Version coverage

| Builds | Status |
| --- | --- |
| 1.19.4, 1.21.1, 1.21.4, 1.21.6 (`adapters/shared`) | Fully wired: counters, weekly 100K, Push Token mirror, `/mmm push`, forced queue item |
| 1.21, 1.21.11 (`adapters/shared/compat/1.21-fabric`) | Fully wired, same as above |
| 1.20.1 | Shares the queue manager only (forced items work if queued); payload and `/mmm push` not wired |
| 1.12.2, 1.17.1, 26.1.2, 26.2, 26.3 | Not wired (own copies of the classes) |

The domain logic is in `core` (`SessionAntiCheatCounters`, `WeeklyFastest100kTracker`, `PushTokenState`,
`CompetitionSyncSwitches`) and `adapters/shared` (`TweakerooFastLeftClick`), so wiring another version means
calling the same methods from its own `MiningStats`, break detector, `CloudSyncManager`, `SyncQueueManager`
and `MmmClientCommands`.
