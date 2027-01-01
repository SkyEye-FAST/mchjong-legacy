package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Places compact check items in lines of a fixed width: a few items follow one another, more of them share equal
 * columns, where a long caption takes several. {@code widths} hold the natural width of each item.
 */
record CheckFlow(List<Placement> items, int lines) {
    static final int LINE_HEIGHT = 14;
    private static final int GAP = 8, COLUMN_THRESHOLD = 7;

    record Placement(int line, int x, int width) {}

    static CheckFlow layout(int[] widths, int maxWidth) {
        if (widths.length == 0) return new CheckFlow(List.of(), 0);
        int limit = Math.max(1, maxWidth);
        return widths.length < COLUMN_THRESHOLD ? flow(widths, limit) : grid(widths, limit);
    }

    private static CheckFlow flow(int[] widths, int limit) {
        var placements = new ArrayList<Placement>(widths.length);
        int line = 0, x = 0;
        for (int natural : widths) {
            int width = Math.min(natural, limit), at = x == 0 ? 0 : x + GAP;
            if (x > 0 && at + width > limit) {
                line++;
                at = 0;
            }
            placements.add(new Placement(line, at, width));
            x = at + width;
        }
        return new CheckFlow(List.copyOf(placements), line + 1);
    }

    private static CheckFlow grid(int[] widths, int limit) {
        int count = widths.length;
        int[] sorted = widths.clone();
        Arrays.sort(sorted);
        // Columns fit three quarters of the items; the longer ones span two or more.
        int target = sorted[Math.ceilDiv(3 * count, 4) - 1], columns = 1;
        for (int c = count; c > 1; c--) {
            if ((limit - (c - 1) * GAP) / c >= target) {
                columns = c;
                break;
            }
        }
        int step = (limit - (columns - 1) * GAP) / columns + GAP;
        var placements = new ArrayList<Placement>(count);
        int line = 0, column = 0;
        for (int natural : widths) {
            int span = Math.min(columns, Math.ceilDiv(natural + GAP, step));
            if (column > 0 && column + span > columns) {
                line++;
                column = 0;
            }
            placements.add(new Placement(line, column * step, Math.min(natural, limit)));
            column += span;
        }
        return new CheckFlow(List.copyOf(placements), line + 1);
    }
}
