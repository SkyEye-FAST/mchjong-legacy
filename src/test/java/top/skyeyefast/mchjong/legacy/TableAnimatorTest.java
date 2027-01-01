package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.SpectatorHandVisibility;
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

    /** The same animator draws a table for passers-by, who can only see where tiles move. */
    @Test void spectatorsSeeTheDealAndMovesWithoutFaces() {
        var s = startRiichi();
        var animator = new TableAnimator();
        var deal = TableView.world(s, null, SpectatorHandVisibility.HIDDEN);
        assertTrue(deal.dealWaitTicks() > 0);
        long now = 10_000L;
        animator.accept(deal, new TableBoard(deal, List.of(), true), true, false, false, now);
        assertTrue(animator.dealing(now + 50));
        for (int tick = 0; tick < 2000; tick++) {
            s.tick();
            var own = TableView.of(s, HOST, null, false);
            if (own.dealWaitTicks() == 0 && own.game() != null
                && own.game().actions().stream().anyMatch(a -> a.name().equals("discard"))) break;
        }
        var before = TableView.world(s, null, SpectatorHandVisibility.HIDDEN);
        now += 60_000;
        animator.accept(before, new TableBoard(before, List.of(), true), true, false, false, now);
        now += 60_000;
        assertFalse(animator.moving(now, true));
        assertTrue(animator.sample(now, true).stream()
            .filter(sample -> sample.area() == ChineseTableScene.Area.HAND).allMatch(sample -> sample.tile() < 0));

        var own = TableView.of(s, HOST, null, false);
        var discard = own.game().actions().stream().filter(a -> a.name().equals("discard")).findFirst().orElseThrow();
        assertTrue(s.act(HOST, s.tableId(), own.incarnation(), own.game().decision(), own.game().actions().indexOf(discard)));
        var after = TableView.world(s, null, SpectatorHandVisibility.HIDDEN);
        animator.accept(after, new TableBoard(after, List.of(), true), true, false, false, now);
        assertTrue(animator.moving(now + 50, true));
        assertFalse(animator.moving(now + 50, false));

        // Sitting down changes what may be seen, so nothing flies from a hidden place to a visible one.
        var seated = TableView.world(s, HOST, SpectatorHandVisibility.HIDDEN);
        animator.accept(seated, new TableBoard(seated, List.of(), true), true, false, false, now + 60);
        assertFalse(animator.moving(now + 70, true));
    }
}
