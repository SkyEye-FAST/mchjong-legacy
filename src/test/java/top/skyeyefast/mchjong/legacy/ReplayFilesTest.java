package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;
import static top.skyeyefast.mchjong.engine.ReplayMatch.CompletionFilter.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.replay.ReplayStore;

final class ReplayFilesTest {
    @Test void localArchive(@TempDir Path game) throws IOException {
        Path dir = ReplayFiles.directory(game);
        assertTrue(ReplayFiles.scan(dir).files().isEmpty());
        var match = firstHand(MahjongVariant.RIICHI);
        var nativeFile = ReplayFiles.export(dir, match, false);
        var tenhouFile = ReplayFiles.export(dir, match, true);
        assertEquals(match, ReplayFiles.received(Files.readString(nativeFile)));
        assertTrue(Files.readString(tenhouFile).contains("\"ver\":\"2.3\""));
        Files.writeString(dir.resolve("broken.json"), "{");
        Files.writeString(dir.resolve("ignored.txt"), "not a replay");
        try (var out = Files.newByteChannel(dir.resolve("oversized.json"), java.nio.file.StandardOpenOption.CREATE_NEW,
                java.nio.file.StandardOpenOption.WRITE)) {
            out.position(ReplayStore.MAX_BYTES).write(java.nio.ByteBuffer.wrap(new byte[] {1}));
        }
        var catalog = ReplayFiles.scan(dir);
        assertEquals(3, catalog.skipped());
        assertEquals(1, catalog.files().size());
        var entry = catalog.files().getFirst();
        assertEquals(match, ReplayFiles.open(entry));
        assertEquals(1, catalog.page(0, " hOsT ", false, "riichi", ONGOING).entries().size());
        assertEquals(1, catalog.page(0, match.id().toString().substring(0, 12), true, "", ALL).entries().size());
        assertTrue(catalog.page(0, "", true, "mcr", ALL).entries().isEmpty());
        assertTrue(catalog.page(0, "", true, "", FINISHED).entries().isEmpty());
        Files.writeString(nativeFile, "null");
        assertThrows(IOException.class, () -> ReplayFiles.open(entry));
    }

    @Test void localPages(@TempDir Path dir) throws IOException {
        var match = firstHand(MahjongVariant.MCR);
        var file = ReplayFiles.export(dir, match, false);
        for (int i = 0; i < 12; i++) Files.copy(file, dir.resolve(i + ".json"));
        var catalog = ReplayFiles.scan(dir);
        assertEquals(13, catalog.files().size());
        var first = catalog.page(0, "", false, "", ALL);
        assertTrue(first.index().more());
        assertEquals(12, first.entries().size());
        var last = catalog.page(99, "", false, "", ALL);
        assertEquals(1, last.index().page());
        assertFalse(last.index().more());
        assertEquals(1, last.entries().size());
        assertFalse(first.entries().contains(last.entries().getFirst()));
        assertEquals(match, ReplayFiles.open(last.entries().getFirst()));
        assertThrows(IllegalArgumentException.class, () -> ReplayFiles.export(dir, match, true));
    }

    @Test void replayProjection() {
        for (var variant : MahjongVariant.values()) {
            if (!VariantDefinitions.keepsRecords(variant)) continue;
            var match = firstHand(variant);
            var timeline = ReplayFrame.playback(match, 0);
            var wall = ReplayWall.of(match, 0);
            var slots = wall.sides().stream().flatMap(List::stream).toList();
            assertEquals(wall.tiles().size(), slots.size());
            assertEquals(slots.size(), new HashSet<>(slots).size());
            assertTrue(slots.containsAll(wall.drawOrder()));
            int previous = -1;
            for (int step = 0; step < timeline.frames().size(); step++) {
                var frame = timeline.frames().get(step);
                assertTrue(frame.rawCursor() >= previous, variant.key());
                previous = frame.rawCursor();
                var marks = wall.marks(frame);
                if (marks.next() >= 0) assertFalse(marks.used().contains(wall.tiles().get(marks.next())));
                for (int seat = 0; seat < frame.players().size(); seat++) {
                    var board = frame.board(match, 0, seat);
                    assertEquals(seat, board.viewerSeat());
                    for (int i = 0; i < board.players(); i++) board.seats().get(i).meldLayouts(i, seat, board.players());
                    int next = timeline.jump(seat, step, true), back = timeline.jump(seat, step, false);
                    assertTrue(next == -1 || next > step && next < timeline.frames().size()
                        && timeline.decisions().contains(new ReplayFrame.Decision(next, seat)));
                    assertTrue(back == -1 || back >= 0 && back < step
                        && timeline.decisions().contains(new ReplayFrame.Decision(back, seat)));
                }
            }
            for (var choice : timeline.decisions()) {
                assertEquals(choice.step(), timeline.jump(choice.seat(), choice.step() - 1, true));
                assertEquals(choice.step(), timeline.jump(choice.seat(), choice.step() + 1, false));
            }
        }
    }

    private static ReplayMatch firstHand(MahjongVariant variant) {
        var host = UUID.randomUUID();
        var session = VariantDefinitions.createDefaultSession(UUID.randomUUID(), 42);
        session.configureWorld(WorldPolicy.DEFAULT);
        assertTrue(session.join(host, "Host", 0));
        if (session.variant() != variant)
            session = session.selectVariant(host, session.incarnation(), session.decision(), variant);
        session.synchronizeSeats(Map.of(host, 0));
        assertTrue(session.configureEquipment(false, session.requiredTiles()));
        for (String action : new String[] {"fill_bots", "begin_seating", "ready"}) {
            if (action.equals("ready")) session.synchronizeSeats(Map.of(host, session.seatOf(host)));
            var view = TableView.of(session, host, null, false);
            var option = view.controls().stream().filter(o -> o.name().equals(action)).findFirst().orElseThrow();
            assertTrue(session.actRoom(host, session.tableId(), view.incarnation(), view.roomDecision(), option.index()));
        }
        for (int i = 0; i < 24_000 && session.pendingReplays().isEmpty(); i++) session.tick();
        return session.pendingReplays().getFirst();
    }
}
