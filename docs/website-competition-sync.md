# Website competition sync (anti-cheat, weekly Fastest 100K, Push Tokens)

What the mod sends and reads for the website's Mining Rating, weekly payouts and session quarantine.
The website is authoritative: it derives flags, validates runs and decides whether a Push Token is spent.

## Which breaks count

MMMod samples Tweakeroo's live Fast Left Click (FLC) settings at the hit and applies the
decision when the break is confirmed. If Tweakeroo has no **Fast Left Click Allow Tools**
setting, no blocks count while FLC is on, regardless of held item, attack input or area
selection. Turning FLC off restores normal counting on the next hit.

| Survival mining with attack held on versions with Allow Tools | MMMod counts the break? |
| --- | --- |
| No Tweakeroo, FLC off, or Tweakeroo's area selector suppressing clicks | Yes |
| FLC on, restricted tool, Fast Left Click Allow Tools off | Yes |
| FLC on, restricted tool, Fast Left Click Allow Tools on | No |
| FLC on, empty hand or an item that does not need Allow Tools | No |

The tool classification follows the installed game generation. Without Tweakeroo, normal
survival counting applies. MMMod does not change Tweakeroo or the server scoreboard.

MMMod stores confirmed exclusions by player, world and block. It subtracts them from raw
scoreboard and vanilla-stat evidence, not from already-filtered sessions or queued payloads.
This protects syncs made by the observing installation after a normal restart. It cannot
detect FLC on another player's computer, correct an upload made by a client without these
offsets, or retroactively identify automated breaks from before the update.

Two recovery limits matter: a hard crash before the batched offset write can lose recent
exclusions (normally about one second); and a reset scoreboard under the same world ID
can temporarily undercount, since a lower or stale score is not proof that the server reset.
Failed or denied predictions do not create an exclusion. A missing server acknowledgment
expires without a deduction. A separate rollback after the server acknowledged a successful
break is not distinguishable from another player replacing that block.

## Payload additions

`session.anti_cheat` (every synced session, current session only):

```json
{ "fast_left_click_blocks": 0, "no_click_blocks": 14, "fast_left_click_active_seconds": 420 }
```

- `fast_left_click_blocks`: older builds reported FLC blocks included in the session total.
  Updated builds omit these breaks from the session itself and send zero in this field so
  the website does not deduct them a second time.
- `no_click_blocks`: blocks broken while the attack key was not held and FLC was off.
- `fast_left_click_active_seconds`: time the input and held item permitted FLC while sampled
  in an active mining session (gaps over 5 s are not counted).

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
- On the original implementations, `/mmm push` queues ONE full source sync as a forced queue item (`QueuedSyncItem.forcePush`, saved with the
  queue). Only that item is sent with `?force=true`; older queued sessions are never forced. If a newer live
  payload replaces the queued item, it stays forced.
- Only the forced item's own answer completes the push (`completeForcedPush`). Other answers just mirror the
  balance. A push whose item is dropped, or that stays unanswered for 15 minutes, stops blocking `/mmm push`.
- The client's daily cadence timer is not touched. The website spends a token only if today's source sync was
  already used, at most one per hour.
- The 1.12.2, 1.17.1, 1.20.1 and 26.x adapters queue a separate immutable source snapshot. Only a
  response for the linked player can supply the balance. One explicit command authorizes one send of that
  snapshot, for up to 15 minutes. A personal-only payload cannot be forced. After a restart or an
  ambiguous transport failure the client will not retry with spending authorization. Check the website
  balance before requesting another push.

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

The table below describes the optional **competition payload features**, not the local
FLC counting rule, which applies to every wrapper independently of the telemetry switch.

| Builds | Status |
| --- | --- |
| 1.19.4, 1.21.1, 1.21.4, 1.21.6 (`adapters/shared`) | Fully wired: counters, weekly 100K, Push Token mirror, `/mmm push`, forced queue item |
| 1.21, 1.21.10, 1.21.11 (`adapters/shared/compat/1.21-fabric`) | Same original integration |
| 1.12.2, 1.17.1, 1.20.1, 26.1.2, 26.2, 26.3 | Hit-time input, weekly 100K, scoped telemetry and one-shot `/mmm push`. LiteLoader uses its own local command parser. |

On the six one-shot adapters, only the actual observed session receives live counters. History objects
do not inherit them, even if their start times match. Restoring a checkpoint starts a fresh weekly window;
because those checkpoints do not store anti-cheat counters for the earlier part, the restored session omits
`anti_cheat` rather than reporting partial counters as its complete record. A new session resumes reporting.

The domain logic is in `core` (`SessionAntiCheatCounters`, `WeeklyFastest100kTracker`, `PushTokenState`,
`CompetitionSyncSwitches`) and `adapters/shared` (`TweakerooFastLeftClick`), so wiring another version means
calling the same methods from its own `MiningStats`, break detector, `CloudSyncManager`, `SyncQueueManager`
and `MmmClientCommands`.
