package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.RiichiScoringTable;

final class WashizuAndChartTest {
    @Test void scoringChartSizesCycleAndLookup() {
        assertEquals(ScoringChartSize.STANDARD, ScoringChartSize.byName("3x2"));
        assertEquals(ScoringChartSize.STANDARD, ScoringChartSize.byName("invalid"));
        assertEquals(ScoringChartSize.STANDARD, ScoringChartSize.byOrdinal(-1));
        assertEquals(ScoringChartSize.STANDARD, ScoringChartSize.byOrdinal(99));
        assertEquals(ScoringChartSize.COMPACT, ScoringChartSize.byName("2x1"));
        assertEquals(ScoringChartSize.MEDIUM, ScoringChartSize.COMPACT.next());
        assertEquals(ScoringChartSize.STANDARD, ScoringChartSize.MEDIUM.next());
        assertEquals(ScoringChartSize.LARGE, ScoringChartSize.STANDARD.next());
        assertEquals(ScoringChartSize.COMPACT, ScoringChartSize.LARGE.next());
    }

    @Test void riichiScoringTableHandlesKiriageAndLimits() {
        var standard430 = RiichiScoringTable.cell(4, 30, false);
        var kiriage430 = RiichiScoringTable.cell(4, 30, true);
        assertTrue(standard430.kiriageCandidate());
        assertFalse(standard430.mangan());
        assertEquals(7700, standard430.childRon());
        assertEquals(11600, standard430.dealerRon());
        assertTrue(kiriage430.mangan());
        assertEquals(8000, kiriage430.childRon());
        assertEquals(12000, kiriage430.dealerRon());

        var standard360 = RiichiScoringTable.cell(3, 60, false);
        var kiriage360 = RiichiScoringTable.cell(3, 60, true);
        assertTrue(standard360.kiriageCandidate());
        assertFalse(standard360.mangan());
        assertTrue(kiriage360.mangan());

        var limits = RiichiScoringTable.limits();
        assertEquals(5, limits.size());
        assertEquals("mangan", limits.getFirst().id());
        assertEquals("yakuman", limits.getLast().id());
    }

    @Test void tableSettingsInformationIncludesNewToggles() {
        var info = TableSettings.Information.values();
        assertEquals(18, info.length);
        assertEquals("seat_cards", TableSettings.Information.SEAT_CARDS.key());
        assertEquals("round_status", TableSettings.Information.ROUND_STATUS.key());
        assertEquals("rules", TableSettings.Information.RULES.key());
        assertEquals("focus", TableSettings.Information.FOCUS.key());
        assertEquals("roles", TableSettings.Information.ROLES.key());
        assertEquals("results", TableSettings.Information.RESULTS.key());
        assertEquals("explanation_marks", TableSettings.Information.EXPLANATION_MARKS.key());
        assertEquals(3, TableSettings.GuideLines.values().length);
    }

    @Test void tableAppearanceGlassBackAndForGlass() {
        var base = new TableAppearance(Equipment.Material.OAK, 1, false, Equipment.Material.BONE, 2, "kansai", 3);
        var restored = TableAppearance.read(base.write());
        assertEquals(base, restored);
        assertEquals(3, restored.glassBack());
        var glass = base.forGlass();
        assertEquals(Equipment.Material.GLASS, glass.material());
        assertEquals(3, glass.back());
        assertSame(glass, glass.forGlass());
        assertEquals(-1, TableAppearance.EMPTY.glassBack());
        var withDrawers = new TableAppearance(Equipment.Material.OAK, 1, false, Equipment.Material.BONE, 2, "kansai", 3, true);
        assertTrue(TableAppearance.read(withDrawers.write()).drawers());
        assertFalse(TableAppearance.read(base.write()).drawers());
        var withBack = new TableAppearance(Equipment.Material.OAK, 1, false, Equipment.Material.BONE, 2, "kansai", 3, true, "mchjong:diamond");
        var restoredBack = TableAppearance.read(withBack.write());
        assertEquals("mchjong:diamond", restoredBack.backPreset());
        assertEquals("mchjong:diamond", restoredBack.forGlass().backPreset());
    }

    @Test void tableProjectionDistanceSquaredOrdersDepthAndLateralOffset() {
        double center = TableProjection.distanceSquared(0, 0, 0);
        double side = TableProjection.distanceSquared(200, 0, 0);
        double nearer = TableProjection.distanceSquared(0, 200, 0);
        double farther = TableProjection.distanceSquared(0, -200, 0);
        assertTrue(side > center);
        assertTrue(nearer < center);
        assertTrue(farther > center);
    }
}
