package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.CalculatorField;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.Tile;

final class CalculatorDraftTest {
    private static CalculatorField field(CalculatorDraft draft, String id) {
        return draft.setup.fields().stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow();
    }

    private static CalculatorDraft draft(MahjongVariant variant) {
        var calculator = HandCalculators.get(variant).orElseThrow();
        return new CalculatorDraft(calculator, CalculatorDraft.presets(calculator).getFirst().rules());
    }

    private static CalculatorDraft riichi() {
        return new CalculatorDraft(HandCalculators.get(MahjongVariant.RIICHI).orElseThrow(), RiichiPreset.TENHOU_4.config());
    }

    @Test void circumstancesComeBackWhenTheyApplyAgain() {
        var draft = riichi();
        draft.set(field(draft, "discarder"), "west");
        draft.set(field(draft, "riichi"), "riichi");
        draft.toggle(field(draft, "ippatsu"));
        assertTrue(Boolean.parseBoolean(draft.value(field(draft, "ippatsu"))));

        draft.set(field(draft, "method"), "self_draw");
        assertFalse(draft.applicable(field(draft, "discarder")));
        draft.toggle(field(draft, "first_turn_draw"));
        assertFalse(draft.applicable(field(draft, "ippatsu")));
        assertFalse(Boolean.parseBoolean(draft.value(field(draft, "ippatsu"))));

        draft.toggle(field(draft, "first_turn_draw"));
        assertTrue(Boolean.parseBoolean(draft.value(field(draft, "ippatsu"))));
        draft.set(field(draft, "method"), "discard");
        assertEquals("west", draft.value(field(draft, "discarder")));
    }

    @Test void circumstancesSurviveAnotherVariantAndASnapshot() {
        var draft = riichi();
        draft.set(field(draft, "riichi"), "double_riichi");
        draft.set(field(draft, "honba"), "3");
        var riichiRules = draft.rules();
        var sichuan = HandCalculators.get(MahjongVariant.SICHUAN).orElseThrow();
        draft.switchTo(sichuan, CalculatorDraft.presets(sichuan).getFirst().rules(), true);
        draft = CalculatorDraft.fromSnapshot(draft.snapshot(null, null));
        draft.switchTo(HandCalculators.get(MahjongVariant.RIICHI).orElseThrow(), riichiRules, true);
        assertEquals("double_riichi", draft.value(field(draft, "riichi")));
        assertEquals("3", draft.value(field(draft, "honba")));
    }

    @Test void clearingTakesTheTilesOnly() {
        var input = new CalculatorInput(MahjongVariant.RIICHI, RiichiPreset.TENHOU_4.config(), List.of(Tile.id(0, 0, false)),
            List.of(), null, List.of(), List.of(), List.of(), List.of(),
            Map.of("superseded_open_kan", "layout", "honba", "0"), List.of());
        var draft = CalculatorDraft.fromInput(input);
        assertTrue(draft.step(field(draft, "honba"), 1));
        draft.clear();
        assertTrue(draft.hand.isEmpty());
        assertEquals("layout", draft.input().situation().get("superseded_open_kan"));
        assertEquals("1", draft.input().situation().get("honba"));
    }

    @Test void onlyOptionsThatKeepTheFieldApplicableAreOffered() {
        var draft = draft(MahjongVariant.MCR);
        var kong = field(draft, "kong_win");
        draft.set(field(draft, "method"), "self_draw");
        var offered = draft.choiceOptions(kong).stream().filter(option -> draft.isChoiceApplicable(kong, option)).toList();
        draft.set(field(draft, "method"), "discard");
        var others = draft.choiceOptions(kong).stream().filter(option -> draft.isChoiceApplicable(kong, option)).toList();
        assertTrue(offered.contains("none") && others.contains("none"));
        assertFalse(offered.equals(others), offered + " " + others);
    }

    @Test void aPresetIsRecognizedAgain() {
        for (var calculator : HandCalculators.all()) {
            // A table hands over its own copy of the rules, not the calculator's preset.
            for (var preset : calculator.presets()) {
                var draft = CalculatorDraft.fromSnapshot(new CalculatorDraft(calculator, preset.rules()).snapshot(null, null));
                assertEquals(1, draft.presets().stream().filter(p -> p.rules().equals(draft.rules())).count(), preset.toString());
            }
        }
    }

    @Test void theOwnSeatIsNeverTheDiscarder() {
        var draft = riichi();
        for (String seat : CalculatorDraft.WINDS) {
            draft.set(field(draft, "seat_wind"), seat);
            var options = draft.choiceOptions(field(draft, "discarder"));
            assertEquals(3, options.size());
            assertFalse(options.contains(seat));
        }
    }

    @Test void paletteHoldsOnlyTheFacesOfTheRules() {
        assertEquals(4, riichi().palette.size());
        assertTrue(riichi().hasRed());
        assertTrue(Tile.red(riichi().palette.getFirst().get(9)));

        var sichuan = draft(MahjongVariant.SICHUAN);
        assertEquals(3, sichuan.palette.size());
        assertFalse(sichuan.hasRed());

        var sanma = new CalculatorDraft(HandCalculators.get(MahjongVariant.RIICHI).orElseThrow(), RiichiPreset.TENHOU_3.config());
        assertEquals(Tile.ABSENT, sanma.palette.getFirst().get(1));
        assertEquals(10, sanma.palette.getFirst().size());
    }

    @Test void aMeldTakesTheRedFiveWhenTheOthersAreGone() {
        var draft = riichi();
        int five = Tile.id(4, 0, false);
        for (int i = 0; i < 2; i++) draft.add(draft.selection(five));
        draft.target = CalculatorDraft.Target.TRIPLET;
        assertTrue(draft.selection(five).isEmpty());
        draft.remove(draft.hand.getFirst());
        draft.target = CalculatorDraft.Target.TRIPLET;
        var meld = draft.selection(five);
        assertEquals(3, meld.size());
        assertEquals(1, meld.stream().filter(Tile::red).count());
        draft.add(meld);
        assertEquals(1, draft.melds.size());
        assertEquals(CalculatorDraft.Target.HAND, draft.target);
    }

    @Test void fewChecksFlowAndManyShareColumns() {
        var few = CheckFlow.layout(new int[]{40, 40, 40}, 100);
        assertEquals(2, few.lines());
        assertEquals(48, few.items().get(1).x());
        assertEquals(new CheckFlow.Placement(1, 0, 40), few.items().get(2));

        var many = CheckFlow.layout(new int[]{40, 40, 40, 40, 40, 40, 90, 40}, 200);
        assertEquals(4, many.items().stream().filter(item -> item.line() == 0).count());
        assertEquals(new CheckFlow.Placement(1, 104, 90), many.items().get(6));
        assertEquals(3, many.lines());
        for (var item : many.items()) assertTrue(item.x() + item.width() <= 200);
        assertEquals(0, CheckFlow.layout(new int[0], 100).lines());
    }
}
