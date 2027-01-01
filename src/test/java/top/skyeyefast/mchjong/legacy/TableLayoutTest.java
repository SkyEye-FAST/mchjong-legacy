package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.legacy.RiichiDrawReveal.Rect;

/** The same bounds the main mod checks for its captions, cards, action rows and wait display. */
final class TableLayoutTest {
    private static final int[][] SIZES = {{320, 240}, {427, 240}, {640, 400}, {1280, 800}};

    private static boolean overlap(Rect a, Rect b) {
        return a.left() < b.right() && a.right() > b.left() && a.top() < b.bottom() && a.bottom() > b.top();
    }

    @Test void captionsStayCentredAndFocusCardsStayOnTheRightClearOfEverything() {
        for (int[] size : SIZES) {
            int width = size[0], height = size[1], scale = width == 1280 ? 2 : 1;
            var occupied = List.of(new Rect(8, 7, width - 16, 60 * scale), new Rect(width - 140 * scale, height / 2, 132 * scale, 50 * scale),
                new Rect(0, height - 60 * scale, width, 60 * scale), new Rect(20 * scale, height - 100 * scale, 40 * scale, 40 * scale));
            for (int textWidth : new int[]{80 * scale, width * 2}) for (int lines : new int[]{1, 2, 3}) {
                var bounds = TableStatusLayout.of(width, height, textWidth, ((lines - 1) * 13 + 9) * scale, 4 * scale, occupied);
                assertNotNull(bounds);
                assertEquals(width / 2.0, bounds.left() + bounds.width() / 2.0, .5);
                assertTrue(bounds.top() >= 4 * scale && bounds.bottom() <= height - 4 * scale);
                for (var obstacle : occupied) assertFalse(overlap(bounds, obstacle));
            }
            var card = TableStatusLayout.focus(width, height, 100 * scale, 17 * scale, 4 * scale, 84 * scale, occupied.subList(0, 3));
            assertNotNull(card);
            assertEquals(width - 4 * scale, card.right());
            assertTrue(card.left() >= width / 2 && card.top() >= 4 * scale && card.bottom() <= height - 4 * scale);
            for (var obstacle : occupied.subList(0, 3)) assertFalse(overlap(card, obstacle));
        }
        assertNull(TableStatusLayout.focus(320, 240, 100, 17, 4, 84, List.of(new Rect(0, 0, 320, 240))));
    }

    @Test void everyActionKeepsItsOwnPlaceInsideTheScreen() {
        for (int[] size : SIZES) for (boolean washizu : new boolean[]{false, true}) for (int count = 1; count <= 14; count++) {
            check(ActionGrid.seated(count, size[0], size[1], 30, washizu), count, 30, size[0]);
            if (!washizu) for (int widest : new int[]{20, 60, 200}) {
                int right = size[0] - 8, left = 60;
                var grid = ActionGrid.immersive(count, size[0], right, size[1] - 60, widest, right - left);
                check(grid, count, left, size[0]);
                assertEquals(right, grid.x(count - 1) + grid.width(), "The last row stands on the hand and is full");
                assertEquals(size[1] - 60, grid.bottom());
            }
        }
    }

    @Test void pagedCallsHaveRoomForThePageButtonAndOneCallOnTheNarrowestGrid() {
        for (boolean immersive : new boolean[]{false, true}) for (int columns = 1; columns <= 5; columns++)
            for (int fixed = 1; fixed <= 3; fixed++) {
                var grid = new ActionGrid(columns, 40, 18, 4, 0, 100, 18, columns);
                int rows = grid.callRowCount(immersive, fixed);
                var paged = grid.callRows(rows);
                assertEquals(rows * columns, paged.slots());
                assertTrue(paged.slots() >= fixed + 2);
                assertEquals(grid.bottom(), paged.bottom());
            }
        // Wide enough, calls stay in one seated and two immersive rows.
        var wide = new ActionGrid(5, 40, 18, 4, 0, 100, 18, 5);
        assertEquals(1, wide.callRowCount(false, 2));
        assertEquals(2, wide.callRowCount(true, 2));
    }

    private static void check(ActionGrid grid, int count, int left, int width) {
        for (int i = 0; i < count; i++) {
            var button = new Rect(grid.x(i), grid.y(i), grid.width(), grid.height());
            assertTrue(button.left() >= left && button.right() <= width, grid + " slot " + i + " of " + count);
            assertTrue(button.top() >= grid.top() && button.bottom() <= grid.bottom(), grid + " slot " + i + " of " + count);
            for (int other = 0; other < i; other++)
                assertFalse(overlap(button, new Rect(grid.x(other), grid.y(other), grid.width(), grid.height())), grid + " slots " + other + ", " + i);
        }
    }

    @Test void seatedControlsNeverCoverTheHeaderAndKeepTheirLaneWithoutAClock() {
        for (int height : new int[]{240, 400, 720}) for (int rows : new int[]{0, 26, 56}) for (int hand = 60; hand < height; hand += 7) {
            var bounds = new Rect(100, hand, 200, 24);
            var riichi = TableLanes.riichi(bounds, 82, rows, false, true, height);
            assertTrue(riichi.actions() >= 86 && riichi.clock() == riichi.actions() + rows + 28, "riichi " + height + " " + hand);
            assertTrue(riichi.hints() >= 86);
            var idle = TableLanes.chinese(bounds, 82, rows, false, height);
            var timed = TableLanes.chinese(bounds, 82, rows, true, height);
            assertTrue(idle.actions() >= 86 && timed.actions() >= 86 && timed.clock() >= idle.clock(), "chinese " + height + " " + hand);
        }
        // With room above the hand the buttons stand on it, whether or not the clock runs.
        var lanes = TableLanes.riichi(new Rect(100, 300, 200, 24), 82, 26, false, true, 400);
        assertEquals(294, lanes.clock());
        // The calls of Washizu mahjong stand below the hand.
        assertTrue(TableLanes.riichi(new Rect(100, 300, 200, 24), 82, 20, true, true, 400).actions() >= 324);
    }

    @Test void waitDisplayWrapsAndGivesUpOnlyWithoutRoom() {
        for (int count = 1; count <= 34; count++) for (int[] size : new int[][]{{300, 160}, {160, 160}, {600, 300}}) {
            var box = WaitHintsPanel.layout(10 + size[0], 10, 20, 20 + size[1], count);
            if (box == null) { assertTrue(count > 13, count + " waits"); continue; }
            assertTrue(box.x() >= 10 && box.x() + box.width() <= 10 + size[0]);
            assertTrue(box.y() >= 20 && box.y() + box.height() == 20 + size[1]);
            assertTrue(box.tileWidth() >= 5 && box.columns() * box.step() + 12 <= box.width());
            int rows = (count + box.columns() - 1) / box.columns();
            assertTrue(17 + rows * (Math.round(box.tileWidth() * TileDimensions.LARGE.ratio()) + 12) <= box.height());
        }
        assertNull(WaitHintsPanel.layout(100, 10, 20, 200, 0));
        assertNull(WaitHintsPanel.layout(30, 10, 20, 200, 3));
        assertNull(WaitHintsPanel.layout(300, 10, 20, 40, 3));
    }
}
