package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import top.skyeyefast.mchjong.config.PresetArchives;
import top.skyeyefast.mchjong.config.PresetArchives.Collection;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;

/** Content-addressed disk cache for server-published preset bundles under cache/mchjong/server-presets. */
final class PresetCache {
    private PresetCache() {}

    static Path directory(Path gameDir) {
        return gameDir.resolve("cache/mchjong/server-presets");
    }

    static String prefix(Kind kind) {
        return kind.name().toLowerCase(Locale.ROOT) + "-";
    }

    static boolean validHash(String hash) {
        return hash != null && hash.matches("[0-9a-f]{64}");
    }

    static Path entry(Path cacheDir, Kind kind, String hash) {
        if (!validHash(hash)) throw new IllegalArgumentException("Invalid preset hash");
        return cacheDir.resolve(prefix(kind) + hash + ".bin");
    }

    /** Re-verifies exact file size, SHA-256 hash, and archive contents before returning cached presets. */
    static Collection load(Path cacheDir, Kind kind, String hash, int expectedSize) {
        if (!validHash(hash) || expectedSize < 1 || expectedSize > PresetArchives.MAX_ARCHIVE_BYTES) return null;
        Path file = entry(cacheDir, kind, hash);
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) != expectedSize) return null;
            byte[] bytes;
            try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                bytes = in.readNBytes(expectedSize + 1);
            }
            if (bytes.length != expectedSize || !hash.equals(PresetArchives.sha256(bytes))) return null;
            return PresetFiles.read(bytes, kind);
        } catch (IOException | RuntimeException failure) {
            return null;
        }
    }

    static void save(Path cacheDir, Kind kind, String hash, byte[] bundle) throws IOException {
        if (!validHash(hash) || bundle == null || bundle.length < 1 || bundle.length > PresetArchives.MAX_ARCHIVE_BYTES)
            throw new IOException("Invalid preset bundle for caching");
        if (!hash.equals(PresetArchives.sha256(bundle)))
            throw new IOException("Mismatched preset hash for caching");
        Files.createDirectories(cacheDir);
        String pfx = prefix(kind);
        Path target = cacheDir.resolve(pfx + hash + ".bin");
        Path temp = Files.createTempFile(cacheDir, pfx, ".tmp");
        try {
            Files.write(temp, bundle);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        try (var stream = Files.newDirectoryStream(cacheDir, pfx + "*.bin")) {
            for (Path file : stream) {
                if (!file.equals(target) && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                    Files.deleteIfExists(file);
            }
        }
    }
}
