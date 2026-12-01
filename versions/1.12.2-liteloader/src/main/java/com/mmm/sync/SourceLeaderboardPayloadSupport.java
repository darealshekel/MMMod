package com.mmm.sync;

import java.util.Comparator;
import java.util.ArrayList;
import com.mmm.tracker.MiningStats;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;

final class SourceLeaderboardPayloadSupport
{
    private SourceLeaderboardPayloadSupport()
    {
    }

    static SourceLeaderboardSnapshot adjustLocalRow(SourceLeaderboardSnapshot raw, String username)
    {
        if (raw == null || username == null) return raw;
        List<SourceLeaderboardEntry> adjusted = new ArrayList<>();
        long removed = 0L;
        for (SourceLeaderboardEntry row : raw.entries())
        {
            if (!username.equalsIgnoreCase(row.username()))
            {
                adjusted.add(row);
                continue;
            }
            long digs = MiningStats.adjustRawTotal(raw.objectiveTitle(), row.digs());
            removed += row.digs() - digs;
            if (digs > 0) adjusted.add(new SourceLeaderboardEntry(row.username(), digs, row.rank()));
        }
        if (removed == 0L) return raw;
        adjusted.sort(Comparator.comparingLong(SourceLeaderboardEntry::digs).reversed()
                .thenComparingInt(SourceLeaderboardEntry::rank));
        for (int i = 0; i < adjusted.size(); i++)
        {
            SourceLeaderboardEntry row = adjusted.get(i);
            adjusted.set(i, new SourceLeaderboardEntry(row.username(), row.digs(), i + 1));
        }
        return new SourceLeaderboardSnapshot(raw.serverName(), raw.objectiveTitle(), raw.capturedAtMs(),
                Math.max(0L, raw.totalDigs() - removed), adjusted);
    }

    static FilterResult filterEntries(Minecraft client, List<SourceLeaderboardEntry> entries)
    {
        List<SourceLeaderboardEntry> validEntries = entries == null
                ? List.of()
                : entries.stream()
                        .filter(SourceLeaderboardEntry::isValid)
                        .sorted(Comparator.comparingInt(SourceLeaderboardEntry::rank))
                        .toList();

        Map<String, SourceLeaderboardEntry> rowsByIdentity = new LinkedHashMap<>();
        Map<String, IdentityEvidence> identityEvidence = new LinkedHashMap<>();
        Set<String> fakeUsernames = new LinkedHashSet<>();
        long removedDigs = 0L;

        for (SourceLeaderboardEntry entry : validEntries)
        {
            String username = entry.username();
            String identityKey = "name:" + username.toLowerCase(Locale.ROOT);
            PlayerInfo playerListEntry = CarpetFakePlayerDetector.findPlayerInfo(client, username);

            if (playerListEntry != null && CarpetFakePlayerDetector.isConfirmedFakePlayer(client, playerListEntry))
            {
                fakeUsernames.add(username.toLowerCase(Locale.ROOT));
                removedDigs += entry.digs();
                continue;
            }

            IdentityEvidence evidence = null;
            if (playerListEntry != null
                    && playerListEntry.getProfile() != null
                    && playerListEntry.getProfile().getId() != null
                    && playerListEntry.getProfile().getName() != null
                    && playerListEntry.getProfile().getName().isBlank() == false)
            {
                username = playerListEntry.getProfile().getName();
                identityKey = "uuid:" + playerListEntry.getProfile().getId();
                evidence = new IdentityEvidence(username, playerListEntry.getProfile().getId().toString());
            }

            SourceLeaderboardEntry normalized = new SourceLeaderboardEntry(username, entry.digs(), entry.rank());
            SourceLeaderboardEntry existing = rowsByIdentity.get(identityKey);
            if (existing == null)
            {
                rowsByIdentity.put(identityKey, normalized);
            }
            else
            {
                removedDigs += Math.min(existing.digs(), normalized.digs());
                if (normalized.digs() > existing.digs()
                        || (normalized.digs() == existing.digs() && normalized.rank() < existing.rank()))
                {
                    rowsByIdentity.put(identityKey, normalized);
                }
            }

            if (evidence != null)
            {
                identityEvidence.put(username.toLowerCase(Locale.ROOT), evidence);
            }
        }

        List<SourceLeaderboardEntry> filteredEntries = rowsByIdentity.values().stream()
                .sorted(Comparator.comparingInt(SourceLeaderboardEntry::rank))
                .toList();
        return new FilterResult(
                filteredEntries,
                Set.copyOf(fakeUsernames),
                removedDigs > 0L,
                removedDigs,
                Map.copyOf(identityEvidence));
    }

    static long resolveTotal(SourceLeaderboardSnapshot snapshot, List<SourceLeaderboardEntry> entries)
    {
        long reportedTotal = snapshot == null ? 0L : Math.max(0L, snapshot.totalDigs());
        long rowTotal = entries == null ? 0L : entries.stream().mapToLong(SourceLeaderboardEntry::digs).sum();
        return Math.max(reportedTotal, rowTotal);
    }

    static long resolveTotal(SourceLeaderboardSnapshot snapshot, FilterResult filtered)
    {
        long reportedTotal = snapshot == null ? 0L : Math.max(0L, snapshot.totalDigs());
        long adjustedReportedTotal = Math.max(0L, reportedTotal - filtered.removedDigs());
        long rowTotal = filtered.entries().stream().mapToLong(SourceLeaderboardEntry::digs).sum();
        return Math.max(adjustedReportedTotal, rowTotal);
    }

    record IdentityEvidence(String username, String minecraftUuid) {}

    record FilterResult(
            List<SourceLeaderboardEntry> entries,
            Set<String> fakeUsernames,
            boolean filterCollapsedScoreboard,
            long removedDigs,
            Map<String, IdentityEvidence> identityEvidence
    )
    {
        IdentityEvidence identityFor(SourceLeaderboardEntry entry)
        {
            if (entry == null || entry.username() == null)
            {
                return null;
            }
            return this.identityEvidence.get(entry.username().toLowerCase(Locale.ROOT));
        }
    }
}
