package top.skyeyefast.mchjong.legacy;

import java.util.List;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import top.skyeyefast.mchjong.engine.Tile;

/** The recipient's own hand, using the same tile identities, artwork and decisions as the world. */
final class TableHand {
    static final int IMMERSIVE_TILE_WIDTH = 58;
    static final int LIVE_IMMERSIVE_BOTTOM = 800 - 60;
    private static final int PUBLIC_GAP = 8;
    private static final double NEAR_RAIL = TableImmersiveTable.outerRail(0);
    record Point(int x, int y) {}
    private final List<Integer> tiles;
    private final int left, y, tileWidth, tileHeight, gap, span;
    private final List<MeldLayout> melds;
    private final List<Integer> bonusTiles;
    private final int right, owner, concealedHandSize;
    private final int rowLeft, rowSpan, leftClearance;
    private final int publicHeight;
    private final boolean perspective;
    private final boolean chinesePublicArea;
    private final TileDimensions tileDimensions;
    private final TileFaces faceset;

    TableHand(TableBoardState board, int height) {
        var player = board.seats().get(board.viewerSeat());
        int width = 1280, maxTileWidth = IMMERSIVE_TILE_WIDTH, leftClearance = 0;
        int drawn = player.drawn();
        var tiles = player.hand();
        var melds = player.meldLayouts(board.viewerSeat(), board.viewerSeat(), board.players());
        var bonusTiles = player.norths();
        var tileDimensions = TileDimensions.of(player.variant());
        int concealedHandSize = player.concealedHandSize();
        boolean chinesePublicArea = ClientVariantDefinitions.get(player.variant()).usesChinesePublicArea();
        this.owner = board.viewerSeat();
        this.concealedHandSize = concealedHandSize;
        this.tileDimensions = tileDimensions;
        faceset = TileFaces.of(player.variant());
        this.melds = List.copyOf(melds);
        this.bonusTiles = bonusTiles;
        this.perspective = true;
        this.leftClearance = leftClearance;
        right = width - (perspective ? 24 : 8);
        this.tiles = tiles;
        this.chinesePublicArea = chinesePublicArea;
        int slots = concealedHandSize + 1;
        double publicDepth = perspective ? publicDepth() : 0;
        int faceWidth;
        {
            int reserved = leftClearance + 12;
            // A meld accounts for three concealed tiles, even when it is a quad.
            int capacity = Math.max(tiles.size(), slots - 3 * melds.size());
            int clearance = height - 15 - 626 - 2;
            faceWidth = maxTileWidth;
            while (faceWidth > 1 && (rowWidth(capacity, faceWidth) > right - reserved
                || Math.round(faceWidth * dimensions().ratio()) > clearance
                || projectedPublicHeight(faceWidth, publicDepth) > clearance + standingDepth(faceWidth))) faceWidth--;
            rowSpan = rowWidth(capacity, faceWidth);
            rowLeft = Math.max(reserved, (width - rowSpan) / 2);
            left = rowLeft + (chinesePublicArea ? publicWidth(faceWidth) : 0);
        }
        tileWidth = faceWidth;
        tileHeight = Math.round(tileWidth * tileDimensions.ratio());
        gap = hasDraw(drawn) ? drawGap(tileWidth) : 0;
        span = tiles.size() * tileWidth + gap;
        y = height - (perspective ? 15 : 20) - tileHeight;
        publicHeight = (int) Math.ceil(projectedPublicHeight(tileWidth, publicDepth));
    }

    private boolean hasDraw(int drawn) {
        return drawn != Tile.ABSENT && !tiles.isEmpty() && tiles.getLast() == drawn;
    }

    private int rowWidth(int capacity, int width) {
        return capacity * width + drawGap(width) + publicWidth(width);
    }

    private int publicWidth(int width) {
        return meldWidth(width) + melds.size() * PUBLIC_GAP
            + (bonusTiles.isEmpty() ? 0 : bonusTiles.size() * width + PUBLIC_GAP);
    }

    private double publicDepth() {
        double depth = bonusTiles.isEmpty() ? 0 : dimensions().ratio();
        for (var meld : melds) for (var part : meld.parts()) {
            var size = meld.dimensions();
            // Both tile orientations share the front edge; the added tile reaches farther back.
            double rear = size.height() / 2.0 - part.z() + (part.sideways() ? size.width() : size.height()) / 2.0;
            depth = Math.max(depth, rear / size.width());
        }
        return depth;
    }

    private double projectedPublicHeight(int width, double depth) {
        if (depth == 0) return 0;
        var size = dimensions();
        return -TableProjection.railY(NEAR_RAIL, -width * depth, width * (double) size.depth() / size.width() + .2);
    }

    private static int drawGap(int tileWidth) { return Math.max(18, tileWidth / 2); }
    private static int standingDepth(int tileWidth) { return Math.max(2, tileWidth / 8); }
    private static int immersiveLift(int tileWidth) { return Math.max(12, tileWidth / 5) + 2; }

    private int baseline() { return y + tileHeight + standingDepth(tileWidth); }
    int standingTop() { return y - (perspective ? immersiveLift(tileWidth) : 7); }
    int top() { return Math.min(standingTop(), baseline() - publicHeight); }
    int centerX() { return left + span / 2; }
    int tileWidth() { return tileWidth; }
    int leftClearance() { return leftClearance; }
    int concealedHandSize() { return concealedHandSize; }
    TileDimensions dimensions() { return tileDimensions; }

    int centerX(int tile) {
        int index = tiles.indexOf(tile);
        return index < 0 ? -1 : x(index) + tileWidth / 2;
    }

    Point point(int tile) {
        return point(tile, Tile.ABSENT, Tile.ABSENT);
    }

    Point point(int tile, int selected, int hovered) {
        int index = tiles.indexOf(tile);
        if (index < 0) return null;
        return new Point(x(index) + tileWidth / 2, y(index, tile, selected, hovered) + tileHeight / 2);
    }

    private int x(int index) { return left + index * tileWidth + (gap > 0 && index == tiles.size() - 1 ? gap : 0); }
    private int y(int index, int tile, java.util.function.IntPredicate isSelected, int hovered) {
        int lift = isSelected.test(tile) ? Math.max(10, tileWidth / 5)
            : tile == hovered ? Math.max(5, tileWidth / 10) : 0;
        return y - lift;
    }

    private int y(int index, int tile, int selected, int hovered) {
        return y(index, tile, value -> value == selected, hovered);
    }

    boolean contains(double px, double py) {
        int depth = perspective ? standingDepth(tileWidth) : 0;
        return px >= left - 5 && px < left + span + 5 && py >= standingTop()
            && py < y + tileHeight + depth + 5;
    }

    int pick(double px, double py, int selected) {
        return pick(px, py, value -> value == selected);
    }

    int pick(double px, double py, java.util.function.IntPredicate isSelected) {
        int depth = perspective ? standingDepth(tileWidth) : 0;
        for (int i = tiles.size() - 1; i >= 0; i--) {
            int tile = tiles.get(i), x = x(i), top = y(i, tile, isSelected, Tile.ABSENT);
            if (tile >= 0 && px >= x && px < x + tileWidth && py >= top && py < top + tileHeight + depth) return tile;
        }
        return Tile.ABSENT;
    }

    void draw(java.util.function.IntPredicate selected, int hovered, TableDeal deal, long now) {
        renderPublicTiles();
        GlStateManager.disableDepth();
        int depth = standingDepth(tileWidth);
        for (int i = 0; i < tiles.size(); i++) {
            int tile = tiles.get(i);
            int x = x(i), y = y(i, tile, selected, hovered);
            if (deal != null) {
                double fraction = deal.dealProgress(owner, i, now);
                if (fraction <= 0) continue;
                y += (int) Math.round((800 - y) * (1 - ImmersiveMotion.smooth(fraction)));
            }
            if (selected.test(tile)) Gui.drawRect(x - 2, y - 3, x + tileWidth + 1, y + tileHeight + depth + 2, MahjongUi.GOLD);
            Gui.drawRect(x, y, x + tileWidth - 1, y + tileHeight + depth, 0xffb5a789);
            Gui.drawRect(x, y, x + tileWidth - 1, y + depth / 2, ImmersiveTable.BONE_COLOR);
            Gui.drawRect(x + 1, y + depth, x + tileWidth - 2, y + depth + tileHeight - 1, 0xfff4f0e5);
            if (tile >= 0) faceset.draw(tile, x + 1, y + depth, tileWidth - 3, tileHeight - 1);
        }
    }

    private static int meldWidth(MeldLayout layout, int tileWidth) {
        return (int) Math.ceil(layout.width() * tileWidth / layout.dimensions().width());
    }

    private void renderPublicTiles() {
        if (melds.isEmpty() && bonusTiles.isEmpty()) return;
        var mesh = new ImmersiveTable(dimensions(), faceset);
        int x = chinesePublicArea ? rowLeft : rowLeft + rowSpan;
        double z = -tileWidth * (double) dimensions().ratio() / 2;
        for (var meld : melds) {
            int width = meldWidth(meld, tileWidth);
            if (!chinesePublicArea) x -= width;
            double scale = tileWidth / (double) meld.dimensions().width();
            for (var part : meld.parts())
                mesh.tile(part.tile(), 0, x + part.x() * scale, z + part.z() * scale, tileWidth,
                    part.back(), part.sideways(), false, 0);
            x += chinesePublicArea ? width + PUBLIC_GAP : -PUBLIC_GAP;
        }
        if (!chinesePublicArea) x -= bonusTiles.size() * tileWidth;
        for (int tile : bonusTiles) {
            mesh.tile(tile, 0, x + tileWidth / 2.0, z, tileWidth, false, false, false, 0);
            x += tileWidth;
        }
        int baseline = baseline();
        // Keep the near camera's vertical projection and a constant horizontal scale across the foreground row.
        mesh.paint( v -> new TableProjection.Point((float) v.x(),
            (float) (baseline + TableProjection.railY(NEAR_RAIL, v.z(), v.h()))),
            ImmersiveTable.Face::depth, true);
    }

    private int meldWidth(int width) { return melds.stream().mapToInt(meld -> meldWidth(meld, width)).sum(); }
}
