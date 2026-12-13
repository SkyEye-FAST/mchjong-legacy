package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.engine.*;

final class RuleTemplatesTest {
    @TempDir Path directory;

    @Test void restoreNamedRulesAcrossVariants() throws IOException {
        var drafts = List.of(
            MatchRules.of(MahjongVariant.RIICHI, RiichiPreset.JPML_A.config().with(RiichiRuleOption.STARTING_POINTS, 33000)),
            MatchRules.of(MahjongVariant.SICHUAN, SichuanRuleOption.MATCH_HANDS.with(SichuanPreset.TFMJ_2024.config(), 13)),
            MatchRules.of(HongKongDefinition.HONG_KONG, new HongKongRules(false)),
            new MatchRules(MahjongVariant.TAIWAN, 0, List.of(1, 50, 20, 1, 2)));
        for (var draft : drafts) new RuleTemplates(directory, draft).save("  测试  ", draft);
        for (var draft : drafts) {
            var store = new RuleTemplates(directory, draft);
            assertEquals(draft, store.list().get("测试"), draft.variant().key());
            store.delete("测试");
            assertTrue(store.list().isEmpty());
        }
    }

    @Test void limitAllowsOverwriteAndBrokenFilesSurvive() throws IOException {
        var draft = MatchRules.of(MahjongVariant.RIICHI, RiichiPreset.TENHOU_3.config());
        var store = new RuleTemplates(directory, draft);
        for (int i = 0; i < 24; i++) store.save("Entry " + i, draft);
        assertThrows(IOException.class, () -> store.save("Extra", draft));
        var four = MatchRules.of(MahjongVariant.RIICHI, RiichiPreset.TENHOU_4.config());
        store.save("Entry 0", four);
        assertEquals(four, store.list().get("Entry 0"));
        var file = directory.resolve("riichi.json");
        Files.writeString(file, "{broken");
        assertThrows(IOException.class, () -> store.save("Other", draft));
        assertThrows(IOException.class, () -> store.delete("Entry 0"));
        assertEquals("{broken", Files.readString(file));
    }
}
