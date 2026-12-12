package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.*;

/** The server and client enumerate the same built-in rules and legal red-five sets. */
record ScoredPreset(MahjongVariant variant, String translationKey, Object rules) {
    static final List<ScoredPreset> ALL = presets();

    private static List<ScoredPreset> presets() {
        var result = new ArrayList<ScoredPreset>();
        for (var calculator : HandCalculators.all()) {
            for (var preset : calculator.presets()) {
                if (preset.rules() instanceof RiichiRules base) {
                    for (var reds : RedFives.values()) {
                        if (base.preset().allows(reds)) result.add(new ScoredPreset(calculator.variant(),
                            preset.translationKey(), base.with(RiichiRuleOption.RED_FIVES, reds.ordinal())));
                    }
                } else result.add(new ScoredPreset(calculator.variant(), preset.translationKey(), stored(preset.rules())));
            }
        }
        return List.copyOf(result);
    }

    private static Object stored(Object rules) {
        return rules instanceof TaiwanRules taiwan ? TaiwanGameState.Rules.of(taiwan) : rules;
    }

    Object calculatorRules() {
        return rules instanceof TaiwanGameState.Rules saved ? saved.restore() : rules;
    }

    static int indexOf(Object rules) {
        Object value = stored(rules);
        for (int i = 0; i < ALL.size(); i++) if (ALL.get(i).rules.equals(value)) return i;
        return -1;
    }

    static int current(TableSession session) {
        return switch (session) {
            case RiichiSession s -> indexOf(s.rules());
            case SichuanSession s -> indexOf(s.rules());
            case TaiwanSession s -> indexOf(s.rules());
            case HongKongSession s -> indexOf(s.rules());
            default -> -1;
        };
    }

    static boolean select(TableSession session, UUID actor, long token, int index) {
        if (index < 0 || index >= ALL.size() || !session.lobby()
                || session.seatingStage() != RoomSeating.Stage.GATHERING) return false;
        var preset = ALL.get(index);
        if (preset.variant != session.variant() || !(preset.rules instanceof TableRules proposal)
                || index == current(session) || !session.configureRules(actor, token, proposal)) return false;
        session.configureEquipment(session.manual(), session.requiredTiles());
        return true;
    }
}
