package top.skyeyefast.mchjong.legacy;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.*;

/** Only the editable values cross the wire. The engine validates and rebuilds the full rules. */
record MatchRules(MahjongVariant variant, int preset, List<Integer> values) {
    MatchRules { values = List.copyOf(values); }

    static MatchRules current(TableSession session) {
        return of(session.variant(), switch (session) {
            case RiichiSession s -> s.rules();
            case SichuanSession s -> s.rules();
            case TaiwanSession s -> s.rules();
            case HongKongSession s -> s.rules();
            default -> null;
        });
    }

    static MatchRules of(MahjongVariant variant, Object rules) {
        return switch (rules) {
            case RiichiRules r -> new MatchRules(variant, r.preset().ordinal(),
                Arrays.stream(RiichiRuleOption.values()).map(r::get).toList());
            case SichuanRules r -> new MatchRules(variant, 0,
                Arrays.stream(SichuanRuleOption.values()).map(o -> o.get(r)).toList());
            case HongKongRules r -> new MatchRules(variant, 0, List.of(r.flowers() ? 1 : 0));
            case TaiwanRules r -> of(variant, TaiwanGameState.Rules.of(r));
            case TaiwanGameState.Rules r -> {
                var base = Arrays.stream(TaiwanPreset.values()).filter(p -> p.rules().getName().equals(r.name()))
                    .findFirst().orElseThrow();
                var p = r.payment();
                yield new MatchRules(variant, base.ordinal(), List.of(r.reserve().ordinal(),
                    Math.toIntExact(p.base()), Math.toIntExact(p.perTai()), p.dealerTai(), p.repeatTai()));
            }
            case null, default -> new MatchRules(variant, 0, List.of());
        };
    }

    TableRules restore() {
        if (variant == MahjongVariant.RIICHI && values.size() == RiichiRuleOption.values().length
                && preset >= 0 && preset < RiichiPreset.values().length) {
            var options = new EnumMap<RiichiRuleOption, Integer>(RiichiRuleOption.class);
            for (var o : RiichiRuleOption.values()) options.put(o, values.get(o.ordinal()));
            return new RiichiRules(RiichiPreset.values()[preset], options, YakuSelection.defaults(variant));
        }
        if (variant == MahjongVariant.SICHUAN && preset == 0 && values.size() == SichuanRuleOption.values().length) {
            var draft = SichuanPreset.SBR_2025.config();
            for (var o : SichuanRuleOption.values()) draft = o.with(draft, values.get(o.ordinal()));
            return draft;
        }
        if (variant == MahjongVariant.TAIWAN && values.size() == 5 && preset >= 0 && preset < TaiwanPreset.values().length
                && values.getFirst() >= 0 && values.getFirst() < TaiwanRules.Reserve.values().length) {
            var r = TaiwanGameState.Rules.of(TaiwanPreset.values()[preset].rules());
            var payment = new TaiwanRules.Payment(values.get(1), values.get(2), values.get(3), values.get(4));
            return new TaiwanGameState.Rules(r.name(), r.values(), r.exclusions(), r.sources(), r.flowers(), r.flowerSets(),
                r.pinfu(), r.replacements(), r.taiLimit(), TaiwanRules.Reserve.values()[values.getFirst()], payment, r.yakuSelection());
        }
        if (variant == HongKongDefinition.HONG_KONG && preset == 0 && values.size() == 1
                && (values.getFirst() == 1 || values.getFirst() == 0)) return new HongKongRules(values.getFirst() == 1);
        throw new IllegalArgumentException("Invalid match rules");
    }

    Object calculatorRules() {
        if (values.isEmpty()) return HandCalculators.get(variant).orElseThrow().presets().getFirst().rules();
        var rules = restore();
        return rules instanceof TaiwanGameState.Rules r ? r.restore() : rules;
    }

    boolean apply(TableSession session, UUID actor, long token) {
        if (session.variant() != variant || !session.lobby() || session.decision() != token
                || session.host() < 0 || session.host() != session.viewerSeat(actor)) return false;
        TableRules proposal;
        try { proposal = restore(); }
        catch (IllegalArgumentException invalid) { return false; }
        if (proposal instanceof RiichiRules r && r.players() != session.capacity()
                && session.seatingStage() != RoomSeating.Stage.GATHERING) return false;
        if (!session.configureRules(actor, token, proposal)) return false;
        session.configureEquipment(session.manual(), session.requiredTiles());
        return true;
    }
}
