package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.*;

final class PublicBoardTest {
    private static final UUID HOST = UUID.randomUUID();

    @Test void concealedSnapshotsUseOnlyPublicFacesInEveryVariant() {
        for (var variant : MahjongVariant.values()) {
            var room = start(variant, false);
            var ids = new PublicBoard.OpaqueIds();
            var hidden = PublicBoard.project(room, SpectatorHandVisibility.HIDDEN, true, ids);
            var scene = TableBoard.spectator(room, SpectatorHandVisibility.HIDDEN, true);
            assertNotNull(hidden, variant.key());
            assertFalse(hidden.tiles().isEmpty(), variant.key());
            assertEquals(scene.pieces.size(), hidden.tiles().size());
            int hands = 0;
            for (int i = 0; i < scene.pieces.size(); i++) {
                var piece = scene.pieces.get(i);
                if (piece.area() == ChineseTableScene.Area.HAND) hands++;
                if (piece.area() == ChineseTableScene.Area.HAND || piece.back() || piece.area() == ChineseTableScene.Area.LOOSE)
                    assertEquals(Tile.HIDDEN, hidden.tiles().get(i).tile(), variant.key());
            }
            if (!(room instanceof FreePlaySession)) assertTrue(hands > 0, variant.key());
            if (!(room instanceof RiichiSession))
                assertEquals(hidden, PublicBoard.project(room, SpectatorHandVisibility.ALL, true, ids));
            roundTrip(hidden);
        }
    }

    @Test void publicDepositPositionsRoundTripAndFreePlayKeepsItsManualStack() {
        var marked = new PublicBoard(MahjongVariant.RIICHI, 0, 1, 0, 0, 2, 0b1001, 30,
            List.of(24000L, 25000L, 25000L, 24000L), List.of());
        roundTrip(marked);
        assertThrows(IllegalArgumentException.class, () -> new PublicBoard(MahjongVariant.RIICHI,
            0, 1, 0, 0, 2, 0b1001, 30, List.of(24000L, 25000L, 24000L), List.of()));

        var free = (FreePlaySession) start(FreePlayDefinition.FREE_PLAY, false);
        int players = free.capacity();
        free.updateHoldings(java.util.Collections.nCopies(players, 24000L), players + 1);
        var board = TableBoard.spectator(free, SpectatorHandVisibility.HIDDEN, true).state;
        assertEquals(players + 1, board.riichiSticks());
        assertEquals(players + 1, board.tableDepositCount());
        assertEquals(0, board.depositSeats());
        assertEquals(new RiichiDeposits.Placement(0, 1), RiichiDeposits.placements(board).getLast());
        roundTrip(PublicBoard.project(free, SpectatorHandVisibility.HIDDEN, true));
    }

    @Test void spectatorPolicyDoesNotOverrideMemberPermissions() {
        var room = start(MahjongVariant.RIICHI, false);
        assertEquals(SpectatorHandVisibility.HIDDEN, PublicTables.visibility(room, HOST, SpectatorHandVisibility.ALL));
        assertEquals(SpectatorHandVisibility.ALL, PublicTables.visibility(room, UUID.randomUUID(), SpectatorHandVisibility.ALL));
        assertEquals(SpectatorHandVisibility.HIDDEN, PublicTables.visibility(room, UUID.randomUUID(), null));
        var ids = new PublicBoard.OpaqueIds();
        var hidden = PublicBoard.project(room, SpectatorHandVisibility.HIDDEN, true, ids);
        assertEquals(hidden, PublicBoard.project(room, SpectatorHandVisibility.FOLLOW_PLAYERS, true, ids));
        assertNotEquals(hidden, PublicBoard.project(room, SpectatorHandVisibility.ALL, true, ids));
        var exposed = start(MahjongVariant.RIICHI, true);
        var exposedIds = new PublicBoard.OpaqueIds();
        assertEquals(PublicBoard.project(exposed, SpectatorHandVisibility.ALL, true, exposedIds),
            PublicBoard.project(exposed, SpectatorHandVisibility.FOLLOW_PLAYERS, true, exposedIds));
        assertNotEquals(PublicBoard.project(exposed, SpectatorHandVisibility.HIDDEN, true, exposedIds),
            PublicBoard.project(exposed, SpectatorHandVisibility.FOLLOW_PLAYERS, true, exposedIds));
    }

    @Test void copyIdsAndFaceDownIdentitiesAreDiscarded() {
        assertEquals(pose(Tile.id(4, 0, true), false), pose(Tile.id(4, 3, true), false));
        assertNotEquals(pose(Tile.id(4, 0, true), false), pose(Tile.id(4, 0, false), false));
        assertEquals(pose(Tile.id(4, 0, true), true), pose(143, true));
        assertEquals(Tile.HIDDEN, pose(143, true).tile());
        assertThrows(IllegalArgumentException.class, () -> new PublicBoard.Pose(0, (short) 0, (short) 0, (short) 0, (short) 0, 1));
    }

    @Test void washizuCenterAndGlassFlagsRoundTripAndRejectInvalidBits() {
        var glassPose = PublicBoard.Pose.of(new ChineseTableScene.Piece(Tile.id(4, 0, false), 0,
            ChineseTableScene.Area.HAND, 0, Vec3d.ZERO, 0, true, true, TileDimensions.SMALL), true);
        assertTrue(glassPose.glass());
        assertEquals(Tile.id(4, 0, false), glassPose.tile());
        var hole = new PublicBoard(MahjongVariant.RIICHI, 0, 0, 0, 0, 0, 0, 30, PublicBoard.Center.HOLE,
            List.of(25000L, 25000L, 25000L, 25000L), List.of(glassPose));
        roundTrip(hole);
        var bag = new PublicBoard(MahjongVariant.RIICHI, 0, 0, 0, 0, 0, 0, 30, PublicBoard.Center.BAG,
            List.of(25000L, 25000L, 25000L, 25000L), List.of(glassPose));
        roundTrip(bag);
        var data = Unpooled.buffer();
        try {
            hole.write(data);
            // Pose flags byte is 4 bytes before the end of the single 14-byte pose (id:2, meta:1, index:1).
            int flagOffset = data.writerIndex() - 5;
            data.setByte(flagOffset, 0x08);
            assertThrows(IllegalArgumentException.class, () -> PublicBoard.read(data.duplicate()));
            data.setByte(flagOffset, 0x03);
            assertThrows(IllegalArgumentException.class, () -> PublicBoard.read(data.duplicate()));
        } finally {
            data.release();
        }
    }

    @Test void opaqueIdsDistinguishVisibleCopiesAndProjectForMemberShowsOnlyOwnHand() {
        var room = start(MahjongVariant.RIICHI, false);
        var ids = new PublicBoard.OpaqueIds();
        var member = PublicBoard.projectForMember(room, HOST, true, ids);
        assertNotNull(member);
        assertEquals(room.seatOf(HOST), member.viewerSeat());
        long ownVisible = member.tiles().stream()
            .filter(p -> p.area() == ChineseTableScene.Area.HAND.ordinal() && p.seat() == member.viewerSeat() && p.tile() >= 0)
            .count();
        long otherVisible = member.tiles().stream()
            .filter(p -> p.area() == ChineseTableScene.Area.HAND.ordinal() && p.seat() != member.viewerSeat() && p.tile() >= 0)
            .count();
        assertTrue(ownVisible > 0);
        assertEquals(0, otherVisible);
        var hiddenIds = member.tiles().stream()
            .filter(p -> p.tile() < 0)
            .mapToInt(PublicBoard.Pose::id).distinct().toArray();
        assertTrue(hiddenIds.length == 0 || (hiddenIds.length == 1 && hiddenIds[0] == 0));

        // Same visible engraving on two different tile copy IDs receives distinct opaque non-zero IDs.
        var p1 = new ChineseTableScene.Piece(Tile.id(0, 0, false), 0, ChineseTableScene.Area.RIVER, 0, Vec3d.ZERO, 0, true, false, TileDimensions.SMALL);
        var p2 = new ChineseTableScene.Piece(Tile.id(0, 1, false), 0, ChineseTableScene.Area.RIVER, 1, Vec3d.ZERO, 0, true, false, TileDimensions.SMALL);
        int id1 = ids.idFor(p1, false);
        int id2 = ids.idFor(p2, false);
        assertTrue(id1 > 0 && id2 > 0);
        assertNotEquals(id1, id2);
        roundTrip(member);
    }

    @Test void audioCuesRoundTripInPublicUpdatePacket() {
        var board = new PublicBoard(MahjongVariant.RIICHI, 0, 1, 0, 0, 1, 0b0001, 30, PublicBoard.Center.BAG,
            List.of(24000L, 25000L, 25000L, 25000L), List.of(),
            -1, true, true, 120, 10, 40, 2, 3 | (5 << 3), 17 | (17 << 5), 1 | (2 << 1) | (3 << 3),
            List.of("mchjong:end_rod", VoicePresets.DEFAULT, VoicePresets.DEFAULT, VoicePresets.DEFAULT));
        var packet = new PublicTables.Update();
        packet.dimension = 0;
        packet.pos = new BlockPos(1, 64, 2);
        packet.instance = 99;
        packet.board = board;
        packet.audioSequence = 7;
        packet.cues = List.of(new PublicBoard.AudioCue("tile_discard", null, 0, VoicePresets.DEFAULT),
            new PublicBoard.AudioCue("tile_call", "pon", 4, "mchjong:voice_a"));
        var buf = Unpooled.buffer();
        try {
            packet.toBytes(buf);
            var copy = new PublicTables.Update();
            copy.fromBytes(buf);
            assertEquals(board, copy.board);
            assertEquals(7, copy.audioSequence);
            assertEquals(packet.cues, copy.cues);
            assertEquals(0.12, copy.board.bagHeight(), 1e-6);
            assertArrayEquals(new int[]{3, 5, 0}, copy.board.diceFaces());
            assertTrue(copy.board.hasFreePlayMarker());
            assertEquals(2, copy.board.markerRoundWind());
            assertEquals(3, copy.board.markerRepeatCount());
            assertEquals(List.of("mchjong:end_rod", VoicePresets.DEFAULT, VoicePresets.DEFAULT, VoicePresets.DEFAULT), copy.board.depositSticks());
        } finally {
            buf.release();
        }
    }

    @Test void handheldImportIsScopedToTheSeatedRequester() {
        for (var variant : MahjongVariant.values()) {
            var room = start(variant, false, true);
            assertNull(CalculatorUse.draft(room, UUID.randomUUID(), true));
            assertNull(CalculatorUse.draft(room, HOST, false));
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
        }
        assertNull(CalculatorUse.draft(start(MahjongVariant.RIICHI, false), HOST, true));
    }

    @Test void calculatorKeepsImportedHistoryUntilTheHandIsCleared() {
        var input = new CalculatorInput(MahjongVariant.RIICHI, RiichiPreset.TENHOU_4.config(), List.of(), List.of(),
            null, List.of(), List.of(), List.of(), List.of(), Map.of("history", "calls", "honba", "0"), List.of());
        var draft = CalculatorDraft.fromInput(input);
        draft.change(draft.setup.fields().stream().filter(f -> f.id().equals("honba")).findFirst().orElseThrow(), 1);
        assertEquals("calls", draft.input().situation().get("history"));
        assertEquals("1", draft.input().situation().get("honba"));
        draft.clear();
        assertFalse(draft.input().situation().containsKey("history"));
    }

    private static PublicBoard.Pose pose(int tile, boolean back) {
        return PublicBoard.Pose.of(new ChineseTableScene.Piece(tile, 0, ChineseTableScene.Area.MELD,
            0, Vec3d.ZERO, 0, true, back, TileDimensions.SMALL));
    }

    private static void roundTrip(PublicBoard board) {
        var packet = new PublicTables.Update();
        packet.dimension = -1;
        packet.pos = new BlockPos(-232, 66, 301);
        packet.instance = 67;
        packet.board = board;
        var data = Unpooled.buffer();
        try {
            packet.toBytes(data);
            assertTrue(data.readableBytes() <= 4096);
            var copy = new PublicTables.Update();
            copy.fromBytes(data.duplicate());
            assertEquals(packet.dimension, copy.dimension);
            assertEquals(packet.pos, copy.pos);
            assertEquals(packet.instance, copy.instance);
            assertEquals(board, copy.board);
            data.writeByte(0);
            assertThrows(IllegalArgumentException.class, () -> copy.fromBytes(data.duplicate()));
            data.clear();
            board.write(data);
            data.setByte(data.writerIndex() - 14 * board.tiles().size() - 1, PublicBoard.MAX_PIECES + 1);
            assertThrows(IllegalArgumentException.class, () -> PublicBoard.read(data));
        } finally {
            data.release();
        }
    }

    private static TableSession start(MahjongVariant variant, boolean reveal) {
        return start(variant, reveal, false);
    }

    private static TableSession start(MahjongVariant variant, boolean reveal, boolean hints) {
        var room = VariantDefinitions.createDefaultSession(UUID.randomUUID(), 42);
        room.configureWorld(WorldPolicy.DEFAULT);
        assertTrue(room.join(HOST, "Host", 0));
        if (room.variant() != variant) room = room.selectVariant(HOST, room.incarnation(), room.decision(), variant);
        assertNotNull(room, variant.key());
        // The session constructor seed alone does not control the wind draw or the wall.
        var debug = new TableDebugSettings();
        debug.seed = 1L;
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
