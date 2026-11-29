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
- `/mmm push` arms one forced sync and queues a full source sync with `?force=true`, without touching the
  client's daily cadence timer. The website spends a token only if today's source sync was already used,
  at most one per hour. Any successful response disarms the request, so a token is never spent later by
  a sync the player did not force.

## Version coverage

| Feature | Wired in | Not yet wired (own copies of the classes) |
| --- | --- | --- |
| anti_cheat, weekly_fastest_100k, Push Token mirror | 1.19.4, 1.21.1, 1.21.4, 1.21.6 (shared `CloudSyncManager` + `MiningStats`) | 1.12.2, 1.17.1, 1.20.1, 1.21, 1.21.11 (own `CloudSyncManager`), 26.1.2, 26.2, 26.3 |
| `/mmm push` command | 1.19.4, 1.21.1, 1.21.4, 1.21.6, 1.21.11 | others (own `MmmClientCommands`) |
| `?force=true` on the sync request | 1.19.4, 1.20.1, 1.21.1, 1.21.4, 1.21.6, 1.21.11 | others (own `SyncQueueManager`) |

The domain logic is in `core` (`SessionAntiCheatCounters`, `WeeklyFastest100kTracker`, `PushTokenState`) and
`adapters/shared` (`TweakerooFastLeftClick`), so wiring another version means calling the same methods from
its own `MiningStats`, `CloudSyncManager`, `SyncQueueManager` and `MmmClientCommands`.

1.21.11 tracks counters and runs (shared `MiningStats`) but its own `CloudSyncManager` does not send them yet;
it also does not mirror the token balance, so `/mmm push` reports "no Push Tokens" there until it does.
