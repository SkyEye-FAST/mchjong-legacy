package top.skyeyefast.mchjong.legacy;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.util.ResourceLocation;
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

    private static final ResourceLocation PLAIN = new ResourceLocation("mchjong:textures/tile/plain.png");
    private static final ResourceLocation BACK = new ResourceLocation("mchjong:textures/tile/back.png");
    private final TableAppearance appearance, glassAppearance;
    private final ResourceLocation bodyTexture, backTexture, glassTexture;
    private java.util.function.IntPredicate glassTile = _ -> false;

    TableHand(TableBoardState board, int height, TableAppearance appearance) {
        this(board, height, appearance, TileFaces.of(board.seats().get(board.viewerSeat()).variant(), appearance));
    }

    TableHand(TableBoardState board, int height, TableAppearance appearance, TileFaces faces) {
        this.appearance = appearance;
        this.glassAppearance = appearance.forGlass();
        bodyTexture = TileMesh.material(appearance.material());
        glassTexture = TileMesh.material(Equipment.Material.GLASS);
        backTexture = appearance.back() >= 0 && appearance.material() != Equipment.Material.GLASS ? PLAIN : bodyTexture;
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
        faceset = faces;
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

    void glassTiles(java.util.function.IntPredicate glassTile) {
        this.glassTile = glassTile == null ? _ -> false : glassTile;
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

    int pickMeld(double px, double py) {
        if (!perspective || melds.isEmpty()) return -1;
        int x = chinesePublicArea ? rowLeft : rowLeft + rowSpan;
        double z = -tileWidth * (double) dimensions().ratio() / 2;
        double ratio = dimensions().ratio();
        double thickness = tileWidth * (double) dimensions().depth() / dimensions().width();
        int baseline = baseline();
        for (int index = 0; index < melds.size(); index++) {
            var meld = melds.get(index);
            int width = meldWidth(meld, tileWidth);
            if (!chinesePublicArea) x -= width;
            double scale = tileWidth / (double) meld.dimensions().width();
            for (var part : meld.parts()) {
                double cx = x + part.x() * scale;
                double cz = z + part.z() * scale;
                double w = part.sideways() ? tileWidth * ratio : tileWidth;
                double d = part.sideways() ? tileWidth : tileWidth * ratio;
                double top = baseline + TableProjection.railY(NEAR_RAIL, cz - d / 2, thickness);
                double bottom = baseline + TableProjection.railY(NEAR_RAIL, cz + d / 2, 0);
                if (px >= cx - w / 2 && px < cx + w / 2 && py >= top && py < bottom) return index;
            }
            x += chinesePublicArea ? width + PUBLIC_GAP : -PUBLIC_GAP;
        }
        return -1;
    }

    /** The hand of a replay, which nobody plays. */
    void draw() { draw(HandMarks.NONE, Tile.ABSENT, null, null, 0, Tile.ABSENT, null); }

    /** While {@code deal} runs, the tiles fly in from {@code source}, first with their backs up. */
    void draw(HandMarks marks, int hovered, TableDeal deal, TableProjection.Point source, long now, int suppressed,
              TableSettings settings) {
        GlStateManager.disableDepth();
        int start = tiles.isEmpty() && melds.isEmpty() && bonusTiles.isEmpty() ? rowLeft + rowSpan / 2 : rowLeft;
        int railLeft = Math.max(leftClearance, start - 24);
        int railRight = Math.min(right + 8, (start == rowLeft ? rowLeft + rowSpan : start) + 26);
        int baseline = y + tileHeight;
        Gui.drawRect(railLeft + 8, baseline + 5, railRight + 10, baseline + 20, 0x66000000);
        Gui.drawRect(railLeft, baseline - 1, railRight, baseline + 12, 0xff081d20);
        Gui.drawRect(railLeft + 3, baseline - 1, railRight - 3, baseline + 3, 0xff31575a);
        Gui.drawRect(railLeft + 4, baseline - 2, railRight - 4, baseline - 1, 0xff638083);
        renderPublicTiles(hovered, settings);
        GlStateManager.disableDepth();
        for (int i = 0; i < tiles.size(); i++) {
            int tile = tiles.get(i);
            int x = x(i), top = y(i, tile, marks.raised()::contains, hovered);
            double fraction = deal == null ? 1 : deal.dealProgress(owner, i, now);
            if (fraction <= 0) continue;
            if (fraction < 1) {
                double progress = ImmersiveMotion.smooth(fraction);
                double targetX = x + tileWidth / 2.0, targetY = top + tileHeight / 2.0;
                drawFlyingTile(fraction < .45 ? Tile.HIDDEN : tile, (int) Math.round(source.x() + (targetX - source.x()) * progress),
                    (int) Math.round(source.y() + (targetY - source.y()) * progress - Math.sin(Math.PI * fraction) * 22),
                    (int) Math.round(20 + (tileWidth - 20) * progress), glassTile.test(tile));
            } else if (tile != suppressed) {
                drawSingleTile(tile, x, top, tileWidth, tileHeight, marks.color(tile), glassTile.test(tile));
            }
        }
    }

    void drawFlyingTile(int tile, int centerX, int centerY, int width, boolean glass) {
        int height = Math.round(width * tileDimensions.ratio());
        drawSingleTile(tile, centerX - width / 2, centerY - height / 2, width, height, 0, glass);
    }

    private void drawSingleTile(int tile, int x, int top, int width, int height, int outline, boolean glass) {
        var tileAppearance = glass ? glassAppearance : appearance;
        var tileBody = glass ? glassTexture : bodyTexture;
        var tileBack = glass ? glassTexture : backTexture;
        int bottom = top + height, end = x + width;
        int depth = standingDepth(width), rear = Math.max(1, depth / 3);
        strip(tileBody, x, bottom, depth - rear, ImmersiveTable.shade(tileAppearance.bodyTint(), .92), width, height);
        strip(tileBack, x, bottom + depth - rear, rear, tileAppearance.backTint(), width, height);
        if (tile >= 0) {
            Gui.drawRect(x, top, end, bottom, glass ? 0xd0f4eedb : 0xfff4eedb);
            faceset.draw(tile, x + 1, top + 1, width - 2, height - 2);
        } else {
            strip(tileBack, x, top, height, tileAppearance.backTint(), width, height);
            strip(ClientPresets.back(tileAppearance.backPreset(), BACK), x, top, height, 0xffffffff, width, height);
        }
        Gui.drawRect(x + 1, top + 1, end - 1, top + 2, 0x55ffffff);
        Gui.drawRect(x + 1, top + 2, x + 2, bottom - 1, 0x33ffffff);
        Gui.drawRect(end - 2, top + 2, end - 1, bottom - 1, 0x33000000);
        Gui.drawRect(x + 2, bottom - 2, end - 1, bottom - 1, 0x44000000);
        MahjongUi.outline(x, top, width, height, outline == 0 ? 0xffa99c80 : outline);
    }

    private void strip(ResourceLocation texture, int x, int y, int height, int color, int width, int fullHeight) {
        if (height <= 0) return;
        GlStateManager.enableBlend();
        GlStateManager.color((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f,
            (color & 255) / 255f, (color >>> 24) / 255f);
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        Gui.drawScaledCustomSizeModalRect(x, y, 0, 0, 16, Math.clamp(Math.round(16f * height / Math.max(1, fullHeight)), 1, 16),
            width, height, 16, 16);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.disableBlend();
    }

    private static int meldWidth(MeldLayout layout, int tileWidth) {
        return (int) Math.ceil(layout.width() * tileWidth / layout.dimensions().width());
    }

    private void renderPublicTiles(int hovered, TableSettings settings) {
        if (melds.isEmpty() && bonusTiles.isEmpty()) return;
        var mesh = new ImmersiveTable(dimensions(), faceset, appearance);
        boolean hasGlass = appearance.material() == Equipment.Material.GLASS;
        int x = chinesePublicArea ? rowLeft : rowLeft + rowSpan;
        double z = -tileWidth * (double) dimensions().ratio() / 2;
        for (var meld : melds) {
            int width = meldWidth(meld, tileWidth);
            if (!chinesePublicArea) x -= width;
            double scale = tileWidth / (double) meld.dimensions().width();
            for (var part : meld.parts()) {
                boolean glass = glassTile.test(part.tile());
                hasGlass |= glass;
                mesh.tile(part.tile(), 0, x + part.x() * scale, z + part.z() * scale, tileWidth,
                    part.back(), part.sideways(), false, 0, glass);
                if (!part.back() && settings != null && settings.matches(part.tile(), hovered))
                    mesh.outline(0, x + part.x() * scale, z + part.z() * scale, tileWidth, part.sideways(), MahjongUi.POSITIVE);
            }
            x += chinesePublicArea ? width + PUBLIC_GAP : -PUBLIC_GAP;
        }
        if (!chinesePublicArea) x -= bonusTiles.size() * tileWidth;
        for (int tile : bonusTiles) {
            boolean glass = glassTile.test(tile);
            hasGlass |= glass;
            mesh.tile(tile, 0, x + tileWidth / 2.0, z, tileWidth, false, false, false, 0, glass);
            if (settings != null && settings.matches(tile, hovered))
                mesh.outline(0, x + tileWidth / 2.0, z, tileWidth, false, MahjongUi.POSITIVE);
            x += tileWidth;
        }
        int baseline = baseline();
        // Keep the near camera's vertical projection and a constant horizontal scale across the foreground row.
        mesh.paint( v -> new TableProjection.Point((float) v.x(),
            (float) (baseline + TableProjection.railY(NEAR_RAIL, v.z(), v.h()))),
            ImmersiveTable.Face::depth, !hasGlass);
    }

    private int meldWidth(int width) { return melds.stream().mapToInt(meld -> meldWidth(meld, width)).sum(); }
}
