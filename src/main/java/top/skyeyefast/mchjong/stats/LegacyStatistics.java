package top.skyeyefast.mchjong.stats;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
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

    public void start() {
        worker.execute(() -> {
            migrateReplayJournal();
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

    /**
     * Imports the "&lt;uuid&gt;-*.json" files that older versions queued for the replay archive. They leave the queue first:
     * it only knows "&lt;uuid&gt;.json" and would quarantine them. What cannot be written now stays for the next start.
     */
    void migrateReplayJournal() {
        Path queue = data.resolve("replays-pending"), old = data.resolve("replays-migrating");
        try {
            for (Path file : entries(queue)) {
                // A name without a suffix after the 36 characters of the ID belongs to the current queue.
                if (file.getFileName().toString().length() <= 36 + ".json".length()) continue;
                Files.createDirectories(old);
                Files.move(file, old.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
            for (Path file : entries(old)) {
                try { migrate(file); }
                catch (IOException | RuntimeException failure) {
                    LOG.warn("Cannot migrate legacy replay journal entry {}; it is kept for the next start", file, failure);
                }
            }
            if (!Files.isDirectory(old)) return;
            boolean empty;
            try (var rest = Files.list(old)) { empty = rest.findAny().isEmpty(); }
            if (empty) Files.delete(old);
        } catch (IOException | RuntimeException failure) {
            LOG.warn("Cannot scan legacy replay recovery queue", failure);
        }
    }

    private static List<Path> entries(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) return List.of();
        try (var files = Files.list(directory)) {
            return files.filter(p -> p.getFileName().toString().endsWith(".json"))
                .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        }
    }

    private void migrate(Path file) throws IOException {
        byte[] bytes;
        try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            bytes = input.readNBytes(ReplayStore.MAX_BYTES + 1);
        }
        ReplayMatch match;
        try {
            if (bytes.length > ReplayStore.MAX_BYTES) throw new IllegalArgumentException("Replay journal entry exceeds limit");
            match = ReplayCodec.decode(new String(bytes, StandardCharsets.UTF_8), ReplayMatch.class);
            if (match == null || !file.getFileName().toString().startsWith(match.id() + "-"))
                throw new IllegalArgumentException("Replay journal identity mismatch");
            ReplayCodec.validate(match);
        } catch (RuntimeException malformed) {
            var invalid = file.resolveSibling(file.getFileName() + ".invalid");
            Files.move(file, invalid, StandardCopyOption.REPLACE_EXISTING);
            LOG.warn("Quarantined malformed legacy replay journal {}", invalid, malformed);
            return;
        }
        for (var participant : match.participants()) {
            if (participant.bot()) continue;
            var summary = MatchSummary.of(match, participant.id());
            if (summary != null) store.upsert(participant.id(), participant.name(), summary);
        }
        // Queued replays are archived whatever the world policy says now, as the current queue does.
        try { replayStore.save(match); }
        catch (ReplayStore.Oversized oversized) { LOG.warn("Cannot archive oversized legacy replay {}", match.id(), oversized); }
        Files.deleteIfExists(file);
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
