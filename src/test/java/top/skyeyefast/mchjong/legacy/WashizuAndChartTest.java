package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.init.Bootstrap;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.PreparationProblem;
import top.skyeyefast.mchjong.engine.RedFives;
import top.skyeyefast.mchjong.engine.RiichiScoringTable;

final class WashizuAndChartTest {
    static {
        Bootstrap.register();
    }

    @Test void anIdleTableListsWhatANewRoomLacks() {
        // Without a world the block is unknown, which counts as an ordinary table.
        var equipment = new TableEntity().equipment;
        assertEquals(List.of(PreparationProblem.CLOTH, PreparationProblem.CASE, PreparationProblem.DICE), equipment.missingForNewRoom());
        equipment.setStackInSlot(TableEquipment.CLOTH, new ItemStack(Equipment.CLOTH));
        for (var reds : RedFives.values()) {
            equipment.setStackInSlot(0, BoxInventory.stocked(reds));
            assertEquals(List.of(), equipment.missingForNewRoom());
        }
    }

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
        var withBack = new TableAppearance(Equipment.Material.OAK, 1, false, Equipment.Material.BONE, 2, "kansai", 3, true,
            "mchjong:diamond", "mchjong:plum_blossom");
        var restoredBack = TableAppearance.read(withBack.write());
        assertEquals("mchjong:diamond", restoredBack.backPreset());
        assertEquals("mchjong:plum_blossom", restoredBack.glassBackPreset());
        assertEquals("mchjong:plum_blossom", restoredBack.forGlass().backPreset());
    }

    @Test void builtinSticksArePublicWithoutServerPresetPack() {
        assertEquals("mchjong:end_rod", ServerVoices.publicStick("mchjong:end_rod"));
        assertEquals("mchjong:ivory", ServerVoices.publicStick("mchjong:ivory"));
        assertEquals("mchjong:red_lacquer", ServerVoices.publicStick("mchjong:red_lacquer"));
        assertEquals("mchjong:black_lacquer", ServerVoices.publicStick("mchjong:black_lacquer"));
        assertEquals("mchjong:jade", ServerVoices.publicStick("mchjong:jade"));
        assertEquals(VoicePresets.DEFAULT, ServerVoices.publicStick("local:unknown_custom"));
        assertEquals(VoicePresets.DEFAULT, ServerVoices.publicStick(null));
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

    @Test void boxAndEquipmentPreserveCustomPresetsAllowIncompleteBackChangeAndGroupBackPatterns() {
        Bootstrap.register();
        if (ForgeRegistries.ITEMS.getValue(Equipment.TILE.getRegistryName()) == null)
            ForgeRegistries.ITEMS.register(Equipment.TILE);
        if (ForgeRegistries.ITEMS.getValue(MchjongLegacy.BOX.getRegistryName()) == null)
            ForgeRegistries.ITEMS.register(MchjongLegacy.BOX);

        var blank = Equipment.blank(Equipment.Material.BONE, 1);
        var custom = Equipment.print(blank, 0, false, 1, "pack:custom_face", "pack:custom_back");
        assertEquals("pack:custom_face", Equipment.preset(custom));
        assertEquals("pack:custom_back", Equipment.backPreset(custom));
        assertNull(Equipment.parsePresetId("invalid id with spaces"));
        assertNull(Equipment.parsePresetId("a:" + "x".repeat(130)));

        // Built-in bare names normalize canonically on read and stay compact on write.
        var builtin = Equipment.print(blank, 0, false, 1, "mchjong:kanto", VoicePresets.DEFAULT);
        assertEquals("mchjong:kanto", Equipment.preset(builtin));
        assertEquals("kanto", builtin.getTagCompound().getString("MchjongPreset"));

        // Incomplete engraved set accepts back-only change, rejects face change.
        var partialBox = new ItemStack(MchjongLegacy.BOX);
        var partial = new BoxInventory(partialBox);
        partial.setStackInSlot(0, Equipment.print(blank, 0, false, 4, "kansai", VoicePresets.DEFAULT));
        assertTrue(partial.canPrint("mchjong:kansai", "mchjong:diamond"));
        assertFalse(partial.canPrint("mchjong:kanto", "mchjong:diamond"));
        assertTrue(partial.print("mchjong:kansai", "mchjong:diamond"));
        assertEquals("mchjong:diamond", Equipment.backPreset(partial.getStackInSlot(0)));

        // Same back dye color with two different back patterns reports PreparationProblem.BACK.
        var mixedBox = new ItemStack(MchjongLegacy.BOX);
        var mixed = new BoxInventory(mixedBox);
        var required = new int[84];
        for (int face = 0; face < 4; face++) {
            required[face * 2] = 4;
            mixed.setStackInSlot(face * 2,
                Equipment.dyed(Equipment.print(blank, face, false, 2, "kansai", VoicePresets.DEFAULT), 1));
            mixed.setStackInSlot(face * 2 + 1,
                Equipment.dyed(Equipment.print(blank, face, false, 2, "kansai", "mchjong:diamond"), 1));
        }
        var check = mixed.inspect(required, _ -> true);
        assertNull(check.design());
        assertTrue(check.problems().contains(PreparationProblem.BACK));

        // Subtype distinguishes back presets.
        var t1 = Equipment.print(blank, 0, false, 1, "kansai", VoicePresets.DEFAULT);
        var t2 = Equipment.print(blank, 0, false, 1, "kansai", "mchjong:diamond");
        assertNotEquals(SupplyExamples.subtype(t1), SupplyExamples.subtype(t2));
    }

    @Test void monitorSignalsAndDropdownIds() {
        assertTrue(MatchMonitor.Signal.MATCH_IN_PROGRESS.ignoresSeat());
        assertTrue(MatchMonitor.Signal.DRAWN_HAND.ignoresSeat());
        assertTrue(MatchMonitor.Signal.MATCH_END.ignoresSeat());
        assertFalse(MatchMonitor.Signal.TURN.ignoresSeat());
        assertFalse(MatchMonitor.Signal.DEALER.ignoresSeat());
        assertFalse(MatchMonitor.Signal.WIN.ignoresSeat());
        assertEquals(0, MonitorMenu.buttonId(MonitorMenu.ROW_SIGNAL, 0));
        assertEquals(18, MonitorMenu.buttonId(MonitorMenu.ROW_SEAT, 2));
        assertEquals(33, MonitorMenu.buttonId(MonitorMenu.ROW_COMPARATOR, 1));
    }
}
