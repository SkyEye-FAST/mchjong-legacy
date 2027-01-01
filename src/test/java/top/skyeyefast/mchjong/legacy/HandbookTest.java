package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The generated guide of every language: what Patchouli and the built-in reader rely on without reporting a mistake. */
final class HandbookTest {
    private static final String ASSETS = "/assets/mchjong/", GUIDE = ASSETS + "patchouli_books/guide/";
    private static final Pattern LINK = Pattern.compile("\\$\\(l:([^)]+)\\)");
    private static final Set<String> BUILT_IN = Set.of("text", "crafting", "empty");

    private static com.google.gson.JsonElement read(String path) throws IOException {
        try (var in = HandbookTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path);
            return new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    private static Map<String, JsonArray> entries(String language) throws IOException {
        var entries = new HashMap<String, JsonArray>();
        for (var section : read(ASSETS + "manual/index.json").getAsJsonArray()) {
            String category = section.getAsJsonObject().get("id").getAsString();
            assertFalse(read(GUIDE + language + "/categories/" + category + ".json").getAsJsonObject().get("name").getAsString().isEmpty());
            for (var id : section.getAsJsonObject().getAsJsonArray("entries")) {
                var entry = read(GUIDE + language + "/entries/" + id.getAsString() + ".json").getAsJsonObject();
                assertEquals(category, entry.get("category").getAsString().replace("mchjong:", ""));
                assertNull(entries.put(id.getAsString(), entry.getAsJsonArray("pages")), "Listed twice: " + id);
            }
        }
        return entries;
    }

    @Test void pagesLinksAndHelpTopicsResolveInEveryLanguage() throws IOException {
        Map<String, JsonArray> english = null;
        for (String language : new String[]{"en_us", "zh_cn", "zh_tw", "ja_jp"}) {
            var entries = entries(language);
            if (english == null) english = entries;
            assertEquals(english.keySet(), entries.keySet());
            var types = new HashSet<String>();
            var targets = new HashSet<String>();
            entries.forEach((id, pages) -> {
                targets.add(id);
                for (var page : pages)
                    if (page.getAsJsonObject().has("anchor")) targets.add(id + "#" + page.getAsJsonObject().get("anchor").getAsString());
            });
            for (var entry : entries.entrySet()) {
                assertEquals(english.get(entry.getKey()).size(), entry.getValue().size(), "Page numbers differ: " + entry.getKey());
                for (var element : entry.getValue()) {
                    var page = element.getAsJsonObject();
                    String where = language + "/" + entry.getKey() + " " + page;
                    types.add(page.get("type").getAsString());
                    // Patchouli of this version shows a translation key as it is.
                    if (page.has("text")) assertFalse(page.get("text").getAsString().startsWith("manual.mchjong"), where);
                    if (page.has("tiles")) assertFalse(diagram(page).parts().isEmpty(), where);
                    if (!page.has("text")) continue;
                    for (var link = LINK.matcher(page.get("text").getAsString()); link.find(); )
                        assertTrue(link.group(1).startsWith("http") || targets.contains(link.group(1)), link.group(1) + " in " + where);
                }
            }
            for (String type : types) if (!BUILT_IN.contains(type)) template(type);
            help(language, entries);
        }
    }

    private static TileDiagram diagram(JsonObject data) {
        return TileDiagram.parse(data.get("tiles").getAsString(), data.has("face") ? data.get("face").getAsString() : null);
    }

    private static void help(String language, Map<String, JsonArray> entries) throws IOException {
        var help = read(GUIDE + language + "/help.json").getAsJsonObject();
        var pages = help.getAsJsonObject("pages");
        assertTrue(pages.size() > 400);
        for (var topic : pages.entrySet()) {
            var data = topic.getValue().getAsJsonObject();
            var entry = entries.get(data.get("entry").getAsString());
            assertNotNull(entry, topic.getKey());
            assertTrue(data.get("page").getAsInt() >= 0 && data.get("page").getAsInt() < entry.size(), topic.getKey());
            if (data.has("tiles")) assertFalse(diagram(data).parts().isEmpty(), topic.getKey());
        }
        for (var award : help.getAsJsonObject("awards").entrySet())
            assertTrue(pages.has(award.getValue().getAsString()), award.getKey());
    }

    /** Patchouli 1.12 reads whole coordinates only, and finds the classes of custom components by name. */
    private static void template(String type) throws IOException {
        assertTrue(type.startsWith("mchjong:"), type);
        var template = read(GUIDE + "en_us/templates/" + type.substring(8) + ".json").getAsJsonObject();
        for (var element : template.getAsJsonArray("components")) {
            var component = element.getAsJsonObject();
            for (String key : new String[]{"x", "y", "u", "v", "width", "height"})
                if (component.has(key)) assertTrue(component.get(key).getAsString().matches("-?\\d+"), type + " " + component);
            if (component.has("class")) assertNotNull(HandbookTest.class.getResource(
                "/" + component.get("class").getAsString().replace('.', '/') + ".class"), type);
        }
    }
}
