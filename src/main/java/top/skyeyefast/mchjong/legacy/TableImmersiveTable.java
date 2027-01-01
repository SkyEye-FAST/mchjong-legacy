package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.math.Vec3d;

import static top.skyeyefast.mchjong.legacy.ImmersiveTable.*;

/** Native immersive public rails, rivers, deposits and presentation motion. */
final class TableImmersiveTable {
    private static final double MIN_RIVER_START = 120;
    private static final double RIVER_CORNER_GAP = 6;
    private final ImmersiveTable mesh;
    private final TileDimensions dimensions;
    private final double ratio;
    private final double tileWidth;
    private final double riverStart;
    private final Map<Integer, ChineseTableLayout.PublicArea> publicAreas = new HashMap<>();
    private final Map<Integer, List<net.minecraft.util.math.Vec3d>> riverPositions = new HashMap<>();
    static final double WORLD_SCALE = 320;
    /**
     * The drawn table keeps its size while public tiles grow by this factor, so rivers, melds and opponents' hands stay
     * readable on the fixed canvas. Every immersive layout derives from {@link #dimensions} and {@link #layout}.
     */
    private static final double TILE_SCALE = 1.55;

    static TileDimensions dimensions(top.skyeyefast.mchjong.engine.MahjongVariant variant) {
        return scaled(TileDimensions.of(variant));
    }

    private static TileDimensions scaled(TileDimensions size) {
        return new TileDimensions((float) (size.width() * TILE_SCALE), (float) (size.height() * TILE_SCALE), (float) (size.depth() * TILE_SCALE));
    }

    private static List<MeldLayout> layouts(TableBoardState.Seat player, int seat, int viewer, int players) {
        return player.meldLayouts(seat, viewer, players).stream().map(layout -> layout.scaled(TILE_SCALE)).toList();
    }
    private double thickness(double width) { return mesh.thickness(width); }
    private record RiverPose(int side, double x, double z, boolean standing) {}
    private final Map<Integer, RiverPose> rivers = new HashMap<>();
    private final int viewer, players;
    private final int[] rows = new int[4];
    private final RiichiDrawReveal.Rect[] exposedHands = new RiichiDrawReveal.Rect[4];
    private final TableAppearance appearance;
    private boolean holeWall, tileBag;
    private int hovered = top.skyeyefast.mchjong.engine.Tile.ABSENT;
    private TableSettings settings;
    private java.util.function.IntPredicate glassTile = _ -> false;
    private java.util.function.IntFunction<ClientPresets.Stick> sticks = _ -> ClientPresets.stick(false);
    TableImmersiveTable(TableBoardState view, TableAppearance appearance) {
        this(view, appearance, TileFaces.of(view.seats().getFirst().variant(), appearance));
    }

    TableImmersiveTable(TableBoardState view, TableAppearance appearance, TileFaces faces) {
        this.appearance = appearance;
        dimensions = dimensions(view.seats().getFirst().variant());
        ratio = dimensions.ratio();
        tileWidth = dimensions.width() * WORLD_SCALE;
        riverStart = riverStart(tileWidth);
        mesh = new ImmersiveTable(dimensions, faces, appearance);
        viewer = view.viewerSeat();
        players = view.players();
        for (int seat = 0; seat < players; seat++) rows[side(seat)] = Math.max(2,
            ((int) view.seats().get(seat).river().stream().filter(d -> !d.called()).count() + 5) / 6);
    }

    void washizu(boolean holeWall, boolean tileBag, java.util.function.IntPredicate glassTile) {
        this.holeWall = holeWall;
        this.tileBag = tileBag;
        this.glassTile = glassTile == null ? _ -> false : glassTile;
    }

    /** Each declaring player's own stick. A replay names no preset, so it keeps the default one. */
    void sticks(java.util.function.IntFunction<ClientPresets.Stick> sticks) { this.sticks = sticks; }

    /** Keeps adjacent six-tile rivers clear at every corner after scaling public tiles. */
    static double riverStart(double tileWidth) {
        return Math.max(MIN_RIVER_START, 3 * tileWidth + RIVER_CORNER_GAP);
    }

    private int side(int seat) { return TableBoard.side(seat, viewer, players); }

    /** Where a revealed hand was last drawn, or null for a standing hand. */
    RiichiDrawReveal.Rect exposedHand(int seat) { return exposedHands[seat]; }

    /** Where drawn and dealt tiles come from: the wall in front of the player, or the opening of the hole wall. */
    TableProjection.Point drawSource() {
        return holeWall ? TableProjection.project(0, 0, 8) : TableProjection.seat(0, 170, 350, 20);
    }

    RiichiDrawReveal.Rect center() {
        double half = TableIndicator.HALF_WIDTH * WORLD_SCALE;
        return area(0, -half, half, -half, half, 0);
    }

    RiichiDrawReveal.Rect riverArea(int seat) {
        double half = 3 * tileWidth + tileWidth * (ratio - 1);
        return area(side(seat), -half, half, riverStart, riverStart + rows[side(seat)] * tileWidth * ratio, thickness(tileWidth));
    }

    private static RiichiDrawReveal.Rect area(int side, double left, double right, double far, double near, double height) {
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (double x : new double[]{left, right}) for (double z : new double[]{far, near})
            for (double h : new double[]{0, height}) {
                var p = TableProjection.seat(side, x, z, h);
                minX = Math.min(minX, p.x()); maxX = Math.max(maxX, p.x());
                minY = Math.min(minY, p.y()); maxY = Math.max(maxY, p.y());
            }
        int x = (int) Math.floor(minX), y = (int) Math.floor(minY);
        return new RiichiDrawReveal.Rect(x, y, (int) Math.ceil(maxX) - x, (int) Math.ceil(maxY) - y);
    }

    void render(TableBoardState view, int suppressed, TableDeal deal, long now, boolean foregroundHand, boolean showRiver) {
        render(view, suppressed, deal, now, foregroundHand, showRiver, true);
    }

    void render(TableBoardState view, int suppressed, TableDeal deal, long now, boolean foregroundHand,
                boolean showRiver, boolean showTurn) {
        render(view, suppressed, deal, now, foregroundHand, showRiver, showTurn, null, false);
    }

    void render(TableBoardState view, int suppressed, TableDeal deal, long now, boolean foregroundHand,
                boolean showRiver, boolean showTurn, TableAnimator animator, boolean animated) {
        render(view, suppressed, deal, now, foregroundHand, showRiver, showTurn, animator, animated,
            top.skyeyefast.mchjong.engine.Tile.ABSENT, null);
    }

    void render(TableBoardState view, int suppressed, TableDeal deal, long now, boolean foregroundHand,
                boolean showRiver, boolean showTurn, TableAnimator animator, boolean animated, int hovered, TableSettings settings) {
        this.hovered = hovered;
        this.settings = settings;
        mesh.setHasGlass(holeWall || tileBag || appearance.material() == Equipment.Material.GLASS);
        rivers.clear(); publicAreas.clear(); riverPositions.clear();
        java.util.Arrays.fill(exposedHands, null);
        if (ClientVariantDefinitions.get(view.seats().getFirst().variant()).usesChinesePublicArea()) {
            var occupied = new ArrayList<ChineseTableLayout.Bounds>();
            occupied.add(new ChineseTableLayout.Bounds(Vec3d.ZERO, 0, .53, .53));
            var positions = ChineseTableLayout.rivers(view.seats().stream().map(player ->
                (int) player.river().stream().filter(d -> !d.called()).count()).toList(), dimensions);
            double w = dimensions.width(), h = dimensions.height();
            for (int seat = 0; seat < players; seat++) {
                int renderedSide = side(seat);
                var river = view.seats().get(seat).river().stream().filter(d -> !d.called()).toList();
                var grid = positions.get(seat);
                riverPositions.put(seat, grid);
                double rowLeft = 0;
                for (int i = 0; i < river.size(); i++) {
                    int start = (i / 6) * 6;
                    if (i == start) rowLeft = grid.get(start).x - w / 2.0;
                    var discard = river.get(i);
                    double tileW = discard.riichi() ? h : w;
                    double tileD = discard.riichi() ? w : h;
                    occupied.add(ChineseTableLayout.box(rowLeft + tileW / 2.0, grid.get(start).z - (h - tileD) / 2.0,
                        tileW, tileD, renderedSide));
                    rowLeft += tileW;
                }
            }
            for (int seat = 0; seat < players; seat++) {
                if (seat == viewer && foregroundHand) continue;
                var player = view.seats().get(seat);
                int renderedSide = side(seat);
                var layouts = layouts(player, seat, viewer, players);
                var area = player.customLayout()
                    ? ChineseTableLayout.freePlayPublicArea(layouts, player.norths().size(), player.hand().size(),
                        player.exposed() || view.layHandsOpen(), renderedSide, occupied, dimensions,
                        player.concealedHandSize())
                    : ChineseTableLayout.publicArea(layouts, player.norths().size(), player.hand().size(),
                        player.drawn() != top.skyeyefast.mchjong.engine.Tile.ABSENT, player.exposed() || view.layHandsOpen(),
                        renderedSide, occupied, dimensions, player.variant());
                publicAreas.put(seat, area);
            }
        }
        // The frame and cloth use exactly the same camera as the tile geometry.
        mesh.box(0, 0, 0, 1060, 890, -20, -5, 0xff0e252a, 0xff263f43);
        int felt = appearance.cloth() < 0 ? 0xff20584f : Equipment.tint(appearance.cloth());
        mesh.flat(0, -510, -425, 510, 425, 0, felt);
        mesh.cloth(0, -510, -425, 510, 425, .05);
        mesh.flat(0, -508, -423, 508, -420, .1, shade(felt, .82));
        mesh.flat(0, -508, 420, 508, 423, .1, shade(felt, .82));
        mesh.paint();
        int half = (int) Math.round(TableIndicator.HALF_WIDTH * WORLD_SCALE);
        mesh.box(0, 0, 0, half * 2, half * 2, 0, 8, 0xff101d23, 0xff2b4045);
        mesh.texturedFlat(0, -half, -half, half, half, 8.1, TableIndicator.CONSOLE_TEXTURE, 0, 0, 48f / 64f, 48f / 64f);
        if (tileBag) {
            // Seen from above, the open mouth is inside the gathered cloth and its drawstring.
            octagon(51, 47, 8.3, 0xff7d5890);
            octagon(45, 41, 8.33, 0xffd8b365);
            octagon(43, 39, 8.35, 0xff241a2b);
        } else if (holeWall) {
            mesh.flat(0, -44, -40, 44, 40, 8.3, 0xff283b40);
            mesh.flat(0, -38, -34, 38, 34, 8.35, 0xff06090b);
        }
        mesh.paint();
        RiichiDeposits.render(mesh, view, true, true, animator, animated, now, sticks);
        if (showTurn && view.turn() >= 0)
            mesh.flat(side(view.turn()), -57, 81, 57, 88, 8.5, MahjongUi.GOLD);
        for (int seat = 0; seat < players; seat++) {
            if (seat != viewer) outer(view.seats().get(seat), seat, view.layHandsOpen(), deal, now);
            else if (!foregroundHand) {
                norths(seat, view.seats().get(seat));
                melds(seat, view.seats().get(seat));
            }
            if (showRiver) river(view, seat, suppressed);
        }
        mesh.paint();
    }

    private void octagon(double x, double z, double h, int color) {
        mesh.flat(0, -x, -z + 9, x, z - 9, h, color);
        mesh.flat(0, -x + 9, -z, x - 9, -z + 9, h, color);
        mesh.flat(0, -x + 9, z - 9, x - 9, z, h, color);
    }

    private void publicTile(int tile, int side, double x, double z, double width,
                            boolean back, boolean sideways, boolean dim, boolean actionHighlight) {
        tile(tile, side, x, z, width, back, sideways, dim, 0);
        if (!back && !actionHighlight && settings != null && settings.matches(tile, hovered))
            mesh.outline(side, x, z, width, sideways, MahjongUi.POSITIVE);
    }

    private void outer(TableBoardState.Seat player, int seat, boolean layHandsOpen, TableDeal deal, long now) {
        int side = side(seat);
        double w = tileWidth;
        double rail = publicAreas.containsKey(seat) ? ChineseTableLayout.handZ(dimensions) * WORLD_SCALE : outerRail(side);
        double handX = publicAreas.containsKey(seat) ? publicAreas.get(seat).handLeft() * WORLD_SCALE - w / 2.0 : handLeft(player, seat, viewer, players);
        double left = handX;
        // Side hands stand edge-on to the camera, so project visible glass faces onto the cloth in front.
        double revealZ = rail - thickness(w) / 2 - 2.5 - w * ratio / 2;

        for (int index = 0; index < player.hand().size(); index++) {
            int tile = player.hand().get(index);
            if (index == player.hand().size() - 1 && player.drawn() != top.skyeyefast.mchjong.engine.Tile.ABSENT)
                handX += RiichiTableScene.DRAW_GAP * WORLD_SCALE;
            double fraction = deal == null ? 1 : deal.dealProgress(seat, index, now);
            if (fraction > 0) {
                if (fraction < 1) dealTile(tile, side, handX + w / 2.0, rail, player.exposed() || layHandsOpen, fraction);
                else if (player.exposed() || layHandsOpen) tile(tile, side, handX + w / 2.0, rail, w, false, false, false, 0);
                else {
                    boolean glass = glassTile.test(tile);
                    mesh.standing(tile, side, handX + w / 2.0, rail, w, glass);
                    if (glass && tile >= 0) mesh.face(tile, side, handX + w / 2.0, revealZ, w);
                }
            }
            handX += w;
        }
        if (player.exposed() && handX > left)
            exposedHands[seat] = area(side, left, handX, rail - w * ratio / 2, rail + w * ratio / 2, thickness(w));
        melds(seat, player);
        norths(seat, player);
    }

    private void norths(int seat, TableBoardState.Seat player) {
        int side = side(seat);
        if (publicAreas.containsKey(seat)) {
            var positions = publicAreas.get(seat).flowers();
            for (int i = 0; i < positions.size(); i++) {
                var pos = positions.get(i);
                publicTile(player.norths().get(i), side, pos.x * WORLD_SCALE, pos.z * WORLD_SCALE, tileWidth, false, false, false, false);
            }
            return;
        }
        double x = -meldCorner(side) + tileWidth * ratio + 5;
        double z = outerRail(side);
        for (int tile : player.norths()) {
            publicTile(tile, side, x + tileWidth / 2, z, tileWidth, false, false, false, false);
            x += tileWidth;
        }
    }
    private void dealTile(int tile, int side, double x, double z, boolean open, double fraction) {
        int first = mesh.size();
        boolean glass = glassTile.test(tile);
        if (open) mesh.tile(tile, 0, 0, 0, tileWidth, fraction < .45, false, false, 0, glass);
        else mesh.standing(fraction < .45 && !glass ? -1 : tile, 0, 0, 0, tileWidth, glass);
        double progress = ImmersiveMotion.smooth(fraction);
        double startX = holeWall ? 0 : 170;
        double startZ = holeWall ? 0 : z - 75;
        mesh.transformFrom(first, v -> {
            double sourceZ = open ? v.z() : tileWidth * ratio / 2 - v.h();
            double sourceH = open ? v.h() : thickness(tileWidth) / 2 + v.z();
            return vertex(side, startX + (x - startX) * progress + v.x(),
                startZ + sourceZ + (z + v.z() - startZ - sourceZ) * progress,
                sourceH + (v.h() - sourceH) * progress + Math.sin(Math.PI * fraction) * 24);
        });
    }

    private void melds(int seat, TableBoardState.Seat player) {
        int side = side(seat);
        double w = tileWidth;
        boolean left = ClientVariantDefinitions.get(player.variant()).usesChinesePublicArea();
        double x = (left ? -1 : 1) * meldCorner(side);
        double z = outerRail(side);
        int group = 0;
        for (var meldLayout : layouts(player, seat, viewer, players)) {
            if (publicAreas.containsKey(seat)) {
                var origin = publicAreas.get(seat).melds().get(group++);
                x = origin.x * WORLD_SCALE;
                z = origin.z * WORLD_SCALE;
            }
            double span = meldLayout.width() * w / dimensions.width();
            if (!left) x -= span;
            for (var part : meldLayout.parts()) {
                double scale = publicAreas.containsKey(seat) ? WORLD_SCALE : w / (double) dimensions.width();
                double px = x + part.x() * scale;
                double pz = z + part.z() * scale;
                publicTile(part.tile(), side, px, pz, w, part.back(), part.sideways(), false, false);
            }
            x += left ? span + 5 : -5;
        }
    }

    static double meldCorner(int side) { return (side % 2 == 0 ? 510 : 425) - 3; }

    static double outerRail(int side) {
        return (side % 2 == 0 ? 425 : 510) - 3 - scaled(TileDimensions.SMALL).height() * WORLD_SCALE / 2;
    }

    static double handLeft(TableBoardState.Seat player, int seat, int viewer, int players) {
        int side = TableBoard.side(seat, viewer, players);
        double w = dimensions(player.variant()).width() * WORLD_SCALE;
        double handWidth = player.hand().size() * w + (player.drawn() != top.skyeyefast.mchjong.engine.Tile.ABSENT ? RiichiTableScene.DRAW_GAP * WORLD_SCALE : 0);
        if (ClientVariantDefinitions.get(player.variant()).usesChinesePublicArea()) {
            var layouts = layouts(player, seat, viewer, players);
            return (player.customLayout()
                ? ChineseTableLayout.freePlayPublicArea(layouts, player.norths().size(), player.hand().size(),
                    player.exposed(), side, new ArrayList<>(), dimensions(player.variant()),
                    player.concealedHandSize())
                : ChineseTableLayout.publicArea(layouts, player.norths().size(), player.hand().size(),
                    player.drawn() != top.skyeyefast.mchjong.engine.Tile.ABSENT, player.exposed(), side, new ArrayList<>(),
                    dimensions(player.variant()), player.variant())).handLeft() * WORLD_SCALE - w / 2;
        }
        double meldLeft = meldCorner(side);
        for (var meldLayout : layouts(player, seat, viewer, players)) meldLeft -= meldLayout.width() * WORLD_SCALE + 5;
        return Math.min(-handWidth / 2.0, meldLeft - 18 - handWidth);
    }

    static double discardSourceX(TableBoardState.Seat player, int seat, int viewer, int players, int tile, boolean tsumogiri) {
        int index = player.hand().indexOf(tile);
        // Hidden identities remain unknown; a draw still has a public end-of-hand position.
        boolean drawnEnd = tsumogiri && player.drawn() != top.skyeyefast.mchjong.engine.Tile.ABSENT;
        if (index < 0 && (drawnEnd || player.hand().stream().anyMatch(id -> id >= 0)))
            index = RiichiTableScene.hiddenDiscardSlot(player.hand(), player.drawn(), tsumogiri);
        double slot = index >= 0 ? index + .5 : player.hand().size() / 2.0;
        return handLeft(player, seat, viewer, players) + slot * dimensions(player.variant()).width() * WORLD_SCALE
            + (drawnEnd ? RiichiTableScene.DRAW_GAP * WORLD_SCALE : 0);
    }

    private void river(TableBoardState view, int seat, int suppressed) {
        var river = view.seats().get(seat).river().stream().filter(d -> !d.called()).toList();
        var grid = riverPositions.get(seat);
        boolean standing = !view.seats().get(seat).exposed() && !view.layHandsOpen();
        for (int i = 0; i < river.size(); i++) {
            int row = i / 6, start = row * 6;
            var discard = river.get(i);
            double width = discard.riichi() ? tileWidth * ratio : tileWidth;
            double depth = discard.riichi() ? tileWidth : tileWidth * ratio;
            double x = grid != null ? grid.get(start).x * WORLD_SCALE - tileWidth / 2 : -3 * tileWidth;
            for (int j = start; j < i; j++) x += river.get(j).riichi() ? tileWidth * ratio : tileWidth;
            double z = grid != null
                ? grid.get(start).z * WORLD_SCALE - (tileWidth * ratio - depth) / 2
                : riverStart + row * tileWidth * ratio + depth / 2;
            rivers.put(discard.tile(), new RiverPose(side(seat), x + width / 2, z, standing));
            if (discard.tile() == suppressed) continue;
            boolean focus = view.focus() != null && view.focus().tile() == discard.tile();
            boolean actionHighlight = focus || view.markTedashi() && !discard.tsumogiri();
            if (actionHighlight)
                mesh.flat(side(seat), x - 2, z - depth / 2 - 2, x + width + 2, z + depth / 2 + 2, .2, MahjongUi.GOLD);
            publicTile(discard.tile(), side(seat), x + width / 2, z, tileWidth, false, discard.riichi(),
                view.dimTsumogiri() && discard.tsumogiri(), actionHighlight);
        }
    }

    TableProjection.Point point(int tile) {
        var pose = rivers.get(tile);
        return pose == null ? null : TableProjection.seat(pose.side(), pose.x(), pose.z(), 0);
    }

    /** The moving tile lands using exactly the river's solid, camera and material. */
    void discard( int tile, TableHand.Point source, int sourceWidth,
                 double opponentX, boolean tsumogiri, boolean riichi, double fraction) {
        var target = rivers.get(tile);
        if (target == null) return;
        tile(tile, 0, 0, 0, tileWidth, false, riichi, false, 0);
        mesh.transformFrom(0, java.util.function.UnaryOperator.identity());
        double progress = ImmersiveMotion.smooth(fraction);
        double angle = riichi ? Math.PI / 2 * ImmersiveMotion.smooth((fraction - .65) / .35) : 0;
        mesh.paint( v -> {
            double localX = riichi ? v.z() : v.x(), localZ = riichi ? -v.x() : v.z();
            double x = localX * Math.cos(angle) - localZ * Math.sin(angle);
            double z = localX * Math.sin(angle) + localZ * Math.cos(angle);
            if (source == null) {
                double handZ = publicAreas.isEmpty() ? outerRail(target.side()) : ChineseTableLayout.handZ(dimensions) * WORLD_SCALE;
                double startH = target.standing() ? tileWidth * ratio * .55 : 0;
                double cx = opponentX + (target.x() - opponentX) * progress;
                double cz = handZ + (target.z() - handZ) * progress;
                double ch = startH * (1 - progress) + Math.sin(Math.PI * Math.clamp(fraction, 0, 1)) * (tsumogiri ? 20 : 42);
                return TableProjection.seat(target.side(), cx + x, cz + z, ch + v.h());
            }
            var end = TableProjection.seat(target.side(), target.x() + x, target.z() + z, v.h());
            double scale = sourceWidth / (double) tileWidth;
            var start = new TableProjection.Point((float) (source.x() + localX * scale),
                (float) (source.y() + localZ * scale + (thickness(tileWidth) - v.h())
                    / thickness(tileWidth) * Math.max(2, sourceWidth / 8)));
            return ImmersiveMotion.interpolate(start, end, progress, fraction, tsumogiri);
        }, face -> {
            double depth = 0;
            for (var v : face.vertices()) {
                double localX = riichi ? v.z() : v.x(), localZ = riichi ? -v.x() : v.z();
                double x = localX * Math.cos(angle) - localZ * Math.sin(angle);
                double z = localX * Math.sin(angle) + localZ * Math.cos(angle);
                var world = vertex(target.side(), target.x() + x, target.z() + z, v.h());
                depth += .694 * world.z() + .72 * world.h();
            }
            return depth / 4;
        }, false);
    }

    private void tile(int tile, int side, double x, double z, double width, boolean back, boolean sideways, boolean dim, double h) {
        mesh.tile(tile, side, x, z, width, back, sideways, dim, h, glassTile.test(tile));
    }
}
