package top.skyeyefast.mchjong.stats;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.replay.ReplayStore;

/** Accessed serially on the archive worker. Reuse main's per-player records and aggregation. */
public final class PlayerProfiles {
    private final Path root;
    private final StatisticsStore store;
    private final StatisticsIndex index;

    public PlayerProfiles(Path root) {
        this.root = root;
        store = new StatisticsStore(root, new Gson());
        index = new StatisticsIndex(store);
    }

    private void ensureIndex() throws IOException {
        if (index.ready()) return;
        var entries = new HashMap<UUID, StatisticsIndex.PlayerEntry>();
        if (Files.isDirectory(root)) try (var files = Files.list(root)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".json")) continue;
                UUID id;
                try { id = UUID.fromString(name.substring(0, name.length() - 5)); }
                catch (IllegalArgumentException invalid) { continue; }
                try {
                    var archive = store.load(id);
                    if (archive != null) entries.put(id, StatisticsIndex.PlayerEntry.of(archive));
                } catch (IOException | RuntimeException invalid) {
                    org.apache.logging.log4j.LogManager.getLogger("mchjong")
                        .warn("Cannot index statistics for {}", id, invalid);
                }
            }
        }
        index.publish(entries);
    }

    public UUID find(String name) throws IOException {
        ensureIndex();
        return index.find(name);
    }

    public LeaderboardView leaderboard(MahjongVariant variant, int players, UUID viewer) throws IOException {
        ensureIndex();
        return index.leaderboard(variant, players, viewer);
    }

    public void record(ReplayMatch match) throws IOException {
        for (var player : match.participants()) {
            if (player.bot()) continue;
            var summary = MatchSummary.of(match, player.id());
            if (summary == null) continue;
            var archive = store.upsert(player.id(), player.name(), summary);
            if (index.ready() && archive != null) index.upsert(player.id(), archive, List.of(summary));
        }
    }

    public ProfileView load(UUID id, String name, ReplayStore replays) throws IOException {
        var archive = store.load(id);
        var recorded = new HashMap<UUID, MatchSummary>();
        if (archive != null) for (var summary : archive.matches()) recorded.put(summary.matchId(), summary);
        // Include earlier games and recover any write interrupted after the replay was saved.
        var updates = new ArrayList<StatisticsStore.Update>();
        for (int page = 0; ; page++) {
            var index = replays.list(id, page, "", false);
            for (var header : index.matches()) {
                var prior = recorded.get(header.id());
                if (prior != null && prior.updatedAt() == header.updatedAt() && prior.complete() == header.complete()
                        && prior.hands() == header.hands()) continue;
                var summary = MatchSummary.of(replays.load(id, header.id()), id);
                if (summary != null) updates.add(new StatisticsStore.Update(name, summary));
            }
            if (!index.more()) break;
        }
        if (!updates.isEmpty()) {
            archive = store.upsert(id, updates).archive();
            if (index.ready() && archive != null) index.upsert(id, archive, updates.stream().map(StatisticsStore.Update::summary).toList());
        }
        return archive == null ? new ProfileView(id, name, 0, 0, 0, List.of()) : StatisticsIndex.buildProfile(id, archive);
    }
}
