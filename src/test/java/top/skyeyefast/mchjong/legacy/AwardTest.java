package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.engine.*;

final class AwardTest {
    private static final UUID HOST = UUID.randomUUID();
    private static final String TEXT = """
        {"en_us":"House", "zh_cn":"自订", "ja_jp":"追加", "zh_tw":"自訂"}
        """;
    private static final String DOCUMENT = """
        {"variant":"taiwan","name":%s,"awards":[{"id":"example:draw","name":%s,"description":%s,
        "when":{"type":"flags","values":["self_draw"]},"award":{"type":"tai","value":2}}]}
        """.formatted(TEXT, TEXT, TEXT);

    @AfterEach void cleanup() { LegacyAwards.stop(); }

    private static TableSession room(MahjongVariant variant) {
        var s = VariantDefinitions.createDefaultSession(UUID.randomUUID(), 42);
        s.configureWorld(WorldPolicy.DEFAULT);
        assertTrue(s.join(HOST, "Host", 0));
        if (s.variant() != variant) s = s.selectVariant(HOST, s.incarnation(), s.decision(), variant);
        s.synchronizeSeats(Map.of(HOST, 0));
        assertTrue(s.configureEquipment(false, s.requiredTiles()));
        return s;
    }

    @Test void boundedAtomicCatalog(@TempDir Path root) throws IOException {
        var file = Files.createDirectories(root.resolve("example/house")).resolve("draw.json");
        Files.writeString(file, DOCUMENT);
        LegacyAwards.reload(root);
        var valid = LegacyAwards.current();
        assertEquals(2, valid.sets().size());
        assertEquals("自訂", valid.find("example:house/draw").name().get("zh_tw"));
        for (String invalid : List.of(" ".repeat(YakuSetCodec.MAX_CHARS + 1), "{", DOCUMENT.replace("self_draw", "secret"),
                DOCUMENT.replace("example:draw", "mchjong:draw"), DOCUMENT.replace("\"tai\"", "\"han\""),
                DOCUMENT.replace("\"value\":2", "\"value\":3,\"value\":2"))) {
            Files.writeString(file, invalid);
            assertThrows(IOException.class, () -> LegacyAwards.reload(root));
            assertSame(valid, LegacyAwards.current());
        }
        Files.writeString(file, DOCUMENT);
        Files.writeString(root.resolve("example/other.json"), DOCUMENT);
        assertThrows(IOException.class, () -> LegacyAwards.reload(root));
        assertSame(valid, LegacyAwards.current());
        LegacyAwards.reload(root.resolve("missing"));
        assertSame(LegacyAwards.BUILTIN, LegacyAwards.current());
    }

    @Test void digestChoiceAndFraming() {
        var set = YakuSetCodec.parse("example:house", DOCUMENT);
        var selection = YakuSelection.of(set);
        var request = YakuSelectionRequest.of(selection);
        assertEquals(selection, request.resolve(set.variant(), id -> set));
        assertNull(request.resolve(set.variant(), id -> null));
        assertNull(request.resolve(MahjongVariant.RIICHI, id -> set));
        var other = YakuSetCodec.parse(set.id(), DOCUMENT.replace("House", "New"));
        assertNull(request.resolve(set.variant(), id -> other));
        var forged = new YakuSelectionRequest(Map.of(set.id(), new YakuSelectionRequest.Choice(YakuSetCodec.digest(set), 2)), Set.of());
        assertNull(forged.resolve(set.variant(), id -> set));
        assertNull(new YakuSelectionRequest(Map.of(), Set.of("example:fake")).resolve(set.variant(), id -> set));

        var output = new AwardNetwork.CatalogPacket();
        output.catalog = new LegacyAwards.Catalog(List.of(BuiltinYakuSets.MAHJONG_SOUL_ANCIENT, set));
        var buffer = Unpooled.buffer();
        try {
            output.toBytes(buffer);
            var input = new AwardNetwork.CatalogPacket();
            input.fromBytes(buffer.duplicate());
            assertEquals(output.catalog, input.catalog);
            buffer.writeByte(1);
            assertThrows(IllegalArgumentException.class, () -> input.fromBytes(buffer.duplicate()));
            buffer.clear().writeByte(1).writeInt(-1);
            assertThrows(IllegalArgumentException.class, () -> input.fromBytes(buffer.duplicate()));
            buffer.clear().writeZero(16385);
            assertThrows(IllegalArgumentException.class, () -> new AwardNetwork.Proposal().fromBytes(buffer.duplicate()));
        } finally { buffer.release(); }
    }

    @Test void serverOwnedSelectionSurvivesReloadTemplatesAndReplay(@TempDir Path root) throws IOException {
        var house = YakuSetCodec.parse("example:house", DOCUMENT);
        for (var set : List.of(BuiltinYakuSets.MAHJONG_SOUL_ANCIENT, house)) {
            var catalog = new LegacyAwards.Catalog(List.of(set));
            var variant = set.variant();
            var room = room(variant);
            var nativeIds = YakuSelection.nativeIds(variant);
            assertTrue(nativeIds.size() <= 64);
            var selection = YakuSelection.of(set).withNative(nativeIds.iterator().next(), false);
            if (set.awards().size() > 1) selection = selection.withCustom(set, set.awards().getFirst().id(), false);
            var rules = MatchRules.current(room).withSelection(selection);
            var proposal = new AwardNetwork.Proposal(7, room.incarnation(), room.decision(), rules);
            var packet = Unpooled.buffer();
            try {
                proposal.toBytes(packet);
                assertTrue(packet.readableBytes() < 1024);
                assertFalse(packet.toString(StandardCharsets.UTF_8).contains("description"));
                var inbound = new AwardNetwork.Proposal();
                inbound.fromBytes(packet.duplicate());
                assertEquals(proposal.request, inbound.request);
                assertFalse(inbound.apply(room, UUID.randomUUID(), catalog));
                assertFalse(inbound.apply(room, HOST, new LegacyAwards.Catalog(List.of())));
                assertFalse(inbound.apply(room(variant), HOST, catalog));
                assertTrue(inbound.apply(room, HOST, catalog));
                assertFalse(inbound.apply(room, HOST, catalog));
                packet.writeByte(1);
                assertThrows(IllegalArgumentException.class, () -> inbound.fromBytes(packet.duplicate()));
            } finally { packet.release(); }
            assertEquals(rules, MatchRules.current(room));
            assertEquals(rules, MatchRules.current(TableSessionCodec.restore(TableSessionCodec.save(room))));
            assertEquals(rules, MatchRules.of(variant, rules.calculatorRules()));
            var templates = new RuleTemplates(root, rules);
            templates.save("Draft", rules);
            assertEquals(rules, templates.list().get("Draft"));
            var header = new ReplayMatch.Header(UUID.randomUUID(), 1, 2, variant, rules.restore(), 1, false,
                List.of("A", "B", "C", "D"), List.of(), List.of(), List.of());
            var restored = ReplayCodec.decode(ReplayCodec.encode(header), ReplayMatch.Header.class);
            assertEquals(rules, MatchRules.of(variant, restored.rules()));
            var locked = room(variant);
            locked.configureWorld(new WorldPolicy(true, false, true, 5000, true, true, true, false, null));
            assertFalse(new AwardNetwork.Proposal(7, locked.incarnation(), locked.decision(), rules).apply(locked, HOST, catalog));
        }
        var three = MatchRules.of(MahjongVariant.RIICHI, RiichiPreset.TENHOU_3.config());
        assertThrows(IllegalArgumentException.class,
            () -> three.withSelection(YakuSelection.of(BuiltinYakuSets.MAHJONG_SOUL_ANCIENT)).restore());
    }

    @Test void settlementCalculatorPositionsReuseFrozenAwards() {
        var previous = room(MahjongVariant.RIICHI);
        assertTrue(previous.queueDebugRig("YAKUMAN"));
        var selection = YakuSelection.of(BuiltinYakuSets.MAHJONG_SOUL_ANCIENT);
        var rules = RiichiPreset.MAHJONG_SOUL_4.config().withYakuSelection(selection);
        var match = new RiichiSession(previous.tableId(), rules, 42L);
        var debug = new TableDebugSettings();
        debug.autoplay = debug.unattended = true;
        debug.seed = 42L;
        debug.paceMillis = 50;
        match.configureDebug(debug);
        match.configureEquipment(false, match.requiredTiles());
        match.inheritDebugRig(previous);
        assertTrue(match.startSeatedMatch(previous));
        for (int tick = 0; tick < 200 && match.pendingReplays().isEmpty(); tick++) match.tick();
        var view = TableView.of(match, HOST, null, true);
        assertTrue(view.settlement());
        var expected = CalculatorImports.fromLive(view.riichi()).getFirst();
        var codec = new Gson();
        var json = codec.toJsonTree(view).getAsJsonObject();
        var positions = json.getAsJsonArray("riichiCalculations");
        assertFalse(positions.get(0).getAsJsonObject().has("rules"));
        // Simulate three result imports sharing the one copy of the room's rules.
        positions.add(positions.get(0).deepCopy());
        positions.add(positions.get(0).deepCopy());
        var restored = codec.fromJson(json, TableView.class);
        assertEquals(3, restored.game().calculations().size());
        for (var hand : restored.game().calculations()) {
            assertEquals(rules, hand.input().rules());
            assertEquals(expected, hand.input());
        }
        assertEquals(1, codec.toJson(restored).split("\"yakuSelection\":", -1).length - 1);
        assertEquals(rules, ReplayCodec.decode(ReplayCodec.encode(match.pendingReplays().getFirst()), ReplayMatch.class).header().rules());
    }

    @Test void oldAndLargeSnapshots() {
        var room = room(MahjongVariant.RIICHI);
        var packet = new TableNetwork.Snapshot();
        packet.window = 17;
        var buffer = Unpooled.buffer();
        try {
            packet.view = TableView.of(room, HOST, null, false);
            packet.toBytes(buffer);
            assertEquals(packet.window, buffer.readInt());
            assertEquals(new Gson().toJson(packet.view), ByteBufUtils.readUTF8String(buffer));
            var additional = YakuSetCodec.parse("example:house", DOCUMENT.replace("taiwan", "riichi")
                .replace("\"tai\",\"value\":2", "\"han\",\"closed\":2,\"open\":1")
                .replace("自订", "自订".repeat(240)).replace("自訂", "自訂".repeat(240)));
            var selection = YakuSelection.of(BuiltinYakuSets.MAHJONG_SOUL_ANCIENT).withSet(additional, true);
            assertTrue(MatchRules.current(room).withSelection(selection).apply(room, HOST, room.decision()));
            packet.view = TableView.of(room, HOST, null, false);
            packet.toBytes(buffer.clear());
            assertTrue(buffer.readableBytes() > 16383);
            var received = new TableNetwork.Snapshot();
            received.fromBytes(buffer.duplicate());
            assertEquals(packet.view, received.view);
            buffer.writeByte(1);
            assertThrows(IllegalArgumentException.class, () -> received.fromBytes(buffer.duplicate()));
            var open = new CalculatorUse.Open();
            open.draft = CalculatorUse.draft(room, HOST, true);
            open.toBytes(buffer.clear());
            assertTrue(buffer.readableBytes() > 16383);
            var calculator = new CalculatorUse.Open();
            calculator.fromBytes(buffer);
            assertEquals(selection, calculator.draft.hand().rules().selection());
        } finally { buffer.release(); }
    }
}
