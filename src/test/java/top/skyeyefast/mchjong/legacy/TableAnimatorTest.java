package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.WorldPolicy;

final class TableAnimatorTest {
    private static final UUID HOST = UUID.randomUUID();

    private static TableSession startRiichi() {
        var s = VariantDefinitions.createDefaultSession(UUID.randomUUID(), 42);
        s.configureWorld(WorldPolicy.DEFAULT);
        assertTrue(s.join(HOST, "Host", 0));
        s.synchronizeSeats(Map.of(HOST, 0));
        assertTrue(s.configureEquipment(false, s.requiredTiles()));
        var view = TableView.of(s, HOST, null, false);
        for (var c : view.controls()) {
            if (c.name().equals("fill_bots")) s.actRoom(HOST, s.tableId(), view.incarnation(), view.roomDecision(), c.index());
        }
        view = TableView.of(s, HOST, null, false);
        for (var c : view.controls()) {
            if (c.name().equals("begin_seating")) s.actRoom(HOST, s.tableId(), view.incarnation(), view.roomDecision(), c.index());
        }
        s.synchronizeSeats(Map.of(HOST, s.seatOf(HOST)));
        view = TableView.of(s, HOST, null, false);
        for (var c : view.controls()) {
            if (c.name().equals("ready")) s.actRoom(HOST, s.tableId(), view.incarnation(), view.roomDecision(), c.index());
        }
        for (int i = 0; i < 200 && s.lobby(); i++) s.tick();
        return s;
    }

    @Test void dealAndDiscardAnimationsTrackProgressAndRespectToggle() {
        var s = startRiichi();
        var animator = new TableAnimator();
        var view1 = TableView.of(s, HOST, null, false);
        var board1 = new TableBoard(view1, List.of(), true);
        long t0 = 10_000L;
        animator.accept(view1, board1, true, false, false, t0);
        if (view1.dealWaitTicks() > 0) {
            assertTrue(animator.dealing(t0));
            assertTrue(animator.moving(t0, true));
            assertFalse(animator.moving(t0, false));
        }

        // Advance until the viewer can discard a tile.
        for (int tick = 0; tick < 2000; tick++) {
            s.tick();
            var v = TableView.of(s, HOST, null, false);
            if (v.game() != null && v.game().actions().stream().anyMatch(a -> a.name().equals("discard"))) break;
        }
        var before = TableView.of(s, HOST, null, false);
        var boardBefore = new TableBoard(before, List.of(), true);
        long t1 = t0 + 10_000L;
        animator.accept(before, boardBefore, true, false, false, t1);

        var discardAction = before.game().actions().stream()
            .filter(a -> a.name().equals("discard")).findFirst().orElseThrow();
        int idx = before.game().actions().indexOf(discardAction);
        assertTrue(s.act(HOST, s.tableId(), before.incarnation(), before.game().decision(), idx));

        var after = TableView.of(s, HOST, null, false);
        var boardAfter = new TableBoard(after, List.of(), true);
        long t2 = t1 + 1000L;
        animator.accept(after, boardAfter, true, false, false, t2);
        var flight = animator.activeDiscard(t2 + 50, true);
        assertNotNull(flight);
        assertEquals(discardAction.tiles().getFirst(), flight.tile());
        assertNull(animator.activeDiscard(t2 + 50, false));
        assertNull(animator.activeDiscard(t2 + flight.duration() + 1, true));
        assertTrue(animator.moving(t2 + 50, true));
        assertFalse(animator.moving(t2 + 50, false));
    }

    @Test void riichiProgressAndCueExpiry() {
        var animator = new TableAnimator();
        assertEquals(1.0, animator.riichiProgress(0, 5000, true), 1e-6);
        assertEquals(1.0, animator.riichiProgress(0, 5000, false), 1e-6);
        assertTrue(animator.cues(5000).isEmpty());
        assertEquals(0.2, animator.bagHeight(0.2, 0, true), 1e-6);
        assertEquals(0.2, animator.bagHeight(0.2, 0, false), 1e-6);
    }

    @Test void acceptPublicHandlesOpeningDealsAndOpaquePositions() {
        var animator = new TableAnimator();
        var p1 = new PublicBoard.Pose(0, (short) 0, (short) 0, (short) 0, (short) 0, -1, false,
            42, ChineseTableScene.Area.RIVER.ordinal(), 0, 0);
        var b1 = new PublicBoard(MahjongVariant.RIICHI, 0, 0, 0, 0, 0, 0, 70, PublicBoard.Center.NORMAL,
            List.of(25000L, 25000L, 25000L, 25000L), List.of(p1),
            -1, true, true, 0, 0, 0, 0, 0, 0, 0, List.of());
        animator.acceptPublic(b1, true, 1000L);
        assertFalse(animator.dealing(1050L));
        var p2 = new PublicBoard.Pose(0, (short) 2048, (short) 0, (short) 0, (short) 0, -1, false,
            42, ChineseTableScene.Area.RIVER.ordinal(), 0, 0);
        var b2 = new PublicBoard(MahjongVariant.RIICHI, 0, 0, 0, 0, 0, 0, 69, PublicBoard.Center.NORMAL,
            List.of(25000L, 25000L, 25000L, 25000L), List.of(p2),
            -1, true, true, 0, 0, 0, 0, 0, 0, 0, List.of());
        animator.acceptPublic(b2, true, 5000L);
        assertTrue(animator.moving(5050L, true));
        assertFalse(animator.moving(5050L, false));
        // Second dealWaitTicks transition (0 -> positive) triggers dealing again (G7).
        var b3 = new PublicBoard(MahjongVariant.RIICHI, 0, 0, 0, 0, 0, 0, 70, PublicBoard.Center.NORMAL,
            List.of(25000L, 25000L, 25000L, 25000L), List.of(p2),
            -1, true, true, 0, 20, 20, 0, 0, 0, 0, List.of());
        animator.acceptPublic(b3, true, 6000L);
        assertTrue(animator.dealing(6050L));
    }
}
