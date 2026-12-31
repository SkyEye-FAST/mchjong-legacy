package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.PaymentMedium;

final class PaymentDrawersTest {
    @Test void depositsAndTransfersAreAtomicPrivateAndConservedAcrossReload() {
        var drawers = new PaymentDrawers(PaymentMedium.POINT_STICKS, 25000, 4, false, new int[0]);
        var view = drawers.view(0);
        int hundred = view.values().indexOf(100), thousand = view.values().indexOf(1000);
        assertEquals(view.values().size(), view.counts().size());
        assertFalse(drawers.transfer(0, 0, 4, hundred, 1));
        assertFalse(drawers.transfer(-1, 0, 1, thousand, 1));
        assertFalse(drawers.transfer(0, 0, 1, thousand, Integer.MAX_VALUE));
        assertTrue(drawers.transfer(0, 0, 4, thousand, 1));
        assertFalse(drawers.transfer(0, 0, 4, thousand, 1));
        assertEquals(1, drawers.view(3).centre());
        assertEquals(3, drawers.view(0).counts().get(thousand));
        assertEquals(4, drawers.view(3).counts().get(thousand));
        assertTrue(drawers.transfer(2, 1, 2, thousand, 1));
        assertTrue(drawers.transfer(2, 2, 1, hundred, 5));
        var restored = new PaymentDrawers(PaymentMedium.POINT_STICKS, 25000, 4, false, drawers.save());
        assertEquals(List.of(24000L, 25500L, 25500L, 25000L), restored.view(0).holdings());
        int[] forged = drawers.save();
        forged[hundred]++;
        assertThrows(IllegalArgumentException.class,
            () -> new PaymentDrawers(PaymentMedium.POINT_STICKS, 25000, 4, false, forged));
    }

    @Test void aDebtCardIsHeldOutsideTheBalanceAndCannotBeClaimedTwice() {
        var drawer = new PaymentDrawers(PaymentMedium.SCORING_CARDS, 500, 4, true, new int[0]);
        int debt = drawer.view(1).values().indexOf(-500);
        assertEquals(500, drawer.view(1).holdings().get(1));
        assertFalse(drawer.transfer(1, 0, 2, debt, 1));
        assertTrue(drawer.transfer(1, 0, 1, debt, 1));
        assertFalse(drawer.transfer(1, 1, 1, debt, 1));
        var restored = new PaymentDrawers(PaymentMedium.SCORING_CARDS, 500, 4, true, drawer.save());
        assertFalse(restored.view(1).reserve());
        assertTrue(restored.view(2).reserve());
        assertEquals(0, restored.view(1).holdings().get(1));
        assertFalse(restored.transfer(1, 0, 4, debt, 1));
    }

    @Test void payExactTransfersRepresentableAmountsAtomically() {
        var drawers = new PaymentDrawers(PaymentMedium.POINT_STICKS, 25000, 4, false, new int[0]);
        var view = drawers.view(0);
        assertEquals(3900, PaymentDrawers.maxPayable(view.values(), view.counts(), 3900));
        assertEquals(0, PaymentDrawers.maxPayable(view.values(), view.counts(), 3950));
        assertFalse(drawers.payExact(0, 0, 0, 1000));
        assertFalse(drawers.payExact(0, 0, 1, 3950));
        assertTrue(drawers.payExact(0, 0, 1, 3900));
        assertEquals(List.of(21100L, 28900L, 25000L, 25000L), drawers.view(0).holdings());
    }
}
