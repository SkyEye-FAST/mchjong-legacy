package top.skyeyefast.mchjong.legacy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.config.PresetArchives;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.YakuSet;

import static org.junit.jupiter.api.Assertions.*;

final class PresetCacheAndFilesTest {
    private static byte[] pngBytes(int width, int height) throws Exception {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static byte[] backZip(String idPath, String label, byte[] png) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("testpack/" + idPath + "/preset.toml"));
            zip.write(("name = \"" + label + "\"\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("testpack/" + idPath + "/back.png"));
            zip.write(png);
            zip.closeEntry();
        }
        return out.toByteArray();
    }

    @Test void cacheRoundTripsReverifiesHashAndSizeAndPrunesOldEntries(@TempDir Path temp) throws Exception {
        byte[] zip1 = backZip("alpha", "Alpha", pngBytes(256, 384));
        String hash1 = PresetArchives.sha256(zip1);
        byte[] zip2 = backZip("beta", "Beta", pngBytes(256, 384));
        String hash2 = PresetArchives.sha256(zip2);

        PresetCache.save(temp, Kind.BACK, hash1, zip1);
        var loaded = PresetCache.load(temp, Kind.BACK, hash1, zip1.length);
        assertNotNull(loaded);
        assertEquals(1, loaded.backs().size());

        // Size mismatch is rejected
        assertNull(PresetCache.load(temp, Kind.BACK, hash1, zip1.length + 1));

        // Corrupted bytes with matching size are rejected on hash re-verification
        Path file1 = PresetCache.entry(temp, Kind.BACK, hash1);
        byte[] corrupted = zip1.clone();
        corrupted[corrupted.length - 1] ^= 1;
        Files.write(file1, corrupted);
        assertNull(PresetCache.load(temp, Kind.BACK, hash1, zip1.length));

        // Invalid hashes cannot traverse directories
        assertNull(PresetCache.load(temp, Kind.BACK, "../evil", zip1.length));
        assertFalse(PresetCache.validHash("not-a-sha256"));

        // Saving a newer bundle for the same kind prunes the older one
        PresetCache.save(temp, Kind.BACK, hash2, zip2);
        assertFalse(Files.exists(file1));
        assertTrue(Files.exists(PresetCache.entry(temp, Kind.BACK, hash2)));
    }

    @Test void presetDownloadsInstallsFromCacheWithoutOptIn() throws Exception {
        byte[] zip = backZip("cached", "Cached", pngBytes(256, 384));
        var collection = PresetFiles.read(zip, Kind.BACK);
        var notice = new PresetNetwork.Notice(UUID.randomUUID(), zip.length, PresetArchives.sha256(zip));
        notice.kind = Kind.BACK;

        var downloads = new PresetDownloads();
        assertTrue(downloads.offer(notice));
        assertTrue(downloads.needsTransfer(notice));
        assertTrue(downloads.installCached(notice, collection));
        assertFalse(downloads.needsTransfer(notice));
        assertEquals(notice.generation, downloads.installed(Kind.BACK));
    }

    @Test void presetFilesLoadAllowsMultipleValidArchivesAndRejectsDuplicates(@TempDir Path temp) throws Exception {
        Path dir = temp.resolve(Kind.BACK.directory());
        Files.createDirectories(dir);
        byte[] png = pngBytes(256, 384);
        Files.write(dir.resolve("a.zip"), backZip("one", "One", png));
        Files.write(dir.resolve("b.zip"), backZip("two", "Two", png));

        var loaded = PresetFiles.load(temp, Kind.BACK);
        assertEquals(2, loaded.backs().size());

        Files.write(dir.resolve("c.zip"), backZip("one", "Duplicate", png));
        assertThrows(java.io.IOException.class, () -> PresetFiles.load(temp, Kind.BACK));
    }

    @Test void statisticsUiResolvesCustomNamesAndVariantPatternKeys() {
        var custom = new YakuSet.Text("Custom English", "カスタム", "自定义", "自訂");
        assertEquals("Custom English", StatisticsUi.resolveCustomName(custom, "en_us"));
        assertEquals("カスタム", StatisticsUi.resolveCustomName(custom, "ja_jp"));
        assertEquals("自定义", StatisticsUi.resolveCustomName(custom, "zh_cn"));
        assertEquals("自訂", StatisticsUi.resolveCustomName(custom, "zh_tw"));
        assertNull(StatisticsUi.resolveCustomName(null, "en_us"));

        assertEquals("yaku.mchjong.riichi", StatisticsUi.patternKey(MahjongVariant.RIICHI, "mchjong:riichi/riichi"));
        assertEquals("mcr.mchjong.fan.pure_straight", StatisticsUi.patternKey(MahjongVariant.MCR, "pure_straight"));
        assertEquals("sichuan.mchjong.fan.all_triplets", StatisticsUi.patternKey(MahjongVariant.SICHUAN, "all_triplets"));
        assertEquals("taiwan.mchjong.pattern.self_draw", StatisticsUi.patternKey(MahjongVariant.TAIWAN, "mchjong:taiwan/self_draw"));
        assertEquals("hong_kong.mchjong.pattern.full_flush",
            StatisticsUi.patternKey(top.skyeyefast.mchjong.engine.HongKongDefinition.HONG_KONG, "full_flush"));
        assertEquals("zung_jung.mchjong.pattern.mixed_flush",
            StatisticsUi.patternKey(top.skyeyefast.mchjong.engine.ZungJungDefinition.ZUNG_JUNG, "mixed_flush"));
    }

    @Test void replayCommandMergesOnlineAndOfflineProfileNames() {
        var names = ReplayCommand.profileTargetNames(
            new String[]{"Alice", "Bob", ""},
            Stream.of("Bob", "Charlie", null, "Dana"));
        assertEquals(List.of("Alice", "Bob", "Charlie", "Dana"), names);
    }
}
