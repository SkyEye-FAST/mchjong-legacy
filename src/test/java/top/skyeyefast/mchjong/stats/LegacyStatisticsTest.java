package top.skyeyefast.mchjong.stats;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.WorldPolicy;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView.Category;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.replay.ReplayStore;

class LegacyStatisticsTest {
    @Test void ranksPersistedPlayersWithoutReadingPrivateReplays(@TempDir Path root) throws Exception {
        UUID older = new UUID(1, 1), newer = new UUID(1, 2);
        var host = new StatisticsStore(root.resolve("statistics"), new Gson());
        host.upsert(older, "Player", summary(10));
        for (int i = 0; i < 10; i++) host.upsert(newer, "player", summary(20 + i));

        var profiles = new LegacyStatistics(root, Runnable::run, Runnable::run, new ReplayStore(root.resolve("replays")));
        assertFalse(profiles.ready());
        profiles.tick();
        assertEquals(newer, profiles.find("PLAYER"));
        var board = profiles.leaderboard(MahjongVariant.RIICHI, 4, older);
        var matches = board.boards().stream().filter(b -> b.category() == Category.MATCHES).findFirst().orElseThrow();
        assertEquals(newer, matches.entries().getFirst().uuid());
        assertEquals(10, matches.entries().getFirst().matches());
        assertEquals(2, matches.own().position());

        var placements = board.boards().stream().filter(b -> b.category() == Category.AVERAGE_PLACEMENT)
            .findFirst().orElseThrow();
        assertNull(placements.own());
        assertEquals(List.of(newer), placements.entries().stream().map(row -> row.uuid()).toList());
        assertEquals(1, profiles.loadProfile(older).totalMatches());
    }

    @Test void legacyStatisticsJournalsWithoutReplaysAndAcknowledgesAfterPersist(@TempDir Path data) throws Exception {
        var host = UUID.randomUUID();
        var session = playOneHand(host, MahjongVariant.MCR);
        assertFalse(session.pendingReplays().isEmpty());
        var replays = new ReplayStore(data.resolve("replays"));
        var stats = new LegacyStatistics(data, Runnable::run, Runnable::run, replays);

        // First flush journals to statistics-pending without acknowledging before the worker applies it.
        assertFalse(stats.flush(session, false));
        assertFalse(session.pendingReplays().isEmpty());
        assertTrue(Files.isDirectory(data.resolve("statistics-pending")));
        assertFalse(Files.exists(data.resolve("replays")));

        // After the worker drains, the archive exists and the second flush acknowledges the hand.
        stats.tick();
        assertTrue(stats.ready());
        assertNotNull(stats.loadProfile(host));
        assertEquals(1, stats.loadProfile(host).totalMatches());
        assertTrue(stats.flush(session, false));
        assertTrue(session.pendingReplays().isEmpty());
        assertFalse(Files.exists(data.resolve("replays")));
    }

    @Test void legacyStatisticsRetainsOnRemovalWithReplaysDisabled(@TempDir Path data) throws Exception {
        var host = UUID.randomUUID();
        var session = playOneHand(host, MahjongVariant.MCR);
        var replays = new ReplayStore(data.resolve("replays"));
        var first = new LegacyStatistics(data, Runnable::run, Runnable::run, replays);
        first.retainOnRemoval(session, false);
        assertFalse(Files.exists(data.resolve("replays")));

        var restarted = new LegacyStatistics(data, Runnable::run, Runnable::run, replays);
        restarted.tick();
        assertEquals(1, restarted.loadProfile(host).totalMatches());
    }

    @Test void legacyStatisticsBackfillsReplaysAndMigratesLegacyPendingJournal(@TempDir Path data) throws Exception {
        var hostA = UUID.randomUUID();
        var matchA = playOneHand(hostA, MahjongVariant.MCR).pendingReplays().getFirst();
        var replays = new ReplayStore(data.resolve("replays"));
        replays.save(matchA);

        var hostB = UUID.randomUUID();
        var matchB = playOneHand(hostB, MahjongVariant.MCR).pendingReplays().getFirst();
        Path legacyQueue = data.resolve("replays-pending");
        Files.createDirectories(legacyQueue);
        Path legacyFile = legacyQueue.resolve(matchB.id() + "-" + matchB.handCount() + "-" + matchB.updatedAt() + "-ongoing.json");
        Files.writeString(legacyFile, ReplayCodec.encode(matchB), StandardCharsets.UTF_8);

        var stats = new LegacyStatistics(data, Runnable::run, Runnable::run, replays);
        stats.migrateReplayJournal();
        assertFalse(Files.exists(legacyFile));
        assertFalse(Files.exists(data.resolve("replays-migrating")));
        stats.tick();

        assertEquals(1, stats.loadProfile(hostA).totalMatches());
        assertEquals(1, stats.loadProfile(hostB).totalMatches());
        assertNotNull(replays.load(hostB, matchB.id()));
    }

    @Test void aFailedMigrationIsRepeatedAtTheNextStart(@TempDir Path data) throws Exception {
        var host = UUID.randomUUID();
        var match = playOneHand(host, MahjongVariant.MCR).pendingReplays().getFirst();
        Path queue = Files.createDirectories(data.resolve("replays-pending"));
        String name = match.id() + "-1-" + match.updatedAt() + "-ongoing.json";
        Files.writeString(queue.resolve(name), ReplayCodec.encode(match), StandardCharsets.UTF_8);
        Files.writeString(queue.resolve(UUID.randomUUID() + "-1-1-ongoing.json"), "{", StandardCharsets.UTF_8);
        // A file where the statistics folder belongs makes every write fail.
        Path blocked = Files.writeString(data.resolve("statistics"), "");
        var replays = new ReplayStore(data.resolve("replays"));
        var first = new LegacyStatistics(data, Runnable::run, Runnable::run, replays);
        first.migrateReplayJournal();
        first.tick();
        assertTrue(Files.exists(data.resolve("replays-migrating").resolve(name)));
        try (var files = Files.list(queue)) { assertEquals(0, files.count()); }

        Files.delete(blocked);
        var second = new LegacyStatistics(data, Runnable::run, Runnable::run, replays);
        second.migrateReplayJournal();
        second.tick();
        assertEquals(1, second.loadProfile(host).totalMatches());
        assertNotNull(replays.load(host, match.id()));
        try (var files = Files.list(data.resolve("replays-migrating"))) {
            assertEquals(1, files.filter(file -> file.toString().endsWith(".invalid")).count());
        }
    }

    private static top.skyeyefast.mchjong.engine.TableSession playOneHand(UUID host, MahjongVariant variant) {
        var session = VariantDefinitions.createDefaultSession(UUID.randomUUID(), 42);
        session.configureWorld(WorldPolicy.DEFAULT);
        assertTrue(session.join(host, "Host", 0));
        if (session.variant() != variant) {
            session = session.selectVariant(host, session.incarnation(), session.decision(), variant);
        }
        session.synchronizeSeats(Map.of(host, 0));
        assertTrue(session.configureEquipment(false, session.requiredTiles()));
        for (String action : new String[] {"fill_bots", "begin_seating", "ready"}) {
            if (action.equals("ready")) session.synchronizeSeats(Map.of(host, session.seatOf(host)));
            var actions = session.roomActions(host);
            int idx = -1;
            for (int i = 0; i < actions.size(); i++) {
                if (actions.get(i).type().name().equalsIgnoreCase(action)) idx = i;
            }
            assertTrue(idx >= 0, action);
            assertTrue(session.actRoom(host, session.tableId(), session.incarnation(), session.decision(), idx));
        }
        for (int i = 0; i < 24_000 && session.pendingReplays().isEmpty(); i++) session.tick();
        return session;
    }

    private static MatchSummary summary(long time) {
        return new MatchSummary(new UUID(5, time), MahjongVariant.RIICHI, 4, time, time + 1,
            true, 0, 1, 25_000, 25_000,
            1, 1, 0, 0, 0, 0, 1, 0, 0, 0,
            0, 0, 0, 0, 0, null, Map.of(), Map.of());
    }
}
