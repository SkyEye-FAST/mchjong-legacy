package top.skyeyefast.mchjong.legacy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.replay.ReplayStore;

/** Uses the main client's template format, with one file per variant. */
final class RuleTemplates {
    static final int MAX_TEMPLATES = 24, MAX_NAME = 32;
    private static final Gson JSON = new GsonBuilder().serializeNulls().setPrettyPrinting().create();
    private final Path file;
    private final MahjongVariant variant;
    private final Class<? extends TableRules> type;

    RuleTemplates(Path directory, MatchRules rules) {
        variant = rules.variant();
        type = rules.restore().getClass();
        file = directory.resolve(variant.key() + ".json");
    }

    private JsonObject read(boolean strict) throws IOException {
        if (Files.notExists(file)) return new JsonObject();
        if (!Files.isRegularFile(file)) throw new IOException("Rule templates path is not a regular file");
        try {
            var parsed = JsonParser.parseString(Files.readString(file));
            if (!parsed.isJsonObject()) throw new IOException("Invalid template root");
            var entriesElement = parsed.getAsJsonObject().get("templates");
            if (entriesElement == null || !entriesElement.isJsonObject()) throw new IOException("Invalid template list");
            var entries = entriesElement.getAsJsonObject();
            var result = new JsonObject();
            for (var entry : entries.entrySet()) {
                String name = entry.getKey().trim();
                if (name.isEmpty() || name.length() > MAX_NAME || !entry.getValue().isJsonObject()) {
                    if (strict) throw new IOException("Invalid template entry");
                    continue;
                }
                if (result.has(name)) {
                    if (strict) throw new IOException("Duplicate template entry");
                    continue;
                }
                if (result.size() >= MAX_TEMPLATES) {
                    if (strict) throw new IOException("Template limit exceeded");
                    continue;
                }
                result.add(name, entry.getValue());
            }
            return result;
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid rules file", invalid);
        }
    }

    Map<String, MatchRules> list() throws IOException {
        var result = new LinkedHashMap<String, MatchRules>();
        for (var entry : read(false).entrySet()) {
            MatchRules candidate = null;
            try {
                // Validate compact JSON, not the potentially much larger indented representation.
                var rules = StrictJson.decode(entry.getValue().toString(), type, 262144);
                var compact = MatchRules.of(variant, rules);
                // A template keeps frozen awards. Recheck catalog membership when it is applied.
                if (rules.equals(compact.restore())) candidate = compact;
            } catch (RuntimeException invalid) {
                // Keep the name visible so an unreadable entry can still be removed.
            }
            result.put(entry.getKey(), candidate);
        }
        return result;
    }

    void save(String name, MatchRules rules) throws IOException {
        name = name.trim();
        if (name.isEmpty() || name.length() > MAX_NAME || rules.variant() != variant)
            throw new IllegalArgumentException("Invalid rule template");
        var entries = read(true);
        if (!entries.has(name) && entries.size() >= MAX_TEMPLATES) throw new IOException("Template limit reached");
        entries.add(name, JSON.toJsonTree(rules.restore()));
        write(entries);
    }

    void delete(String name) throws IOException {
        var entries = read(true);
        if (entries.remove(name) != null) write(entries);
    }

    private void write(JsonObject entries) throws IOException {
        var root = new JsonObject();
        root.add("templates", entries);
        ReplayStore.atomicWrite(file, JSON.toJson(root).getBytes(StandardCharsets.UTF_8));
    }
}
