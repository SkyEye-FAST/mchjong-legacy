package top.skyeyefast.mchjong.stats;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.replay.ReplayStore;

/** Durable per-world statistics persistence bridging table saves, replay archives, and the server index. */
public final class LegacyStatistics {
    private static final Logger LOG = LogManager.getLogger("mchjong");
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
    private final Path data;
    private final StatisticsStore store;
    private final StatisticsIndex index;
    private final StatisticsPersistence persistence;
    private final ReplayStore replayStore;
    private final ScheduledExecutorService worker;

    public LegacyStatistics(Path data, Executor serverExecutor, ReplayStore replayStore) {
        this.data = data;
        this.replayStore = replayStore;
        store = new StatisticsStore(data.resolve("statistics"), JSON);
        index = new StatisticsIndex(store);
        worker = Executors.newSingleThreadScheduledExecutor(task -> new Thread(task, "mchjong-statistics"));
        persistence = new StatisticsPersistence(data, JSON, store, index, serverExecutor, worker, replayStore);
        persistence.cleanTemporaries(data);
    }

    LegacyStatistics(Path data, Executor serverExecutor, Executor worker, ReplayStore replayStore) {
        this.data = data;
        this.replayStore = replayStore;
        store = new StatisticsStore(data.resolve("statistics"), JSON);
        index = new StatisticsIndex(store);
        this.worker = null;
        persistence = new StatisticsPersistence(data, JSON, store, index, serverExecutor, worker, replayStore);
        persistence.cleanTemporaries(data);
    }

    public void start(boolean saveReplays) {
        worker.execute(() -> {
            migrateLegacyReplayJournal(data.resolve("replays-pending"), saveReplays);
            if (replayStore != null) replayStore.pruneOrphanedDeleted();
        });
        worker.scheduleWithFixedDelay(persistence::tick, 0, 1, TimeUnit.SECONDS);
    }

    public void stop() {
        persistence.stop();
        if (worker != null) {
            worker.shutdownNow();
            worker.close();
        }
    }

    public boolean execute(Runnable task) {
        if (worker == null || worker.isShutdown()) return false;
        try {
            worker.execute(task);
            return true;
        } catch (RejectedExecutionException rejected) {
            return false;
        }
    }

    public boolean flush(TableSession game, boolean saveReplays) throws IOException {
        if (!VariantDefinitions.keepsRecords(game.variant())) return false;
        return persistence.flush(game, saveReplays ? replayStore : null);
    }

    public void retainOnRemoval(TableSession game, boolean saveReplays) {
        if (!VariantDefinitions.keepsRecords(game.variant())) return;
        persistence.retainOnRemoval(game, saveReplays ? replayStore : null);
    }

    void tick() { persistence.tick(); }

    void drain() { persistence.drain(); }

    void migrateLegacyReplayJournal(boolean saveReplays) {
        migrateLegacyReplayJournal(data.resolve("replays-pending"), saveReplays);
    }

    private void migrateLegacyReplayJournal(Path recovery, boolean saveReplays) {
        if (!Files.isDirectory(recovery)) return;
        try (var files = Files.list(recovery)) {
            for (Path file : files.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList()) {
                String name = file.getFileName().toString();
                String stem = name.substring(0, name.length() - ".json".length());
                // Current pending replays are named "<uuid>.json"; only migrate older "<uuid>-*.json" entries.
                if (stem.length() <= 36) continue;
                try {
                    ReplayMatch match;
                    try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                        byte[] bytes = input.readNBytes(ReplayStore.MAX_BYTES + 1);
                        if (bytes.length > ReplayStore.MAX_BYTES)
                            throw new IOException("Replay journal entry exceeds limit");
                        match = ReplayCodec.decode(new String(bytes, StandardCharsets.UTF_8), ReplayMatch.class);
                        if (match == null || !name.startsWith(match.id().toString() + "-"))
                            throw new IOException("Replay journal identity mismatch");
                        ReplayCodec.validate(match);
                    }
                    for (var participant : match.participants()) {
                        if (participant.bot()) continue;
                        var summary = MatchSummary.of(match, participant.id());
                        if (summary != null) store.upsert(participant.id(), participant.name(), summary);
                    }
                    if (saveReplays && replayStore != null) {
                        try {
                            replayStore.save(match);
                        } catch (ReplayStore.Oversized oversized) {
                            LOG.warn("Skipping oversized legacy replay journal entry {}", name);
                        }
                    }
                    Files.deleteIfExists(file);
                } catch (IOException | RuntimeException failure) {
                    LOG.warn("Cannot migrate legacy replay journal entry {}", name, failure);
                }
            }
        } catch (IOException | RuntimeException failure) {
            LOG.warn("Cannot scan legacy replay recovery queue", failure);
        }
    }

    public boolean ready() { return index.ready(); }
    public UUID find(String name) { return index.find(name); }
    public Stream<String> names() { return index.names(); }
    public ProfileView cachedProfile(UUID id) { return index.cachedProfile(id); }
    public void cacheProfile(UUID id, ProfileView view) { index.cacheProfile(id, view); }

    public LeaderboardView leaderboard(MahjongVariant variant, int players, UUID viewer) {
        return index.leaderboard(variant, players, viewer);
    }

    public ProfileView loadProfile(UUID id) throws IOException {
        var archive = store.load(id);
        return archive == null ? null : StatisticsIndex.buildProfile(id, archive);
    }
}
