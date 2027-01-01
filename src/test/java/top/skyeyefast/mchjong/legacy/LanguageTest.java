package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class LanguageTest {
    private static final Pattern ARGUMENT = Pattern.compile("%(?:(\\d+)\\$)?[sd]");

    private static Map<String, String> read(String language) throws IOException {
        var entries = new TreeMap<String, String>();
        try (var input = LanguageTest.class.getResourceAsStream("/assets/mchjong/lang/" + language + ".lang")) {
            for (String line : new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                int split = line.indexOf('=');
                if (split > 0 && !line.startsWith("#"))
                    assertNull(entries.put(line.substring(0, split), line.substring(split + 1)), language + ": " + line);
            }
        }
        return entries;
    }

    private static int arguments(String text) {
        int count = 0, next = 0;
        for (var match = ARGUMENT.matcher(text); match.find();)
            count = Math.max(count, match.group(1) != null ? Integer.parseInt(match.group(1)) : ++next);
        return count;
    }

    @Test void everyLanguageHasTheSameKeysAndArguments() throws IOException {
        var english = read("en_us");
        for (String language : List.of("ja_jp", "zh_cn", "zh_tw")) {
            var entries = read(language);
            assertEquals(english.keySet(), entries.keySet(), language);
            entries.forEach((key, text) -> assertEquals(arguments(english.get(key)), arguments(text), language + ": " + key));
        }
    }

    @Test void itemNamesAreNotTranslatedTwice() throws IOException {
        // Item.getItemStackDisplayName translates the bare key first and then looks for the result followed by ".name".
        var entries = read("en_us");
        var doubled = new TreeSet<String>();
        for (String key : entries.keySet())
            if ((key.startsWith("item.") || key.startsWith("tile.")) && entries.containsKey(key + ".name")) doubled.add(key);
        assertEquals(new TreeSet<String>(), doubled);
    }
}
