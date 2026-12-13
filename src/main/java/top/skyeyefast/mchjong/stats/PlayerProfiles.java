package top.skyeyefast.mchjong.stats;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.replay.ReplayStore;

/** Accessed serially on the archive worker. Reuse main's per-player records and aggregation. */
public final class PlayerProfiles {
    private final StatisticsStore store;

    public PlayerProfiles(Path root) { store = new StatisticsStore(root, new Gson()); }

    public void record(ReplayMatch match) throws IOException {
        for (var player : match.participants()) {
            if (player.bot()) continue;
            var summary = MatchSummary.of(match, player.id());
            if (summary != null) store.upsert(player.id(), player.name(), summary);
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
        if (!updates.isEmpty()) archive = store.upsert(id, updates).archive();
        return archive == null ? new ProfileView(id, name, 0, 0, 0, List.of()) : StatisticsIndex.buildProfile(id, archive);
    }
}
