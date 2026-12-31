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

    static String hover(String label, String awardKey) {
        var topic = award(awardKey);
        if (topic == null) return label;
        String desc = topic.description(true);
        int breakAt = desc.indexOf("\n\n");
        String first = breakAt >= 0 ? desc.substring(0, breakAt) : desc;
        return label + "\n" + first + "\n" + I18n.format("ui.mchjong.result_explanation");
    }
}
