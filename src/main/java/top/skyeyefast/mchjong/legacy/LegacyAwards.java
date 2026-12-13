package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import org.apache.logging.log4j.LogManager;
import top.skyeyefast.mchjong.engine.*;

/** Per-world replacement for modern award data packs. Only future proposals see a reload. */
final class LegacyAwards {
    static final Catalog BUILTIN = new Catalog(List.of(BuiltinYakuSets.MAHJONG_SOUL_ANCIENT));
    private static Catalog current = BUILTIN;
    private static final Map<EntityPlayerMP, Catalog> SENT = new WeakHashMap<>();

    private LegacyAwards() {}

    record Catalog(List<YakuSet> sets) {
        Catalog {
            sets = List.copyOf(sets);
            if (sets.size() > YakuSelection.MAX_SETS) throw new IllegalArgumentException("Too many award sets");
            var ids = new HashSet<String>();
            var awards = new HashSet<String>();
            int chars = 0, bytes = 0;
            for (var set : sets) {
                if (!ids.add(set.id())) throw new IllegalArgumentException("Duplicate award set " + set.id());
                for (var award : set.awards()) if (!awards.add(award.id()))
                    throw new IllegalArgumentException("Duplicate award " + award.id());
                var definition = YakuSetCodec.encode(set);
                chars += definition.length();
                bytes += definition.getBytes(StandardCharsets.UTF_8).length;
            }
            if (chars > YakuSelection.MAX_DEFINITION_CHARS || bytes > YakuSelection.MAX_DEFINITION_BYTES)
                throw new IllegalArgumentException("Award catalog exceeds limit");
        }

        YakuSet find(String id) {
            return sets.stream().filter(s -> s.id().equals(id)).findFirst().orElse(null);
        }

        boolean offers(YakuSelection selection) {
            return selection == null || selection.sets().stream().allMatch(s -> s.equals(find(s.id())));
        }
    }

    static void start(MinecraftServer server) {
        stop();
        try { reload(server); }
        catch (IOException error) {
            LogManager.getLogger("mchjong").warn("Using only built-in award sets", error);
        }
    }

    static void stop() {
        current = BUILTIN;
        SENT.clear();
    }

    static void reload(MinecraftServer server) throws IOException {
        var world = server.getWorld(0).getSaveHandler().getWorldDirectory().toPath();
        try { reload(world.resolve("config/mchjong/yaku_sets")); }
        catch (IOException error) {
            LogManager.getLogger("mchjong").error("Failed to reload award sets; retaining previous catalog", error);
            throw error;
        }
    }

    static void reload(Path directory) throws IOException {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
            current = BUILTIN;
            return;
        }
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Expected an award set directory");
        var sets = new ArrayList<>(BUILTIN.sets());
        try (var files = Files.walk(directory, 9)) {
            // Bound traversal as well as the number of accepted definitions. Never follow links.
            var entries = files.limit(513).sorted().toList();
            if (entries.size() > 512) throw new IOException("Too many entries in award directory");
            for (var file : entries) {
                var path = directory.relativize(file);
                if (Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS)) {
                    if (path.getNameCount() >= 9) throw new IOException("Award directory tree is too deep");
                    continue;
                }
                if (!file.getFileName().toString().endsWith(".json")
                        || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                if (path.getNameCount() < 2) throw new IOException("Missing award namespace: " + path);
                String name = path.subpath(1, path.getNameCount()).toString().replace('\\', '/');
                String id = path.getName(0) + ":" + name.substring(0, name.length() - 5);
                try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    char[] data = new char[YakuSetCodec.MAX_CHARS + 1];
                    int length = 0, read;
                    while (length < data.length && (read = reader.read(data, length, data.length - length)) != -1)
                        length += read;
                    sets.add(YakuSetCodec.parse(id, new String(data, 0, length)));
                    if (sets.size() > YakuSelection.MAX_SETS) throw new IOException("Too many award sets");
                } catch (MahjongVariant.UnknownName missing) {
                    // A pack can also contain sets for variants not installed on this server.
                } catch (RuntimeException invalid) {
                    throw new IOException("Invalid award set " + path, invalid);
                }
            }
            current = new Catalog(sets);
        } catch (UncheckedIOException error) {
            throw error.getCause();
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid award catalog", invalid);
        }
    }

    static Catalog current() { return current; }

    static void sendIfChanged(EntityPlayerMP player) {
        if (SENT.get(player) == current) return;
        AwardNetwork.send(player, current);
        SENT.put(player, current);
    }
}
