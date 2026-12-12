package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.Map;
import top.skyeyefast.mchjong.engine.*;

/** A recipient's calculator position. Scored tables in Legacy use built-in presets. */
record LiveHand(String profileId, int tileSet, List<Integer> concealed, List<Meld> melds,
                Integer winningTile, List<Integer> dora, List<Integer> flowers, List<Integer> norths,
                Map<String, String> situation, List<Integer> seen) {
    static Object rules(FreePlayProfile profile, int tileSet) {
        var rules = profile.tileSets().get(tileSet).rules();
        if (rules instanceof TaiwanGameState.Rules saved) return saved.restore();
        if (rules != null) return rules;
        return profile.variant() == MahjongVariant.MCR ? HandCalculator.FixedRules.MCR : HandCalculator.FixedRules.ZUNG_JUNG;
    }

    static LiveHand of(CalculatorInput input) {
        if (input == null) return null;
        Object rules = input.rules() instanceof TaiwanRules taiwan ? TaiwanGameState.Rules.of(taiwan) : input.rules();
        for (var profile : VariantDefinitions.freePlayProfiles()) {
            if (profile.variant() != input.variant()) continue;
            for (int i = 0; i < profile.tileSets().size(); i++) {
                var saved = profile.tileSets().get(i).rules();
                if (!rules.equals(saved == null ? rules(profile, i) : saved)) continue;
                return new LiveHand(profile.id(), i, input.concealed(), input.melds(), input.winningTile(),
                    input.doraIndicators(), input.flowers(), input.norths(), input.situation(), input.seen());
            }
        }
        return null;
    }

    CalculatorInput input() {
        var profile = VariantDefinitions.freePlayProfile(profileId).orElseThrow();
        return new CalculatorInput(profile.variant(), rules(profile, tileSet), concealed, melds, winningTile, dora, List.of(), flowers, norths,
            situation, seen);
    }
}
