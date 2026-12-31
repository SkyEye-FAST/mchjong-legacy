package top.skyeyefast.mchjong.legacy;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.*;

/** Display snapshots retain frozen awards; client proposals carry only their switches and digests. */
record MatchRules(MahjongVariant variant, int preset, List<Integer> values, YakuSelection selection) {
    MatchRules {
        values = List.copyOf(values);
        if (variant == MahjongVariant.RIICHI || variant == MahjongVariant.TAIWAN) {
            if (selection == null) selection = YakuSelection.defaults(variant);
            else if (selection.variant() != variant) throw new IllegalArgumentException("Mismatched award variant");
        } else if (selection != null) throw new IllegalArgumentException("Unexpected award selection");
    }

    MatchRules(MahjongVariant variant, int preset, List<Integer> values) {
        this(variant, preset, values, null);
    }

    MatchRules withSelection(YakuSelection selected) {
        return new MatchRules(variant, preset, values, selected);
    }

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
                Arrays.stream(RiichiRuleOption.values()).map(r::get).toList(), r.yakuSelection());
            case SichuanRules r -> new MatchRules(variant, 0,
                Arrays.stream(SichuanRuleOption.values()).map(o -> o.get(r)).toList());
            case HongKongRules r -> new MatchRules(variant, 0, List.of(r.flowers() ? 1 : 0));
            case TaiwanRules r -> of(variant, TaiwanGameState.Rules.of(r));
            case TaiwanGameState.Rules r -> {
                var base = Arrays.stream(TaiwanPreset.values()).filter(p -> p.rules().getName().equals(r.name()))
                    .findFirst().orElseThrow();
                var p = r.payment();
                yield new MatchRules(variant, base.ordinal(), List.of(r.reserve().ordinal(),
                    Math.toIntExact(p.base()), Math.toIntExact(p.perTai()), p.dealerTai(), p.repeatTai()), r.yakuSelection());
            }
            case null, default -> new MatchRules(variant, 0, List.of());
        };
    }

    TableRules restore() {
        if (variant == MahjongVariant.RIICHI && values.size() == RiichiRuleOption.values().length
                && preset >= 0 && preset < RiichiPreset.values().length) {
            var options = new EnumMap<RiichiRuleOption, Integer>(RiichiRuleOption.class);
            for (var o : RiichiRuleOption.values()) options.put(o, values.get(o.ordinal()));
            return new RiichiRules(RiichiPreset.values()[preset], options, selection);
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
                r.pinfu(), r.replacements(), r.taiLimit(), TaiwanRules.Reserve.values()[values.getFirst()], payment, selection);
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
        return apply(session, actor, token, _ -> true);
    }

    boolean apply(TableSession session, UUID actor, long token, java.util.function.Predicate<TableRules> allowed) {
        if (session.variant() != variant || !session.lobby() || session.decision() != token
                || session.host() < 0 || session.host() != session.viewerSeat(actor)) return false;
        TableRules proposal;
        try { proposal = restore(); }
        catch (IllegalArgumentException invalid) { return false; }
        if (proposal instanceof RiichiRules r && r.players() != session.capacity()
                && session.seatingStage() != RoomSeating.Stage.GATHERING) return false;
        if (!allowed.test(proposal)) return false;
        if (!session.configureRules(actor, token, proposal)) return false;
        session.configureEquipment(session.manual(), session.requiredTiles());
        return true;
    }
}
