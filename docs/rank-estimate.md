# Rank estimate in 1.0.25

The HUD estimates a position; it never writes a rank or changes an official score.
It starts with the player's published main leaderboard total and adds locally
mined, eligible blocks not yet acknowledged for that account and world.
Overtaking requires one block more than the next player's total.

Each source upload saves a snapshot of the local mining counter in its queue
item. The counter is not sent to the website. An accepted response retires
only the blocks through that snapshot. Later mining, including blocks mined
while the request was in flight, stays pending. Retrying an older snapshot
cannot retire those blocks twice. A leaderboard refresh can change the public
baseline in either direction; it is not an acknowledgment for another world.

**Rollout:** deploy the website support for `rank_progress_accepted` before
distributing these clients. Both that flag and `accepted_public_totals` must
be boolean true. A successful personal sync, a cooldown, and an old website
response without the rank flag are not enough. If the leaderboard is cached
after acceptance, the estimate can temporarily be low until the next refresh.

**Upgrade:** old detailed caches retain their per-world counters but stop
adding their already-confirmed blocks. Older caches that contain only an
aggregate cannot tell which world supplied an old pending block. Only that
unattributed remainder uses published gains to reduce its estimate; new
per-world mining never uses this heuristic. Avoid switching back to a client
that writes the old cache format.

**Scope:** this is a local estimate, not a server-side event log. An upload
by another miner or a manual edit can change your published score independently.
Without a matching receipt this client cannot prove which of its own blocks
were included in such a change.

If the server applies an upload but its response is lost, a later cooldown
response is not proof that the retried snapshot was accepted. Those blocks
can remain in the estimate until the next confirmed source sync. The receipt
also confirms the score the server reported, not individual block breaks on
a server whose scoreboard itself is delayed.
