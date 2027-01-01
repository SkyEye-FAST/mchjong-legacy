package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.*;

/** What a table shows to the players around it, and what its settlement sends to the seated ones. */
final class PublicTablesTest {
    private static final UUID HOST = UUID.randomUUID();

    private static long visible(TableView view, ChineseTableScene.Area area, int seat) {
        return new TableBoard(view, List.of(), true).pieces.stream()
            .filter(piece -> piece.area() == area && (seat < 0 || piece.seat() == seat) && piece.tile() >= 0 && !piece.back()).count();
    }

    @Test void spectatorsSeeNoConcealedTileInAnyVariant() {
        for (var variant : MahjongVariant.values()) {
            var room = start(variant, false);
            var view = TableView.world(room, null, SpectatorHandVisibility.HIDDEN);
            assertEquals(-1, view.viewer(), variant.key());
            assertEquals(0, visible(view, ChineseTableScene.Area.HAND, -1), variant.key());
            assertTrue(visible(view, ChineseTableScene.Area.WALL, -1) <= (variant == MahjongVariant.RIICHI ? 1 : 0), variant.key());
            assertTrue(view.controls().isEmpty() && view.waits().isEmpty() && view.riichiCalculations().isEmpty());
            if (view.game() != null) {
                assertTrue(view.game().actions().isEmpty(), variant.key());
                assertTrue(view.game().calculations().isEmpty(), variant.key());
                assertNull(view.game().clock(), variant.key());
                for (var seat : view.game().seats()) {
                    assertTrue(seat.hand().stream().allMatch(tile -> tile < 0), variant.key());
                    assertTrue(seat.drawn() < 0, variant.key());
                }
            }
            roundTrip(view);
        }
    }

    @Test void memberSeesOnlyTheirOwnHand() {
        for (var variant : MahjongVariant.values()) {
            var room = start(variant, false);
            var view = TableView.world(room, HOST, SpectatorHandVisibility.HIDDEN);
            int own = room.seatOf(HOST);
            assertEquals(own, view.viewer());
            for (int seat = 0; seat < room.capacity(); seat++) {
                long shown = visible(view, ChineseTableScene.Area.HAND, seat);
                if (seat != own) assertEquals(0, shown, variant.key());
                else if (!(room instanceof FreePlaySession)) assertTrue(shown > 0, variant.key());
            }
            roundTrip(view);
        }
    }

    @Test void spectatorPolicyDoesNotOverrideMemberPermissions() {
        var room = start(MahjongVariant.RIICHI, false);
        assertEquals(SpectatorHandVisibility.HIDDEN, PublicTables.visibility(room, HOST, SpectatorHandVisibility.ALL));
        assertEquals(SpectatorHandVisibility.ALL, PublicTables.visibility(room, UUID.randomUUID(), SpectatorHandVisibility.ALL));
        assertEquals(SpectatorHandVisibility.HIDDEN, PublicTables.visibility(room, UUID.randomUUID(), null));
        assertEquals(0, visible(TableView.world(room, null, SpectatorHandVisibility.FOLLOW_PLAYERS), ChineseTableScene.Area.HAND, -1));
        assertTrue(visible(TableView.world(room, null, SpectatorHandVisibility.ALL), ChineseTableScene.Area.HAND, -1) >= 52);
        var open = start(MahjongVariant.RIICHI, true);
        assertTrue(visible(TableView.world(open, null, SpectatorHandVisibility.FOLLOW_PLAYERS), ChineseTableScene.Area.HAND, -1) >= 52);
        assertEquals(0, visible(TableView.world(open, null, SpectatorHandVisibility.HIDDEN), ChineseTableScene.Area.HAND, -1));
    }

    @Test void freePlayKeepsItsManualStackOfSticks() {
        var free = (FreePlaySession) start(FreePlayDefinition.FREE_PLAY, false);
        int players = free.capacity();
        free.updateHoldings(Collections.nCopies(players, 24000L), players + 1);
        var board = new TableBoard(TableView.world(free, null, SpectatorHandVisibility.HIDDEN), List.of(), true).state;
        assertEquals(players + 1, board.riichiSticks());
        assertEquals(players + 1, board.tableDepositCount());
        assertEquals(0, board.depositSeats());
        assertEquals(new RiichiDeposits.Placement(0, 1), RiichiDeposits.placements(board).getLast());
    }

    @Test void updatesWithoutAViewCarryNothingElse() {
        for (int kind : new int[] {PublicTables.Update.CLEAR, PublicTables.Update.KEEP}) {
            var copy = roundTrip(kind, null);
            assertNull(copy.view);
        }
        var data = Unpooled.buffer();
        try {
            data.writeInt(0).writeLong(0).writeLong(0).writeByte(PublicTables.Update.VIEW + 1);
            assertThrows(IllegalArgumentException.class, () -> new PublicTables.Update().fromBytes(data));
        } finally {
            data.release();
        }
    }

    /** The other pages of a settlement stay readable at the final standings and after an exit vote. */
    @Test void settlementDetailsLastUntilTheNextHand() {
        for (var variant : MahjongVariant.values()) {
            if (variant == FreePlayDefinition.FREE_PLAY) continue;
            boolean won = false;
            // Another wall when the only hand of a match ends in a draw.
            for (long seed = 1; seed <= 20 && !won; seed++) {
                var debug = new TableDebugSettings();
                debug.seed = seed;
                debug.autoplay = true;
                debug.paceMillis = 1;
                debug.resultDelayMillis = 100_000;
                var room = start(variant, false, false, debug);
                for (int i = 0; i < 20_000 && room.roomView(HOST).settlement() == null; i++) room.tick();
                var before = TableView.of(room, HOST, null, true);
                assertTrue(before.settlement(), variant.key());
                won = variant == MahjongVariant.RIICHI ? !before.riichi().wins().isEmpty()
                    : before.taiwanBill() != null || !before.scoreBills().isEmpty();
                if (!won) continue;
                // Taiwan shows the winning position only to the winner.
                if (variant != MahjongVariant.TAIWAN) assertFalse(before.game().calculations().isEmpty(), variant.key());
                assertTrue(room.requestExit(HOST), variant.key());
                var voting = TableView.of(room, HOST, null, true);
                assertNotNull(voting.exitVote());
                assertEquals(before.scoreBills(), voting.scoreBills(), variant.key());
                assertEquals(before.taiwanBill(), voting.taiwanBill(), variant.key());
                assertEquals(before.settlementTransfers(), voting.settlementTransfers(), variant.key());
                assertEquals(before.billNotes(), voting.billNotes(), variant.key());
                assertEquals(before.game().calculations(), voting.game().calculations(), variant.key());
            }
            assertTrue(won, variant.key());
        }
    }

    private static void roundTrip(TableView view) {
        byte[] sent = TableNetwork.Snapshot.encode(view);
        assertTrue(sent.length <= 16 * 1024, view.variant() + ": " + sent.length + " bytes");
        assertArrayEquals(sent, TableNetwork.Snapshot.encode(roundTrip(PublicTables.Update.VIEW, sent).view), view.variant());
    }

    private static PublicTables.Update roundTrip(int kind, byte[] view) {
        var packet = new PublicTables.Update();
        packet.dimension = -1;
        packet.pos = new BlockPos(-232, 66, 301);
        packet.instance = 67;
        packet.kind = kind;
        packet.data = view;
        var data = Unpooled.buffer();
        try {
            packet.toBytes(data);
            var copy = new PublicTables.Update();
            copy.fromBytes(data.duplicate());
            assertEquals(packet.dimension, copy.dimension);
            assertEquals(packet.pos, copy.pos);
            assertEquals(packet.instance, copy.instance);
            assertEquals(kind, copy.kind);
            data.writeByte(0);
            assertThrows(IllegalArgumentException.class, () -> new PublicTables.Update().fromBytes(data));
            return copy;
        } finally {
            data.release();
        }
    }

    @Test void handheldImportIsScopedToTheSeatedRequester() {
        for (var variant : MahjongVariant.values()) {
            var room = start(variant, false, true);
            assertNull(CalculatorUse.draft(room, UUID.randomUUID(), true));
            // Off the stool, the rules and the public counters are offered without the hand.
            var standing = CalculatorUse.draft(room, HOST, false);
            assertTrue(standing.hand().concealed().isEmpty() && standing.hand().melds().isEmpty());
            if (room instanceof HongKongSession hk) {
                // A dealt flower can still be in the requester's hand after the initial animation.
                var opening = hk.view(HOST).game();
                assertTrue(opening.seats().get(opening.viewerSeat()).hand().stream().anyMatch(Tile::isFlower));
                assertNull(CalculatorImports.fromHand(opening));
                var fallback = CalculatorUse.draft(room, HOST, true);
                assertNotNull(fallback);
                assertEquals(variant, fallback.hand().rules().variant());
                assertTrue(fallback.hand().concealed().isEmpty());
                for (int i = 0; i < 200 && hk.view(HOST).game().phase() == HongKongGame.Phase.DRAW; i++) room.tick();
                assertEquals(HongKongGame.Phase.TURN, hk.view(HOST).game().phase());
            }
            var draft = CalculatorUse.draft(room, HOST, true);
            assertNotNull(draft, variant.key());
            var view = TableView.of(room, HOST, null, true);
            assertEquals(view.calculatorPoints(), draft.points());
            if (room instanceof FreePlaySession session) {
                assertEquals(session.profile().variant(), draft.hand().rules().variant());
            } else {
                assertFalse(view.game().calculations().isEmpty(), variant.key());
                assertEquals(view.game().calculations().getFirst(), draft.hand());
            }
            var packet = new CalculatorUse.Open();
            packet.draft = draft;
            var payload = Unpooled.buffer();
            try {
                packet.toBytes(payload);
                var copy = new CalculatorUse.Open();
                copy.fromBytes(payload);
                assertEquals(draft, copy.draft);
                assertDoesNotThrow(() -> CalculatorDraft.fromInput(copy.draft.hand().input()));
            } finally {
                payload.release();
            }
            room.unseat(HOST);
            var away = CalculatorUse.draft(room, HOST, false);
            if (room instanceof FreePlaySession) assertEquals(draft.points(), away.points());
            else assertNull(away);
        }
        assertNull(CalculatorUse.draft(start(MahjongVariant.RIICHI, false), HOST, true));
        var lobby = VariantDefinitions.createDefaultSession(UUID.randomUUID(), 42);
        assertTrue(lobby.join(HOST, "Host", 0));
        assertEquals(Collections.nCopies(4, 25_000L), CalculatorUse.draft(lobby, HOST, true).points());
    }

    private static TableSession start(MahjongVariant variant, boolean reveal) {
        return start(variant, reveal, false);
    }

    private static TableSession start(MahjongVariant variant, boolean reveal, boolean hints) {
        // The session constructor seed alone does not control the wind draw or the wall.
        var debug = new TableDebugSettings();
        debug.seed = 1L;
        return start(variant, reveal, hints, debug);
    }

    private static TableSession start(MahjongVariant variant, boolean reveal, boolean hints, TableDebugSettings debug) {
        var room = VariantDefinitions.createDefaultSession(UUID.randomUUID(), 42);
        room.configureWorld(WorldPolicy.DEFAULT);
        assertTrue(room.join(HOST, "Host", 0));
        if (room.variant() != variant) room = room.selectVariant(HOST, room.incarnation(), room.decision(), variant);
        assertNotNull(room, variant.key());
        room.configureDebug(debug);
        assertTrue(room.configureEquipment(false, room.requiredTiles()));
        if (hints && !(room instanceof FreePlaySession))
            assertTrue(room.configureConvenienceHints(HOST, room.decision(), true));
        if (reveal) assertTrue(((RiichiSession) room).configureHandVisibility(HOST, room.decision(), PlayerHandVisibility.ALL));
        var players = new ArrayList<UUID>();
        players.add(HOST);
        for (int i = 1; i < room.capacity(); i++) {
            var id = UUID.randomUUID();
            players.add(id);
            assertTrue(room.join(id, "Guest " + i, i));
        }
        var seats = new HashMap<UUID, Integer>();
        for (var id : players) seats.put(id, room.seatOf(id));
        room.synchronizeSeats(seats);
        act(room, HOST, RoomAction.Type.BEGIN_SEATING);
        for (var id : players) seats.put(id, room.seatOf(id));
        room.synchronizeSeats(seats);
        for (var id : players) act(room, id, RoomAction.Type.READY);
        for (int i = 0; i < 200 && (room.lobby() || room.dealing()); i++) room.tick();
        assertFalse(room.lobby());
        return room;
    }

    private static void act(TableSession room, UUID player, RoomAction.Type type) {
        var actions = room.roomActions(player);
        var choice = actions.stream().filter(action -> action.type() == type).findFirst().orElseThrow();
        assertTrue(room.actRoom(player, room.tableId(), room.incarnation(), room.decision(), actions.indexOf(choice)));
    }
}
