package com.mmm.social;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mmm.MMM;
import com.mmm.config.Configs;
import com.mmm.sync.WebsiteLinkManager;
import com.mmm.tracker.GoalMilestonePolicy;
import com.mmm.tracker.MiningStats;
import com.mmm.ui.MmmUi;
import com.mmm.util.UiFormat;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

public final class PublicChatClient
{
    public static final String PUBLIC_ROOM_ID = "5e2f7e9aa53b975bfb92affe138a51df82306936f2fb71acda97e51aeaf02e48";
    public static final int MAX_MESSAGE_LENGTH = 200;

    private static final String BASE_ENDPOINT = System.getProperty("mmm.socialEndpoint", "https://www.mmmaniacs.com/api/mod-social");
    private static final long RECONNECT_DELAY_MS = 5_000L;
    private static final long AUTH_RETRY_DELAY_MS = 60_000L;
    private static final long PRESENCE_HEARTBEAT_MS = 20_000L;
    private static final int MAX_SEEN_EVENTS = 256;
    private static final AtomicInteger THREAD_IDS = new AtomicInteger();
    private static final ThreadFactory THREAD_FACTORY = runnable -> {
        Thread thread = new Thread(runnable, "MMM social " + THREAD_IDS.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    };
    private static final ExecutorService IO_EXECUTOR = Executors.newFixedThreadPool(3, THREAD_FACTORY);
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10L))
            .executor(IO_EXECUTOR)
            .build();
    private static final Set<String> SEEN_EVENT_IDS = new HashSet<>();
    private static final Deque<String> SEEN_EVENT_ORDER = new ArrayDeque<>();
    private record Announcement(String player, String username, String message) {}
    private static final Deque<Announcement> PENDING_ADVANCEMENT_MESSAGES = new ArrayDeque<>();
    private static boolean announcementsLoaded;

    private static void loadAnnouncements()
    {
        if (announcementsLoaded) return;
        announcementsLoaded = true;
        try {
            var saved = com.mmm.storage.AtomicJsonStorage.readObjectWithBackup(
                    com.mmm.storage.SharedStoragePaths.root().resolve("chat-advancements.json")).value();
            if (saved == null || !saved.has("messages")) return;
            for (var entry : saved.getAsJsonArray("messages")) {
                if (PENDING_ADVANCEMENT_MESSAGES.size() >= 512) break;
                try {
                    var item = entry.getAsJsonObject();
                    String player = com.mmm.storage.AccountSessionStorage.normalize(item.get("player").getAsString());
                    String message = item.get("message").getAsString();
                    if (!player.isEmpty() && !message.isBlank() && message.length() <= MAX_MESSAGE_LENGTH)
                        PENDING_ADVANCEMENT_MESSAGES.add(new Announcement(player, item.get("username").getAsString(), message));
                } catch (RuntimeException ignored) { }
            }
        } catch (Exception error) { MMM.LOGGER.warn("[MMM] Cannot load pending advancements: {}", error.getMessage()); }
    }

    private static void saveAnnouncements()
    {
        var snapshot = new JsonObject();
        var messages = new com.google.gson.JsonArray();
        for (var entry : PENDING_ADVANCEMENT_MESSAGES) {
            var item = new JsonObject();
            item.addProperty("player", entry.player()); item.addProperty("username", entry.username());
            item.addProperty("message", entry.message()); messages.add(item);
        }
        snapshot.add("messages", messages);
        var path = com.mmm.storage.SharedStoragePaths.root().resolve("chat-advancements.json");
        com.mmm.storage.AsyncPersistence.submit("chat-advancements:" + path, () -> {
            try { com.mmm.storage.AtomicJsonStorage.write(path, snapshot, true); }
            catch (Exception error) { throw new IllegalStateException("Cannot save pending advancements", error); }
        });
    }

    private static volatile InputStream activeStream;
    private static volatile boolean connecting;
    private static volatile boolean connected;
    private static volatile boolean sending;
    private static volatile boolean sendingPresence;
    private static volatile Boolean lastPresenceValue;
    private static volatile long lastPresenceSentAtMs;
    private static volatile long generation;
    private static volatile long nextConnectionAttemptMs;
    private static volatile long lastStreamActivityMs;
    private static volatile java.util.concurrent.CompletableFuture<?> connectingRequest;
    private static int tickCounter;
    private static long nextAdvancementSendMs;

    private PublicChatClient()
    {
    }

    public static void onClientTick(MinecraftClient client)
    {
        if (++tickCounter < 20)
        {
            return;
        }
        tickCounter = 0;

        if (client == null
                || client.player == null
                || WebsiteLinkManager.isCurrentPlayerLinked() == false)
        {
            disconnect();
            ActiveDiggerManager.clear();
            return;
        }
        if (Configs.Generic.SHOW_MMM_CHAT_MESSAGES.getBooleanValue()) sendPendingAdvancement();
        if ((connecting || connected) && streamExpired(System.currentTimeMillis(), lastStreamActivityMs))
        {
            disconnect();
            nextConnectionAttemptMs = System.currentTimeMillis() + RECONNECT_DELAY_MS;
        }
        if (connected)
        {
            sendPresence(client);
            return;
        }
        if (connecting || System.currentTimeMillis() < nextConnectionAttemptMs)
        {
            return;
        }
        connect(client);
    }

    public static boolean sendMessage(String rawMessage)
    {
        if (!Configs.Generic.SHOW_MMM_CHAT_MESSAGES.getBooleanValue()) return false;
        MinecraftClient client = MinecraftClient.getInstance();
        String message = normalizeMessage(rawMessage);
        if (client == null
                || client.player == null
                || WebsiteLinkManager.isCurrentPlayerLinked() == false)
        {
            showLocalError("Website link required.");
            return false;
        }
        String validation = validateDraft(message, sending);
        if (!validation.isEmpty())
        {
            showLocalError(validation);
            return false;
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("minecraftUuid", WebsiteLinkManager.accountUuid(client));
        payload.addProperty("clientId", Configs.cloudClientId);
        payload.addProperty("message", message);
        sending = true;

        try
        {
            HTTP_CLIENT.sendAsync(jsonRequest("/chat", payload), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .whenComplete((response, error) -> {
                        sending = false;
                        if (error != null || response == null)
                        {
                            showLocalError("Could not reach MMM Chat.");
                            return;
                        }
                        if (response.statusCode() >= 400)
                        {
                            showLocalError(responseError(response.body(), response.statusCode()));
                            return;
                        }
                        try
                        {
                            JsonObject body = JsonParser.parseString(response.body()).getAsJsonObject();
                            if (body.has("ok") == false
                                    || body.get("ok").isJsonPrimitive() == false
                                    || body.get("ok").getAsBoolean() == false
                                    || body.has("event") == false
                                    || body.get("event").isJsonObject() == false)
                            {
                                showLocalError("MMM Chat returned an invalid response.");
                                return;
                            }
                            handleChatEvent(body.getAsJsonObject("event"));
                        }
                        catch (Exception exception)
                        {
                            showLocalError("MMM Chat is not available yet.");
                            if (Configs.Generic.WEBSITE_SYNC_DEBUG.getBooleanValue())
                            {
                                MMM.LOGGER.warn("[MMM] Chat endpoint returned an invalid response: {}", exception.getMessage());
                            }
                        }
                    });
        }
        catch (Exception exception)
        {
            sending = false;
            showLocalError("Could not send that message.");
            return false;
        }
        return true;
    }

    static String validateDraft(String message, boolean busy)
    {
        if (message.isBlank()) return "Enter a message.";
        if (message.length() > MAX_MESSAGE_LENGTH) return "MMM messages can contain up to 200 characters.";
        return busy ? "A message is still sending. Your draft has been kept; try again shortly." : "";
    }

    static boolean streamExpired(long now, long lastActivity)
    {
        return lastActivity > 0 && now - lastActivity > 75_000L;
    }

    public static java.util.concurrent.CompletableFuture<Boolean> sendCollectionMessage(String message)
    {
        if (!Configs.Generic.SHOW_MMM_CHAT_MESSAGES.getBooleanValue()) return java.util.concurrent.CompletableFuture.completedFuture(false);
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || !WebsiteLinkManager.isCurrentPlayerLinked() || sending
                || message.isBlank() || message.length() > MAX_MESSAGE_LENGTH)
            return java.util.concurrent.CompletableFuture.completedFuture(false);
        JsonObject payload = new JsonObject();
        payload.addProperty("minecraftUuid", WebsiteLinkManager.accountUuid(client));
        payload.addProperty("clientId", Configs.cloudClientId);
        payload.addProperty("message", message);
        try {
            sending = true;
            return HTTP_CLIENT.sendAsync(jsonRequest("/chat", payload), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .thenApply(response -> {
                        if (response.statusCode() >= 400) return false;
                        JsonObject body = JsonParser.parseString(response.body()).getAsJsonObject();
                        if (!body.has("ok") || !body.get("ok").getAsBoolean() || !body.has("event")) return false;
                        handleChatEvent(body.getAsJsonObject("event"));
                        return true;
                    }).whenComplete((ok, error) -> sending = false);
        } catch (RuntimeException error) {
            sending = false;
            return java.util.concurrent.CompletableFuture.completedFuture(false);
        }
    }

    public static void publishMilestone(int threshold, MiningStats.GoalProgress progress)
    {
        if (!Configs.Generic.SHOW_MMM_CHAT_MESSAGES.getBooleanValue()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null
                || client.player == null
                || progress == null
                || Configs.Generic.SHARE_GOAL_MILESTONES.getBooleanValue() == false
                || WebsiteLinkManager.isCurrentPlayerLinked() == false
                || GoalMilestonePolicy.isMilestoneThreshold(threshold) == false)
        {
            return;
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("roomId", PUBLIC_ROOM_ID);
        payload.addProperty("minecraftUuid", WebsiteLinkManager.accountUuid(client));
        payload.addProperty("clientId", Configs.cloudClientId);
        payload.addProperty("threshold", threshold);
        payload.addProperty("current", Math.max(0L, progress.current()));
        payload.addProperty("target", Math.max(1L, progress.target()));
        int streakDays = com.mmm.storage.MiningCalendarStore.currentMiningStreakDays(System.currentTimeMillis());
        if (streakDays > 0) payload.addProperty("streakDays", streakDays);

        try
        {
            HTTP_CLIENT.sendAsync(jsonRequest("/milestone", payload), HttpResponse.BodyHandlers.discarding())
                    .thenAccept(response -> {
                        if (response.statusCode() >= 400 && Configs.Generic.WEBSITE_SYNC_DEBUG.getBooleanValue())
                        {
                            MMM.LOGGER.warn("[MMM] Milestone publish returned HTTP {}", response.statusCode());
                        }
                    })
                    .exceptionally(error -> {
                        if (Configs.Generic.WEBSITE_SYNC_DEBUG.getBooleanValue())
                        {
                            MMM.LOGGER.warn("[MMM] Milestone publish failed: {}", error.getMessage());
                        }
                        return null;
                    });
        }
        catch (Exception exception)
        {
            if (Configs.Generic.WEBSITE_SYNC_DEBUG.getBooleanValue())
            {
                MMM.LOGGER.warn("[MMM] Could not prepare milestone request: {}", exception.getMessage());
            }
        }
    }

    public static void publishAdvancement(String title, String description)
    {
        if (!Configs.Generic.SHOW_MMM_CHAT_MESSAGES.getBooleanValue()) return;
        String safeTitle = normalizeMessage(title);
        String safeDescription = normalizeMessage(description);
        String message = "earned the MMM advancement [" + safeTitle + "] - " + safeDescription;
        if (safeTitle.isBlank() || message.length() > MAX_MESSAGE_LENGTH)
        {
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null)
        {
            return;
        }
        if (WebsiteLinkManager.isCurrentPlayerLinked())
        {
            synchronized (PENDING_ADVANCEMENT_MESSAGES)
            {
                loadAnnouncements();
                if (PENDING_ADVANCEMENT_MESSAGES.size() < 512)
                {
                    PENDING_ADVANCEMENT_MESSAGES.addLast(new Announcement(com.mmm.storage.AccountSessionStorage.normalize(WebsiteLinkManager.accountUuid(client)),
                            client.player.getName().getString(), message));
                    saveAnnouncements();
                }
            }
            return;
        }
        client.player.sendMessage(Text.literal("[MMM] ").formatted(Formatting.DARK_GRAY)
                .append(Text.literal("Advancement Made! ").styled(style -> style.withColor(MmmUi.accent() & 0x00FFFFFF)))
                .append(Text.literal(safeTitle).formatted(Formatting.WHITE))
                .append(Text.literal(" - " + safeDescription).formatted(Formatting.GRAY)), false);
    }

    private static void sendPendingAdvancement()
    {
        long now = System.currentTimeMillis();
        if (sending || now < nextAdvancementSendMs)
        {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) return;
        Announcement message;
        synchronized (PENDING_ADVANCEMENT_MESSAGES)
        {
            loadAnnouncements();
            message = PENDING_ADVANCEMENT_MESSAGES.stream()
                    .filter(item -> item.player().equals(com.mmm.storage.AccountSessionStorage.normalize(WebsiteLinkManager.accountUuid(client)))).findFirst().orElse(null);
        }
        if (message != null)
        {
            nextAdvancementSendMs = now + 2_500L;
            sendCollectionMessage(message.message()).whenComplete((accepted, error) -> client.execute(() -> {
                synchronized (PENDING_ADVANCEMENT_MESSAGES) {
                    if (Boolean.TRUE.equals(accepted) && PENDING_ADVANCEMENT_MESSAGES.remove(message)) saveAnnouncements();
                }
                if (!Boolean.TRUE.equals(accepted)) nextAdvancementSendMs = System.currentTimeMillis() + 30_000L;
            }));
        }
    }

    public static synchronized void disconnect()
    {
        if (connecting == false && connected == false && activeStream == null)
        {
            return;
        }
        generation += 1L;
        var request = connectingRequest;
        connectingRequest = null;
        if (request != null) request.cancel(true);
        connecting = false;
        connected = false;
        InputStream stream = activeStream;
        activeStream = null;
        if (stream != null)
        {
            try
            {
                stream.close();
            }
            catch (Exception ignored)
            {
            }
        }
    }

    private static synchronized void connect(MinecraftClient client)
    {
        disconnect();
        if (client.player == null)
        {
            return;
        }

        connecting = true;
        lastStreamActivityMs = System.currentTimeMillis();
        long connectionGeneration = generation;
        String endpoint = BASE_ENDPOINT + "/events?room=" + encode(PUBLIC_ROOM_ID)
                + "&minecraftUuid=" + encode(WebsiteLinkManager.accountUuid(client))
                + "&clientId=" + encode(Configs.cloudClientId);
        try
        {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(15))
                    .header("Accept", "text/event-stream")
                    .header("Cache-Control", "no-cache")
                    .header("x-mmm-client-sync-token", Configs.websiteSyncToken)
                    .GET()
                    .build();
            var future = HTTP_CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
            connectingRequest = future;
            future.whenComplete((response, error) -> handleConnectionResponse(connectionGeneration, response, error));
        }
        catch (Exception exception)
        {
            connectionEnded(connectionGeneration, AUTH_RETRY_DELAY_MS);
        }
    }

    private static void handleConnectionResponse(long connectionGeneration, HttpResponse<InputStream> response, Throwable error)
    {
        if (error != null || response == null)
        {
            connectionEnded(connectionGeneration, RECONNECT_DELAY_MS);
            return;
        }
        if (response.statusCode() != 200)
        {
            try
            {
                response.body().close();
            }
            catch (Exception ignored)
            {
            }
            connectionEnded(connectionGeneration, response.statusCode() == 401 ? AUTH_RETRY_DELAY_MS : RECONNECT_DELAY_MS);
            return;
        }

        synchronized (PublicChatClient.class)
        {
            if (connectionGeneration != generation)
            {
                try
                {
                    response.body().close();
                }
                catch (Exception ignored)
                {
                }
                return;
            }
            connecting = false;
            connected = true;
            connectingRequest = null;
            lastStreamActivityMs = System.currentTimeMillis();
            activeStream = response.body();
            lastPresenceValue = null;
            lastPresenceSentAtMs = 0L;
        }
        IO_EXECUTOR.execute(() -> consumeEventStream(connectionGeneration, response.body()));
    }

    private static void consumeEventStream(long connectionGeneration, InputStream stream)
    {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)))
        {
            String eventName = "";
            StringBuilder data = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null && connectionGeneration == generation)
            {
                lastStreamActivityMs = System.currentTimeMillis();
                if (line.isEmpty())
                {
                    if (data.isEmpty() == false)
                    {
                        JsonObject event = JsonParser.parseString(data.toString()).getAsJsonObject();
                        if ("chat".equals(eventName))
                        {
                            handleChatEvent(event);
                        }
                        else if ("milestone".equals(eventName))
                        {
                            handleMilestoneEvent(event);
                        }
                        else if ("social-state".equals(eventName))
                        {
                            ActiveDiggerManager.applySocialState(event);
                        }
                        else if ("presence".equals(eventName))
                        {
                            ActiveDiggerManager.applyPresence(event);
                        }
                    }
                    eventName = "";
                    data.setLength(0);
                }
                else if (line.startsWith("event:"))
                {
                    eventName = line.substring("event:".length()).trim();
                }
                else if (line.startsWith("data:"))
                {
                    if (data.isEmpty() == false)
                    {
                        data.append('\n');
                    }
                    data.append(line.substring("data:".length()).trim());
                }
            }
        }
        catch (Exception ignored)
        {
        }
        finally
        {
            connectionEnded(connectionGeneration, RECONNECT_DELAY_MS);
        }
    }

    private static void handleChatEvent(JsonObject event)
    {
        String eventId = stringValue(event, "eventId");
        String username = stringValue(event, "username");
        String message = normalizeMessage(stringValue(event, "message"));
        String rawMessage = normalizeMessage(stringValue(event, "rawMessage"));
        if (eventId.isBlank()
                || username.matches("[A-Za-z0-9_]{1,16}") == false
                || message.isBlank()
                || message.length() > MAX_MESSAGE_LENGTH
                || rawMessage.length() > MAX_MESSAGE_LENGTH
                || markSeen(eventId) == false)
        {
            return;
        }
        if (MmmChatIgnoreList.isIgnored(username))
        {
            return;
        }
        synchronized (PENDING_ADVANCEMENT_MESSAGES) {
            if (PENDING_ADVANCEMENT_MESSAGES.removeIf(item -> item.username().equalsIgnoreCase(username)
                    && (item.message().equals(message) || item.message().equals(rawMessage)))) saveAnnouncements();
        }
        showChatMessage(username, message, rawMessage);
    }

    private static void handleMilestoneEvent(JsonObject event)
    {
        try
        {
            String eventId = stringValue(event, "eventId");
            String username = stringValue(event, "username");
            int threshold = event.get("threshold").getAsInt();
            long current = event.get("current").getAsLong();
            long target = event.get("target").getAsLong();
            if (eventId.isBlank()
                    || username.matches("[A-Za-z0-9_]{1,16}") == false
                    || GoalMilestonePolicy.isMilestoneThreshold(threshold) == false
                    || current < 0L
                    || target <= 0L
                    || markSeen(eventId) == false)
            {
                return;
            }
            if (MmmChatIgnoreList.isIgnored(username))
            {
                return;
            }
            showMilestone(username, threshold, current, target, MilestoneChatText.eventStreakDays(event));
        }
        catch (Exception ignored)
        {
        }
    }

    private static void showChatMessage(String username, String messageText, String rawMessageText)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        client.execute(() -> {
            if (client.player == null || Configs.Generic.SHOW_MMM_CHAT_MESSAGES.getBooleanValue() == false)
            {
                return;
            }
            String visibleMessage = Configs.Generic.CENSOR_MMM_CHAT.getBooleanValue()
                    ? MmmChatCensor.censor(messageText)
                    : rawMessageText.isBlank() ? messageText : rawMessageText;
            MutableText message = Text.literal("[MMM] ").formatted(Formatting.DARK_GRAY)
                    .append(Text.literal(username).styled(style -> style.withColor(MmmUi.accent() & 0x00FFFFFF)))
                    .append(Text.literal(": " + visibleMessage).formatted(Formatting.WHITE));
            client.player.sendMessage(message, false);
        });
    }

    private static void showMilestone(String username, int threshold, long current, long target, int streakDays)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        client.execute(() -> {
            if (!Configs.Generic.SHOW_MMM_CHAT_MESSAGES.getBooleanValue()) return;
            if (client.player == null
                    || Configs.Generic.RECEIVE_GOAL_MILESTONES.getBooleanValue() == false
                    || username.equalsIgnoreCase(client.player.getName().getString()))
            {
                return;
            }

            MiningStats.GoalProgress progress = new MiningStats.GoalProgress("Daily Goal", true, current, target);
            int color = UiFormat.getGoalProgressColor(progress) & 0x00FFFFFF;
            String milestoneMessage = switch (threshold)
            {
                case 25 -> " reached the first daily milestone";
                case 50 -> " is halfway through today's goal";
                case 75 -> " reached the final stretch";
                case 100 -> " completed today's goal";
                default -> " pushed today's goal further";
            };
            MutableText message = Text.literal("[MMM] ").formatted(Formatting.DARK_GRAY)
                    .append(Text.literal(username).formatted(Formatting.WHITE))
                    .append(Text.literal(milestoneMessage + " (").formatted(Formatting.GRAY))
                    .append(Text.literal(threshold + "% - ").styled(style -> style.withColor(color)))
                    .append(Text.literal(String.format(Locale.US, "%,d / %,d", current, target))
                            .styled(style -> style.withColor(color)))
                    .append(Text.literal(" blocks)." + MilestoneChatText.streakSuffix(streakDays)).formatted(Formatting.GRAY));
            client.player.sendMessage(message, false);
        });
    }

    private static void showLocalError(String detail)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null)
        {
            return;
        }
        client.execute(() -> {
            if (!Configs.Generic.SHOW_MMM_CHAT_MESSAGES.getBooleanValue()) return;
            if (client.player != null)
            {
                client.player.sendMessage(Text.literal("[MMM] ").formatted(Formatting.DARK_GRAY)
                        .append(Text.literal(detail).formatted(Formatting.RED)), false);
            }
        });
    }

    private static synchronized boolean markSeen(String eventId)
    {
        if (SEEN_EVENT_IDS.add(eventId) == false)
        {
            return false;
        }
        SEEN_EVENT_ORDER.addLast(eventId);
        while (SEEN_EVENT_ORDER.size() > MAX_SEEN_EVENTS)
        {
            SEEN_EVENT_IDS.remove(SEEN_EVENT_ORDER.removeFirst());
        }
        return true;
    }

    private static synchronized void connectionEnded(long connectionGeneration, long retryDelayMs)
    {
        if (connectionGeneration != generation)
        {
            return;
        }
        connecting = false;
        connected = false;
        activeStream = null;
        nextConnectionAttemptMs = System.currentTimeMillis() + retryDelayMs;
    }

    private static void sendPresence(MinecraftClient client)
    {
        if (client.player == null || sendingPresence)
        {
            return;
        }
        boolean active = MiningStats.isActivelyMining();
        long now = System.currentTimeMillis();
        if (Boolean.valueOf(active).equals(lastPresenceValue)
                && now - lastPresenceSentAtMs < PRESENCE_HEARTBEAT_MS)
        {
            return;
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("minecraftUuid", WebsiteLinkManager.accountUuid(client));
        payload.addProperty("clientId", Configs.cloudClientId);
        payload.addProperty("active", active);
        sendingPresence = true;
        try
        {
            HTTP_CLIENT.sendAsync(jsonRequest("/presence", payload), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .whenComplete((response, error) -> {
                        sendingPresence = false;
                        if (error == null && response != null && response.statusCode() < 400)
                        {
                            lastPresenceValue = active;
                            lastPresenceSentAtMs = System.currentTimeMillis();
                            try
                            {
                                ActiveDiggerManager.applyFriends(JsonParser.parseString(response.body()).getAsJsonObject());
                            }
                            catch (Exception ignored)
                            {
                            }
                        }
                    });
        }
        catch (Exception exception)
        {
            sendingPresence = false;
        }
    }

    private static HttpRequest jsonRequest(String path, JsonObject payload)
    {
        return HttpRequest.newBuilder()
                .uri(URI.create(BASE_ENDPOINT + path))
                .timeout(Duration.ofSeconds(15L))
                .header("Content-Type", "application/json")
                .header("x-mmm-client-sync-token", Configs.websiteSyncToken)
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString()))
                .build();
    }

    private static String normalizeMessage(String value)
    {
        return value == null ? "" : value.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", "").replaceAll("\\s+", " ").trim();
    }

    private static String responseError(String rawBody, int statusCode)
    {
        try
        {
            JsonObject body = JsonParser.parseString(rawBody).getAsJsonObject();
            String error = stringValue(body, "error");
            if (error.isBlank() == false)
            {
                return error;
            }
        }
        catch (Exception ignored)
        {
        }
        return statusCode == 429 ? "You are sending messages too quickly." : "Could not send that message.";
    }

    private static String stringValue(JsonObject object, String key)
    {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString().trim() : "";
    }

    private static String encode(String value)
    {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
