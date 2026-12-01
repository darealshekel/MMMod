package com.mmm.sync;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Public website display roles, not a source of authorization. Render accessors never start I/O. */
public final class SupporterRoles
{
    private static final long REFRESH_NS = TimeUnit.MINUTES.toNanos(1);
    private static final long MAX_STALE_NS = TimeUnit.MINUTES.toNanos(6);
    // SupporterBadge.tsx: these players retain their role/badge but opt out of role name colors.
    private static final Set<String> PLAIN_NAMES = Set.of("ant_ig", "iktsoi", "sheronman", "5hekel", "omaoma03");
    private static volatile Snapshot snapshot = new Snapshot(Map.of(), 0);
    private static CompletableFuture<Void> pending;
    private static long lastAttempt;

    private SupporterRoles() {}

    public enum Role { NONE, SUPPORTER, SUPPORTER_PLUS, OWNER, ADMIN }

    // Website index.css: .text-supporter-cyan and .text-gold-shimmer.
    public enum Style
    {
        NONE(new int[]{0}, new int[]{0xffffff}),
        CYAN(new int[]{0, 25, 50, 75, 100},
                new int[]{0x22d3ee, 0xa5f3fc, 0x38bdf8, 0x22d3ee, 0xa5f3fc}),
        GOLD(new int[]{0, 16, 30, 46, 54, 68, 84, 100},
                new int[]{0x6f4300, 0xb97908, 0xe4a92b, 0xfff1a8, 0xf5c857, 0xc68412, 0x8b5700, 0x6f4300});

        private final int[] stops, colors;
        Style(int[] stops, int[] colors) { this.stops = stops; this.colors = colors; }

        /** Sample a clamped position in [0,1], returning packed RGB without alpha. */
        public int rgbAt(double position)
        {
            if (!(position > 0)) return colors[0];
            double percent = position * 100;
            for (int i = 1; i < stops.length; i++)
            {
                if (percent <= stops[i])
                {
                    double t = (percent - stops[i - 1]) / (stops[i] - stops[i - 1]);
                    int a = colors[i - 1], b = colors[i];
                    return channel(a >> 16, b >> 16, t) << 16
                            | channel(a >> 8, b >> 8, t) << 8 | channel(a, b, t);
                }
            }
            return colors[colors.length - 1];
        }

        private static int channel(int a, int b, double t)
        {
            return (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        }
    }

    private record Snapshot(Map<String, Role> roles, long loadedAt) {}

    public static Role roleFor(String username)
    {
        return lookup(normalize(username));
    }

    public static Style styleFor(String username)
    {
        String key = normalize(username);
        if (PLAIN_NAMES.contains(key)) return Style.NONE;
        return switch (lookup(key))
        {
            case SUPPORTER -> Style.CYAN;
            case SUPPORTER_PLUS, OWNER -> Style.GOLD;
            default -> Style.NONE;
        };
    }

    private static Role lookup(String key)
    {
        Snapshot current = snapshot;
        return current.roles.isEmpty() || System.nanoTime() - current.loadedAt >= MAX_STALE_NS
                ? Role.NONE : current.roles.getOrDefault(key, Role.NONE);
    }

    private static String normalize(String name)
    {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }

    /** Called by the connected client tick, not by name decoration. One bulk GET per minute at most. */
    public static synchronized void refreshIfDue()
    {
        long now = System.nanoTime();
        if (pending != null && (!pending.isDone() || now - lastAttempt < REFRESH_NS)) return;
        lastAttempt = now;
        // Constructing the HTTP client, fetching and parsing all happen away from the client thread.
        pending = CompletableFuture.runAsync(() -> {
            try
            {
                HttpResponse<String> response = Website.HTTP.send(Website.REQUEST, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200)
                {
                    Map<String, Role> loaded = parseRoles(response.body());
                    snapshot = new Snapshot(loaded, System.nanoTime());
                }
            }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            catch (java.io.IOException | RuntimeException unavailable)
            {
                // Retain the last complete snapshot on transport/protocol failure, up to MAX_STALE_NS.
            }
        });
    }

    static Map<String, Role> parseRoles(String body)
    {
        JsonObject root = JsonParser.parseString(body).getAsJsonObject();
        JsonElement roles = root.get("roles");
        if (roles == null || !roles.isJsonObject()) throw new IllegalArgumentException("Expected a roles object");
        Map<String, Role> result = new HashMap<>();
        roles.getAsJsonObject().entrySet().forEach(entry -> {
            JsonElement value = entry.getValue();
            String key = normalize(entry.getKey());
            if (key.isEmpty() || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return;
            Role role = switch (value.getAsString())
            {
                case "supporter" -> Role.SUPPORTER;
                case "supporter_plus" -> Role.SUPPORTER_PLUS;
                case "owner" -> Role.OWNER;
                case "admin" -> Role.ADMIN;
                default -> Role.NONE;
            };
            if (role != Role.NONE) result.put(key, role);
        });
        return Map.copyOf(result);
    }

    private static final class Website
    {
        static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
        static final HttpRequest REQUEST = HttpRequest.newBuilder(URI.create("https://www.mmmaniacs.com/api/subscriber-roles"))
                .timeout(Duration.ofSeconds(12)).header("Accept", "application/json").GET().build();
    }
}
