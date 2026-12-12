package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.Map;
import top.skyeyefast.mchjong.engine.*;

/** A recipient's calculator position. Scored tables in Legacy use built-in presets. */
record LiveHand(int preset, List<Integer> concealed, List<Meld> melds,
                Integer winningTile, List<Integer> dora, List<Integer> ura, List<Integer> flowers, List<Integer> norths,
                Map<String, String> situation, List<Integer> seen) {
    static List<LiveHand> current(CalculatorInput input) {
        return input == null ? List.of() : positions(List.of(input));
    }

    static List<LiveHand> positions(List<CalculatorInput> inputs) {
        return inputs.stream().map(LiveHand::of).filter(java.util.Objects::nonNull).toList();
    }

    private static LiveHand of(CalculatorInput input) {
        int preset = ScoredPreset.indexOf(input.rules());
        if (preset < 0) return null;
        return new LiveHand(preset, input.concealed(), input.melds(), input.winningTile(),
            input.doraIndicators(), input.uraIndicators(), input.flowers(), input.norths(), input.situation(), input.seen());
    }

    CalculatorInput input() {
        var selected = ScoredPreset.ALL.get(preset);
        return new CalculatorInput(selected.variant(), selected.calculatorRules(), concealed, melds, winningTile,
            dora, ura, flowers, norths, situation, seen);
    }
}
