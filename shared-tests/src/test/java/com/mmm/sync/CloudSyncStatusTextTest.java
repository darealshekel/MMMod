package com.mmm.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class CloudSyncStatusTextTest
{
    @Test
    void retryRequiresTheOriginalLauncherEvenWhenUsernamesMatch()
    {
        String original = "9677b02a-7bba-48a8-a1e3-c165141b00d5";
        String other = "a0330766-8b23-4dcb-ab9c-7346ce9d92ff";
        com.google.gson.JsonObject saved = new com.google.gson.JsonObject();
        saved.addProperty("username", "SameName");
        saved.addProperty("minecraft_uuid", original);
        assertEquals(SyncSendResult.Outcome.RETRY, WebsiteLinkManager.accountError(saved, false, "", original).outcome());
        assertEquals(SyncSendResult.Outcome.DROP, WebsiteLinkManager.accountError(saved, false, other, original).outcome());
        assertEquals(SyncSendResult.Outcome.DROP, WebsiteLinkManager.accountError(saved, false, original, other).outcome());
        org.junit.jupiter.api.Assertions.assertNull(WebsiteLinkManager.accountError(saved, false, original, original));

        saved.remove("minecraft_uuid");
        assertEquals(SyncSendResult.Outcome.DROP, WebsiteLinkManager.accountError(saved, false, original, original).outcome());
        saved.addProperty("minecraftUuid", original);
        assertEquals(SyncSendResult.Outcome.DROP, WebsiteLinkManager.accountError(saved, true, original, "").outcome());
        saved.addProperty("minecraft_uuid", other);
        assertEquals(SyncSendResult.Outcome.DROP, WebsiteLinkManager.accountError(saved, true, other, "").outcome());
        saved.addProperty("minecraft_uuid", original);
        org.junit.jupiter.api.Assertions.assertNull(WebsiteLinkManager.accountError(saved, true, original, ""));
    }

    @Test
    void explainsCommonRetryFailuresInPlainLanguage()
    {
        assertEquals(
                "The MMM sync service is temporarily unavailable.",
                CloudSyncManager.friendlyFailureReason("MMM sync is temporarily disabled."));
        assertEquals(
                "The website did not respond in time.",
                CloudSyncManager.friendlyFailureReason("request timed out"));
        assertEquals(
                "The website asked MMM to wait before trying again.",
                CloudSyncManager.friendlyFailureReason("HTTP 429"));
    }

    @Test
    void explainsRejectedWebsiteLinks()
    {
        assertEquals(
                "Website link required. Generate a new mod link code.",
                CloudSyncManager.friendlyFailureReason("Website link expired or was rejected."));
    }

    @Test
    void preservesUsefulUnknownServerMessages()
    {
        assertEquals(
                "Source approval is still pending.",
                CloudSyncManager.friendlyFailureReason("Source approval is still pending"));
    }

    @Test
    void startsCooldownForAcceptedOrServerConfirmedSourceSyncs()
    {
        assertEquals(0L, CloudSyncManager.sourceSyncCadenceAnchor(
                "{\"ok\":true,\"source_sync_accepted\":false}"));
        assertTrue(CloudSyncManager.sourceSyncCadenceAnchor(
                "{\"ok\":true,\"source_sync_accepted\":true}") > 0L);

        String nextSync = Instant.ofEpochMilli(CloudSyncManager.nextUtcDailyResetMs(System.currentTimeMillis())).toString();
        String cooldownResponse = "{\"ok\":true,\"source_sync_accepted\":false,\"sync_skipped\":true,"
                + "\"reason\":\"24_hour_cooldown\",\"next_sync_at\":\"" + nextSync + "\","
                + "\"sync_policy\":{\"interval_ms\":86400000}}";
        assertTrue(CloudSyncManager.sourceSyncCadenceAnchor(cooldownResponse) > 0L);
    }

    @Test
    void explainsScoreboardAcceptanceAndMissingEvidence()
    {
        assertEquals(
                "No valid mining scoreboard was sent. Choose one with Sync Scoreboard.",
                CloudSyncManager.sourceSyncResponseDetail(
                        "{\"reason\":\"no_mining_scoreboard_evidence\"}", false, false, false));
        assertEquals(
                "Accepted scoreboard Digs [Total] with 17 players / 26,907,214 blocks. Next sync at 00:00 UTC.",
                CloudSyncManager.sourceSyncResponseDetail(
                        "{\"source_sync_accepted\":true,\"source_sync\":{\"objective_title\":\"Digs [Total]\",\"player_count\":17,\"total_blocks\":26907214}}",
                        false, true, false));
    }

    @Test
    void schedulesEachSourceAtTheNextUtcDailyReset()
    {
        long beforeReset = Instant.parse("2026-08-14T23:59:30Z").toEpochMilli();
        long afterReset = Instant.parse("2026-08-15T00:00:00Z").toEpochMilli();

        assertEquals(afterReset, CloudSyncManager.nextUtcDailyResetMs(beforeReset));
        assertTrue(CloudSyncManager.hasSyncedDuringCurrentUtcDay(
                Instant.parse("2026-08-14T12:00:00Z").toEpochMilli(), beforeReset));
        assertEquals(false, CloudSyncManager.hasSyncedDuringCurrentUtcDay(beforeReset, afterReset));
        assertTrue(CloudSyncManager.isSyntheticCooldownAnchor(afterReset, afterReset));
        assertEquals(false, CloudSyncManager.isSyntheticCooldownAnchor(
                Instant.parse("2026-08-15T00:00:01Z").toEpochMilli(), afterReset));
    }
}
