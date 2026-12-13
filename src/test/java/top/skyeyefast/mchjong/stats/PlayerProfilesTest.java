package top.skyeyefast.mchjong.stats;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView.Category;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.replay.ReplayStore;

class PlayerProfilesTest {
    @Test void ranksPersistedPlayersWithoutReadingPrivateReplays(@TempDir Path root) throws Exception {
        UUID older = new UUID(1, 1), newer = new UUID(1, 2);
        var host = new StatisticsStore(root, new Gson());
        host.upsert(older, "Player", summary(10));
        for (int i = 0; i < 10; i++) host.upsert(newer, "player", summary(20 + i));

        var profiles = new PlayerProfiles(root);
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
        assertEquals(1, profiles.load(older, "Player", new ReplayStore(root.resolve("empty-replays"))).totalMatches());
    }

    private static MatchSummary summary(long time) {
        return new MatchSummary(new UUID(5, time), MahjongVariant.RIICHI, 4, time, time + 1,
            true, 0, 1, 25_000, 25_000,
            1, 1, 0, 0, 0, 0, 1, 0, 0, 0,
            0, 0, 0, 0, 0, null, Map.of(), Map.of());
    }
}
