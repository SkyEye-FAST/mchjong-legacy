package top.skyeyefast.mchjong.legacy;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;

/** Loads rule explanations and manual destinations generated from the shared handbook. */
final class RuleHelp {
    private static final Gson GSON = new Gson();
    private static final Pattern MACRO = Pattern.compile("\\$\\([^)]*\\)");
    private static final class Index {
        Map<String, TopicData> pages = Map.of();
        Map<String, String> awards = Map.of();
    }
    private static final class TopicData {
        String entry, anchor, text, face;
        List<String> tiles;
    }

    record Topic(String entry, String anchor, String text, List<String> tiles, String face) {
        String description(boolean award) {
            String value = text == null ? "" : text;
            if (award && value.startsWith("$(bold)") && value.contains("$(br2)"))
                value = value.substring(value.indexOf("$(br2)") + 6);
            return plain(value);
        }

        String manualTarget() {
            return anchor == null || anchor.isEmpty() ? entry : entry + "#" + anchor;
        }
    }

    private static String loadedLanguage;
    private static Map<String, Topic> pages = Map.of();
    private static Map<String, Topic> awards = Map.of();

    private RuleHelp() {}

    static void ensureLoaded() {
        var mc = Minecraft.getMinecraft();
        if (mc == null || mc.gameSettings == null) return;
        String lang = mc.gameSettings.language == null ? "en_us" : mc.gameSettings.language;
        if (lang.equals(loadedLanguage)) return;
        loadedLanguage = lang;
        Index index = read(lang);
        if (index == null && !"en_us".equals(lang)) index = read("en_us");
        if (index == null) {
            pages = Map.of();
            awards = Map.of();
            return;
        }
        var nextPages = new java.util.HashMap<String, Topic>();
        if (index.pages != null) {
            index.pages.forEach((key, data) -> {
                if (data != null && data.entry != null)
                    nextPages.put(key, new Topic(data.entry, data.anchor, data.text,
                        data.tiles == null ? List.of() : List.copyOf(data.tiles), data.face));
            });
        }
        var nextAwards = new java.util.HashMap<String, Topic>();
        if (index.awards != null) {
            index.awards.forEach((awardKey, pageKey) -> {
                var topic = nextPages.get(pageKey);
                if (topic != null) nextAwards.put(awardKey, topic);
            });
        }
        pages = Map.copyOf(nextPages);
        awards = Map.copyOf(nextAwards);
    }

    private static Index read(String lang) {
        var location = new ResourceLocation(MchjongLegacy.ID, "patchouli_books/guide/" + lang + "/help.json");
        try (var resource = Minecraft.getMinecraft().getResourceManager().getResource(location);
             var reader = new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8)) {
            return GSON.fromJson(reader, Index.class);
        } catch (IOException missing) {
            if ("en_us".equals(lang)) LogManager.getLogger("mchjong").warn("Cannot read rule help index {}", location, missing);
            return null;
        }
    }

    static String plain(String text) {
        if (text == null) return "";
        String value = text.replace("$(br2)", "\n\n").replace("$(br)", "\n").replace("$(li)", "\n");
        return MACRO.matcher(value).replaceAll("").trim();
    }

    static Topic award(String awardKey) {
        if (awardKey == null || awardKey.isEmpty()) return null;
        ensureLoaded();
        return awards.get(awardKey);
    }

    static Topic page(String textKey) {
        if (textKey == null || textKey.isEmpty()) return null;
        ensureLoaded();
        return pages.get(textKey);
    }

    static String pageDescription(String target) {
        var topic = page(target);
        return topic == null ? "" : topic.description(false);
    }

    static String target(top.skyeyefast.mchjong.engine.RiichiRuleOption option) {
        return switch (option) {
            case STARTING_POINTS, RETURN_POINTS, UMA_1, UMA_2, UMA_3, UMA_4 -> "manual.mchjong.entry.riichi_presets.scores";
            case TARGET_POINTS, AGARI_YAME, EXTENSION, BANKRUPTCY, TRIPLE_RON_DRAW -> "manual.mchjong.entry.riichi_presets.online";
            case HEAD_BUMP, AWARD_FINAL_DEPOSITS -> "manual.mchjong.entry.riichi_presets.competition";
            case ABORTIVE_DRAWS -> "manual.mchjong.entry.riichi_draws.aborts";
            case SUUKANTSU_PAO, WHOLE_HAND_PAO, PAO_RON_HONBA_BY_DISCARDER, PAO_TSUMO_HONBA_SHARED -> "manual.mchjong.entry.riichi_presets.pao";
            case KUITAN -> "manual.mchjong.entry.riichi_calls.kuitan";
            case IPPATSU -> "manual.mchjong.entry.riichi_yaku.ippatsu";
            case RENHOU_MANGAN -> "manual.mchjong.entry.riichi_yaku.renhou";
            case NAGASHI_MANGAN, NAGASHI_ALLOWS_CALLS -> "manual.mchjong.entry.riichi_yaku.nagashi_mangan";
            case DOUBLE_YAKUMAN, COMPOUND_YAKUMAN -> "manual.mchjong.entry.riichi_yakuman.intro";
            case MIN_HAN, IPPATSU_COUNTS_TOWARD_MINIMUM -> "manual.mchjong.entry.riichi_winning.requirement";
            case MATCH_LENGTH -> "manual.mchjong.entry.riichi_rounds.rounds";
            case FORMAL_TENPAI_IGNORES_MELDS -> "manual.mchjong.entry.riichi_draws.tenpai";
            case URA_DORA, KAN_DORA, RED_FIVES -> "manual.mchjong.entry.riichi_dora.dora";
            case KAZOE_YAKUMAN, KIRIAGE_MANGAN -> "manual.mchjong.entry.riichi_points.limits";
            case DOUBLE_WIND_PAIR_FU -> "manual.mchjong.entry.riichi_points.fu";
            case ROB_CONCEALED_KAN, DELAYED_OPEN_KAN_DORA, REPLACEMENT_CAPACITY -> "manual.mchjong.entry.riichi_kans.after";
            case RIICHI_KAN_KEEPS_MELDS, RIICHI_KAN_KEEPS_YAKU -> "manual.mchjong.entry.riichi_riichi.after";
            case MIN_RIICHI_WALL, NEEDS_RIICHI_DEPOSIT -> "manual.mchjong.entry.riichi_riichi.riichi";
            case DRAWS_CLEAR_FURITEN, CALLS_CLEAR_FURITEN, YAKULESS_FURITEN -> "manual.mchjong.entry.riichi_furiten.clear";
            case ROB_NORTH_WITHOUT_KOKUSHI -> "manual.mchjong.entry.riichi_sanma.north";
            case WASHIZU_HANCHAN -> "manual.mchjong.entry.riichi_washizu.series";
            case WASHIZU_CHALLENGER_STAKE, WASHIZU_DEFENDER_STAKE -> "manual.mchjong.entry.riichi_washizu.stakes";
            default -> "manual.mchjong.entry.riichi_presets.floating";
        };
    }

    static String target(top.skyeyefast.mchjong.engine.SichuanRuleOption option) {
        return switch (option) {
            case FAN_CAP, SELF_DRAW_BONUS -> "manual.mchjong.entry.sichuan_fan.base";
            case MATCH_HANDS -> "manual.mchjong.entry.sichuan_dealer.dealer";
            case SELECT_FIRST_DISCARD -> "manual.mchjong.entry.sichuan_void.void";
            case CONCEALED_KONG_PAYMENT, DISCARD_KONG_PAYMENT, ADDED_KONG_PAYMENT -> "manual.mchjong.entry.sichuan_kongs.kongs";
            case TRANSFER_KONG_ON_SHOOT -> "manual.mchjong.entry.sichuan_kongs.shooting";
            case SEPARATE_KONG_FAN -> "manual.mchjong.entry.sichuan_fan.root";
            case ADDED_KONG_AFTER_KONG_IS_SHOOT -> "manual.mchjong.entry.sichuan_fan.shoot_after_kong";
            case EAST_WEST_LONG_WALL -> "manual.mchjong.entry.sichuan_presets.differences";
            case REFUND_KONG_WHEN_NOT_READY -> "manual.mchjong.entry.sichuan_draws.draws";
            case ACTIVE_FLOWER_PIG_PENALTY -> "manual.mchjong.entry.sichuan_draws.flower_pig";
        };
    }

    static String hover(String label, String awardKey) {
        var topic = award(awardKey);
        if (topic == null) return label;
        String desc = topic.description(true);
        int breakAt = desc.indexOf("\n\n");
        String first = breakAt >= 0 ? desc.substring(0, breakAt) : desc;
        return label + "\n" + first + "\n" + I18n.format("ui.mchjong.result_explanation");
    }
}
