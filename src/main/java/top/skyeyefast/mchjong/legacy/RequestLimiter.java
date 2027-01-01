package top.skyeyefast.mchjong.legacy;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Lets each player ask the server thread for one profile or leaderboard every 500 ms. */
final class RequestLimiter {
    private static final long INTERVAL_NANOS = 500_000_000L;
    private final Map<UUID, Long> requests = new HashMap<>();

    boolean allow(UUID player) {
        long now = System.nanoTime();
        requests.values().removeIf(time -> now - time >= INTERVAL_NANOS);
        return requests.putIfAbsent(player, now) == null;
    }
}
