package top.skyeyefast.mchjong.legacy;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.replay.ReplayStore;
import top.skyeyefast.mchjong.stats.PlayerProfiles;

/** Headless checks against the same embedded engine used by the mod. */
final class LobbyTest {
    private static final Gson JSON = new Gson();
    private static final UUID HOST = UUID.randomUUID();

    @Test void roomSettingsRoundTrip() {
        for (var variant : MahjongVariant.values()) checkRules(variant);
    }

    @Test void automaticSeating() { opening(false); }
    @Test void manualWindDraw() { opening(true); }

    @Test void liveSceneUsesOnlyRecipientTiles() {
        for (var variant : MahjongVariant.values()) {
            if (!VariantDefinitions.keepsRecords(variant)) continue;
            var s = room(variant, false);
            act(s, "fill_bots");
            act(s, "begin_seating");
            s.synchronizeSeats(Map.of(HOST, s.seatOf(HOST)));
            act(s, "ready");
            for (int i = 0; i < 200; i++) {
                s.tick();
                if (!s.lobby() && !TableView.of(s, HOST, null, false).game().seats().get(s.seatOf(HOST)).hand().isEmpty()) break;
            }
            var view = snapshot(s);
            var board = new TableBoard(view, List.of(), true);
            long wall = board.pieces.stream().filter(p -> p.area() == ChineseTableScene.Area.WALL).count();
            require(wall > 0 && wall == view.game().wall().stream().filter(t -> t != Tile.ABSENT).count(), "wall " + variant);
            var hand = new TableHand(board.state, 740);
            var own = board.state.seats().get(view.viewer()).hand();
            require(!own.isEmpty(), "deal " + variant);
            for (int id : own) {
                var point = hand.point(id);
                require(hand.pick(point.x(), point.y(), Tile.ABSENT) == id, "immersive pick " + variant);
            }
            for (var piece : board.pieces) {
                if (piece.area() == ChineseTableScene.Area.HAND && piece.seat() != view.viewer())
                    require(piece.tile() == Tile.HIDDEN, "hidden opponent " + variant);
            }
        }
    }

    @Test void profileIncludesPrivateHistoryOnce(@TempDir Path root) throws IOException {
        var s = room(MahjongVariant.MCR, false);
        act(s, "fill_bots");
        act(s, "begin_seating");
        s.synchronizeSeats(Map.of(HOST, s.seatOf(HOST)));
        act(s, "ready");
        for (int i = 0; i < 24000 && s.pendingReplays().isEmpty(); i++) s.tick();
        var match = s.pendingReplays().getFirst();
        var replays = new ReplayStore(root.resolve("replays"));
        replays.save(match);
        var profiles = new PlayerProfiles(root.resolve("statistics"));
        var before = profiles.load(HOST, "Host", replays);
        require(before.totalMatches() == 1 && !before.entries().isEmpty(), "previously saved replay");
        profiles.record(match);
        require(before.equals(profiles.load(HOST, "Host", replays)), "no duplicate on archive retry");
        require(profiles.load(UUID.randomUUID(), "Other", replays).totalMatches() == 0, "private history");
    }

    private static TableSession room(MahjongVariant variant, boolean manual) {
        var s = VariantDefinitions.createDefaultSession(UUID.randomUUID(), 42);
        s.configureWorld(WorldPolicy.DEFAULT);
        require(s.join(HOST, "Host", 0), "join");
        if (s.variant() != variant) s = s.selectVariant(HOST, s.incarnation(), s.decision(), variant);
        s.synchronizeSeats(Map.of(HOST, 0));
        require(s.configureEquipment(manual, s.requiredTiles()), "equipment");
        return s;
    }

    private static TableView snapshot(TableSession s) {
        var view = TableView.of(s, HOST, null, true);
        var received = JSON.fromJson(JSON.toJson(view), TableView.class);
        require(view.equals(received), "snapshot round trip");
        return received;
    }

    private static void checkRules(MahjongVariant variant) {
        var s = room(variant, false);
        var original = snapshot(s).lobby().rules();
        require(!new MatchRules(variant, -1, List.of()).apply(s, HOST, s.decision()), "malformed rules");
        if (original.values().isEmpty()) return;
        var proposal = switch (original.restore()) {
            case RiichiRules r -> MatchRules.of(variant, r.with(RiichiRuleOption.STARTING_POINTS, 28700));
            case SichuanRules r -> MatchRules.of(variant, SichuanRuleOption.MATCH_HANDS.with(r, 12));
            case HongKongRules r -> MatchRules.of(variant, new HongKongRules(!r.flowers()));
            case TaiwanGameState.Rules r -> new MatchRules(variant, original.preset(), List.of(1, 13, 7, 2, 3));
            default -> throw new AssertionError(variant);
        };
        require(!proposal.apply(s, HOST, s.decision() - 1), "outdated decision");
        require(!proposal.apply(s, UUID.randomUUID(), s.decision()), "outsider");
        require(proposal.apply(s, HOST, s.decision()), "apply " + variant);
        require(snapshot(s).lobby().rules().equals(proposal), "read back " + variant);
        require(MatchRules.current(TableSessionCodec.restore(TableSessionCodec.save(s))).equals(proposal), "persist " + variant);
        require(MatchRules.of(variant, proposal.calculatorRules()).equals(proposal), "calculator rules " + variant);
    }

    private static void opening(boolean manual) {
        var s = room(MahjongVariant.RIICHI, manual);
        var three = MatchRules.of(s.variant(), RiichiPreset.TENHOU_3.config().with(RiichiRuleOption.IPPATSU, 0));
        var guest = UUID.randomUUID();
        require(s.join(guest, "Guest", 3), "fourth seat");
        require(!three.apply(s, HOST, s.decision()), "occupied fourth seat");
        require(!three.apply(s, guest, s.decision()), "guest edit");
        act(s, "kick");
        require(three.apply(s, HOST, s.decision()), "switch to three players");
        act(s, "fill_bots");
        act(s, "begin_seating");
        if (manual) {
            require(snapshot(s).lobby().stage() == RoomSeating.Stage.DRAWING, "wind lottery");
            act(s, "draw_wind");
            for (int i = 0; i < 200 && s.seatingStage() == RoomSeating.Stage.DRAWING; i++) s.tick();
        }
        s.synchronizeSeats(Map.of(HOST, s.seatOf(HOST)));
        require(snapshot(s).lobby().stage() == RoomSeating.Stage.POSITIONING, "seating");
        var four = MatchRules.of(s.variant(), RiichiPreset.TENHOU_4.config());
        require(!four.apply(s, HOST, s.decision()), "changing seats after assignment");
        act(s, "ready");
        for (int i = 0; i < 200 && s.lobby(); i++) s.tick();
        require(!s.lobby() && snapshot(s).game().seats().size() == 3, "open three-player game");
    }

    private static void act(TableSession s, String name) {
        var view = snapshot(s);
        var action = view.controls().stream().filter(o -> o.name().equals(name)).findFirst().orElseThrow();
        require(s.actRoom(HOST, s.tableId(), view.incarnation(), view.roomDecision(), action.index()), name);
    }

    private static void require(boolean condition, String operation) {
        if (!condition) throw new AssertionError(operation);
    }
}
