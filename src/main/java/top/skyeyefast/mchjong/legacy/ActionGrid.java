package top.skyeyefast.mchjong.legacy;

import top.skyeyefast.mchjong.engine.MahjongVariant;

/** The action strip uses the same compact grid in every ruleset. */
record ActionGrid(int columns, int width, int height, int gap, int left, int top, int span, int topCount) {
    private static final int GAP = 4;

    /** Seated, the grid keeps to the right edge; {@code top} is where it stands until it follows the hand. */
    static ActionGrid seated(int count, int canvasWidth, int canvasHeight, int automationWidth, boolean washizuCalls) {
        int available = Math.max(40, canvasWidth - 20 - automationWidth);
        int columns = Math.min(Math.max(1, count), washizuCalls ? Math.max(4, (available + GAP) / 45)
            : Math.max(1, Math.min(3, available / 88)));
        int width = Math.min(132, (available - (columns - 1) * GAP) / columns), height = washizuCalls ? 20 : 26;
        int left = canvasWidth - 10 - columns * (width + GAP) + GAP;
        int span = Math.max(1, Math.ceilDiv(count, columns)) * (height + GAP) - GAP;
        return new ActionGrid(columns, width, height, GAP, left, canvasHeight - 24 - span, span, columns);
    }

    /** Immersive, the grid stands on the hand; a first row that is not full comes on top. */
    static ActionGrid immersive(int count, TableRenderer renderer, int screenWidth, int leftClearance, int minButton, boolean washizuCalls) {
        int right = screenWidth - renderer.margin() - 8;
        int available = Math.max(40, right - leftClearance - GAP);
        // A second row gets a narrower interval: the toggles on the left, the opposing glass hand on the right.
        if (washizuCalls && count > fittingColumns(available, 40)) {
            int limit = upperCallRight(renderer);
            available = Math.max(40, Math.min(available, limit - Math.max(leftClearance + GAP, screenWidth - limit)));
        }
        return immersive(count, screenWidth - 2 * renderer.margin(), right, renderer.immersiveHandTop() - GAP, minButton, available);
    }

    static ActionGrid immersive(int count, int canvasWidth, int right, int bottom, int minButton, int available) {
        int height = 18, maxWidth = 76;
        int minWidth = Math.clamp(Math.max(40, minButton), 1, Math.max(1, Math.min(available, maxWidth)));
        int columns = Math.min(Math.max(1, count), fittingColumns(available, minWidth));
        int width = Math.clamp((Math.min(canvasWidth * 3 / 5, available) - (columns - 1) * GAP) / columns, minWidth, maxWidth);
        int left = right - columns * (width + GAP) + GAP;
        int rows = Math.max(1, Math.ceilDiv(count, columns)), span = rows * (height + GAP) - GAP;
        int topCount = rows > 1 && count % columns != 0 ? count % columns : columns;
        return new ActionGrid(columns, width, height, GAP, left, bottom - span, span, topCount);
    }

    private static int fittingColumns(int available, int minWidth) {
        return Math.max(1, (available + GAP) / (minWidth + GAP));
    }

    /** Rows for paged calls: besides the {@code fixed} buttons of every page, the page button and one call must fit. */
    int callRowCount(boolean immersive, int fixed) {
        return Math.max(immersive ? 2 : 1, Math.ceilDiv(fixed + 2, columns));
    }

    /** The rows left once more calls than fit are divided into pages. */
    ActionGrid callRows(int rows) {
        int height = rows * (this.height + gap) - gap;
        return new ActionGrid(columns, width, this.height, gap, left, top + span - height, height, columns);
    }

    int slots() { return (span + gap) / (height + gap) * columns; }

    ActionGrid at(int y) { return new ActionGrid(columns, width, height, gap, left, y, span, topCount); }

    /** The upper row clears the right opponent's glass tiles; the lower one stays beside the viewer's plate. */
    int callX(int slot, TableRenderer renderer) {
        if (span <= height || slot >= topCount) return x(slot);
        return x(slot) - Math.max(0, x(topCount - 1) + width - upperCallRight(renderer));
    }

    private static int upperCallRight(TableRenderer renderer) {
        double rail = TableImmersiveTable.outerRail(1)
            - TableImmersiveTable.dimensions(MahjongVariant.RIICHI).height() * TableImmersiveTable.WORLD_SCALE / 2;
        return (int) (renderer.margin() + TableProjection.project(rail, 0, 0).x() * renderer.scale()) - GAP;
    }

    int x(int slot) { return left + (slot < topCount ? slot : (slot - topCount) % columns) * (width + gap); }
    int y(int slot) { return top + (slot < topCount ? 0 : 1 + (slot - topCount) / columns) * (height + gap); }
    int right() { return left + columns * (width + gap) - gap; }
    int bottom() { return top + span; }
}
