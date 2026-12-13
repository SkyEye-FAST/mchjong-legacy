package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.Map;
import top.skyeyefast.mchjong.engine.*;

/** A recipient's calculator position, including the room's confirmed rules. */
record LiveHand(MatchRules rules, List<Integer> concealed, List<Meld> melds,
                Integer winningTile, List<Integer> dora, List<Integer> ura, List<Integer> flowers, List<Integer> norths,
                Map<String, String> situation, List<Integer> seen) {
    static List<LiveHand> current(CalculatorInput input) {
        return input == null ? List.of() : positions(List.of(input));
    }

    static List<LiveHand> positions(List<CalculatorInput> inputs) {
        return inputs.stream().map(LiveHand::of).toList();
    }

    private static LiveHand of(CalculatorInput input) {
        return new LiveHand(MatchRules.of(input.variant(), input.rules()), input.concealed(), input.melds(), input.winningTile(),
            input.doraIndicators(), input.uraIndicators(), input.flowers(), input.norths(), input.situation(), input.seen());
    }

    LiveHand withRules(MatchRules value) {
        return new LiveHand(value, concealed, melds, winningTile, dora, ura, flowers, norths, situation, seen);
    }

    CalculatorInput input() {
        return new CalculatorInput(rules.variant(), rules.calculatorRules(), concealed, melds, winningTile,
            dora, ura, flowers, norths, situation, seen);
    }
}
