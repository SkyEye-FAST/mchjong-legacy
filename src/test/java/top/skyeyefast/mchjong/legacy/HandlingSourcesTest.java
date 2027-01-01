package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.*;

/** Plays the opening of a manual table and compares the announced wall tiles with those the engine takes. */
final class HandlingSourcesTest {
    private static final List<String> STEPS = List.of("shuffle", "build_wall", "pick_up_dice", "roll_dice", "take_packet",
        "draw", "replace_flower", "flower", "pass", "discard", "ready", "finish_dice", "open_wall");

    @Test void everyChineseVariantNamesTheTilesItTakesNext() {
        for (var variant : MahjongVariant.values()) {
            if (!VariantDefinitions.keepsRecords(variant) || variant == MahjongVariant.RIICHI) continue;
            for (long seed = 1; seed <= 4; seed++) play(variant, seed);
        }
    }

    private static void play(MahjongVariant variant, long seed) {
        var players = IntStream.range(0, 4).mapToObj(seat -> new UUID(77, seat)).toList();
        var room = VariantDefinitions.createDefaultSession(UUID.randomUUID(), seed);
        room.configureWorld(WorldPolicy.DEFAULT);
        assertTrue(room.join(players.getFirst(), "Player 0", 0));
        if (room.variant() != variant) room = room.selectVariant(players.getFirst(), room.incarnation(), room.decision(), variant);
        for (int seat = 1; seat < 4; seat++) assertTrue(room.join(players.get(seat), "Player " + seat, seat));
        assertTrue(room.configureEquipment(true, room.requiredTiles()));
        seat(room, players);
        for (int i = 0; i < 40 && room.lobby(); i++) {
            for (var player : players) for (var action : room.roomActions(player)) {
                boolean ready = action.type() == RoomAction.Type.READY && !room.participants().get(room.seatOf(player)).ready();
                if (!ready && action.type() != RoomAction.Type.BEGIN_SEATING && action.type() != RoomAction.Type.DRAW_WIND) continue;
                room.actRoom(player, room.tableId(), room.incarnation(), room.decision(), room.roomActions(player).indexOf(action));
                break;
            }
            seat(room, players);
            room.tick();
        }
        assertFalse(room.lobby(), variant.key());
        int packets = 0, taken = 0;
        boolean over = false;
        for (int i = 0; i < 700 && !over; i++) {
            TableView view = null;
            TableView.Action action = null;
            int rank = Integer.MAX_VALUE;
            // Preferably a step of the opening; otherwise whatever a ruleset asks for, such as the void suit.
            for (var player : players) {
                var candidate = TableView.of(room, player, null, false);
                over |= candidate.settlement();
                for (var offered : candidate.game().actions()) {
                    int step = STEPS.indexOf(offered.name());
                    if (step < 0) step = STEPS.size();
                    if (step < rank) { view = candidate; action = offered; rank = step; }
                }
            }
            if (action == null) { room.tick(); continue; }
            var before = view.game().wall();
            var sources = view.game().handlingSources();
            var player = players.stream().filter(actor(room, view)).findFirst().orElseThrow();
            assertTrue(room.act(player, room.tableId(), view.incarnation(), view.matchDecision(), view.game().actions().indexOf(action)),
                variant.key() + " " + action);
            var after = TableView.of(room, player, null, false).game();
            if (!action.name().equals("take_packet") && !action.name().equals("draw") || after == null || after.wall().size() != before.size()) continue;
            var gone = new HashSet<Integer>();
            for (int slot = 0; slot < before.size(); slot++)
                if (before.get(slot) != Tile.ABSENT && after.wall().get(slot) == Tile.ABSENT) gone.add(slot);
            var context = variant.key() + " seed " + seed + " after " + taken + ": " + action.name() + " " + sources + " took " + gone;
            assertTrue(sources.containsAll(gone), context);
            for (int slot : sources) assertTrue(gone.contains(slot) || gone.contains(slot + 1), context);
            packets++;
            taken += gone.size();
        }
        assertTrue(packets >= 17, variant.key() + " seed " + seed + " took only " + packets + " packets, then " + TableView.of(room, players.getFirst(), null, false).game().phase());
    }

    private static java.util.function.Predicate<UUID> actor(TableSession room, TableView view) {
        return player -> room.seatOf(player) == view.viewer();
    }

    private static void seat(TableSession room, List<UUID> players) {
        var seats = new HashMap<UUID, Integer>();
        for (var player : players) seats.put(player, room.seatOf(player));
        room.synchronizeSeats(seats);
    }
}
