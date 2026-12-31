package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.minecraft.util.math.Vec3d;
import top.skyeyefast.mchjong.legacy.ChineseTableScene.Area;
import top.skyeyefast.mchjong.legacy.ChineseTableScene.Piece;
import top.skyeyefast.mchjong.engine.FreePlayProfile;
import top.skyeyefast.mchjong.engine.FreePlayView;
import top.skyeyefast.mchjong.engine.FreePlayWallLayout;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Tile;

/** Shared 3D geometry and board projection for free play tables. */
final class FreePlayTableScene {
    private static final int MAX_REPEAT_STICKS = 8;
    private static AccessoryMesh markerStickMesh;

    private FreePlayTableScene() {}

    static Vec3d markerTilePosition(int dealer, TileDimensions dimensions) {
        double cornerX = TableGeometry.FELT_HALF_WIDTH - dimensions.width() / 2.0 - .02;
        double cornerZ = TableGeometry.FELT_HALF_WIDTH - dimensions.height() / 2.0 - .02;
        return TableGeometry.orient(cornerX, TableGeometry.FELT_Y + dimensions.depth() / 2.0, cornerZ, dealer);
    }

    static void renderMarkerSticks(int dealer, int repeatCount, TileDimensions dimensions) {
        int sticks = Math.min(MAX_REPEAT_STICKS, Math.max(0, repeatCount));
        if (sticks <= 0) return;
        if (markerStickMesh == null) markerStickMesh = new AccessoryMesh(false, 100);
        double cornerX = TableGeometry.FELT_HALF_WIDTH - dimensions.width() / 2.0 - .02;
        double cornerZ = TableGeometry.FELT_HALF_WIDTH - dimensions.height() / 2.0 - .02;
        float halfLength = .11f * .65f;
        float halfWidth = .011f;
        float height = .012f;
        float lengthScale = halfLength / .35f;
        float widthScale = halfWidth / .03f;
        float heightScale = height / .025f;
        for (int i = 0; i < sticks; i++) {
            int row = i % 4;
            int layer = i / 4;
            double stickX = cornerX - dimensions.width() / 2.0 - .02 - halfLength;
            double stickZ = cornerZ + dimensions.height() / 2.0 - .015 - row * (halfWidth * 2 + .004);
            var stickPos = TableGeometry.orient(stickX, .001 + layer * (height + .002), stickZ, dealer);
            net.minecraft.client.renderer.GlStateManager.pushMatrix();
            net.minecraft.client.renderer.GlStateManager.translate(stickPos.x, stickPos.y, stickPos.z);
            net.minecraft.client.renderer.GlStateManager.rotate(dealer * 90f, 0, 1, 0);
            net.minecraft.client.renderer.GlStateManager.scale(lengthScale, heightScale, widthScale);
            MahjongTableRenderer.draw(markerStickMesh, Equipment.Material.OAK, -1);
            net.minecraft.client.renderer.GlStateManager.popMatrix();
        }
    }
    static TileDimensions dimensions(FreePlayProfile profile) {
        return ClientVariantDefinitions.get(profile.variant()).tileDimensions();
    }
    static int wallRemaining(FreePlayView view) {
        int remaining = 0;
        for (int tile : view.wall()) if (tile != Tile.ABSENT) remaining++;
        return remaining;
    }

    static long seatScore(FreePlayView view, FreePlayProfile profile, int seat) {
        long raw = view.holdings().isEmpty() ? profile.startingBalance() : view.holdings().get(seat);
        return profile.medium().displayScore(raw);
    }

    static List<Piece> build(FreePlayView view, FreePlayProfile profile, List<FreePlayView.HandTile> handOrder,
                             boolean console) {
        var dimensions = dimensions(profile);
        double width = dimensions.width(), height = dimensions.height(), depth = dimensions.depth();
        int seatCount = view.seatCount();
        int tileCount = view.wall().size();

        var riverPieces = new ArrayList<Piece>();
        var riverBounds = new ArrayList<ChineseTableLayout.Bounds>();
        double riverLeft = -Math.max(TableIndicator.HALF_WIDTH - width / 2.0, 2.5 * width);
        double riverNear = Math.max(TableIndicator.HALF_WIDTH, 2 * width + height) + height / 2.0 + .005;
        for (int seat = 0; seat < seatCount; seat++) {
            var river = view.seats().get(seat).river();
            double riverX = riverLeft;
            for (int i = 0; i < river.size(); i++) {
                if (i % 6 == 0) riverX = riverLeft;
                int row = i / 6;
                var discard = river.get(i);
                double extra = discard.sideways() ? height - width : 0;
                double x = riverX + extra / 2.0;
                double z = riverNear + row * height - extra / 2.0;
                riverPieces.add(piece(dimensions, discard.tile(), seat, Area.RIVER, discard.index(),
                    x, depth / 2.0, z, discard.sideways() ? 90 : 0, true, false));
                riverBounds.add(ChineseTableLayout.box(x, z, discard.sideways() ? height : width,
                    discard.sideways() ? width : height, seat));
                riverX += width + extra;
            }
        }

        var result = new ArrayList<Piece>(tileCount);
        var rails = new TiltedWallLayout[seatCount];
        for (int slot = 0; slot < tileCount; slot++) {
            int tile = view.wall().get(slot);
            if (tile == Tile.ABSENT) continue;
            int side = FreePlayWallLayout.sideOfSlot(seatCount, tileCount, slot);
            int column = FreePlayWallLayout.stackOfSlot(seatCount, tileCount, slot);
            boolean upper = FreePlayWallLayout.layerOfSlot(slot) == FreePlayWallLayout.UPPER;
            var rail = rails[side];
            if (rail == null) {
                int stacks = FreePlayWallLayout.stacks(seatCount, tileCount, side);
                rails[side] = rail = TiltedWallLayout.compact(stacks, width, height);
            }
            var pos = rail.position(column);
            boolean faceDown = tile == Tile.HIDDEN;
            var base = piece(dimensions, tile, side, Area.WALL, slot,
                pos.x, (upper ? 1.5 : .5) * depth, pos.z, rail.yaw(), true, faceDown);
            result.add(new Piece(tile, side, Area.WALL, slot,
                ChineseTableLayout.clearOfRivers(base.position(), base.yaw(), riverBounds, dimensions),
                base.yaw(), true, faceDown, dimensions));
        }

        var occupied = new ArrayList<ChineseTableLayout.Bounds>();
        for (var wallPiece : result) {
            occupied.add(ChineseTableLayout.bounds(wallPiece.position(), wallPiece.yaw(), wallPiece.flat(), dimensions));
        }
        occupied.add(new ChineseTableLayout.Bounds(Vec3d.ZERO, 0, 2 * TableIndicator.HALF_WIDTH, 2 * TableIndicator.HALF_WIDTH));
        occupied.addAll(riverBounds);

        double handZ = ChineseTableLayout.handZ(dimensions);
        for (int seat = 0; seat < seatCount; seat++) {
            var player = view.seats().get(seat);
            boolean revealed = player.revealed();
            var melds = new ArrayList<MeldLayout>(player.melds().size());
            for (var meld : player.melds()) {
                melds.add(MeldLayout.freePlay(meld, seat, revealed, dimensions));
            }
            var orderedHand = seat == view.viewerSeat() && handOrder != null
                ? handOrder
                : player.hand();
            int handCount = player.handCount();
            var publicArea = ChineseTableLayout.freePlayPublicArea(melds, player.flowers().size(), handCount, revealed,
                seat, occupied, dimensions, view.handSize());

            if (seat == view.viewerSeat() || revealed) {
                for (int i = 0; i < orderedHand.size(); i++) {
                    var handTile = orderedHand.get(i);
                    result.add(piece(dimensions, handTile.tile(), seat, Area.HAND, handTile.index(),
                        publicArea.handLeft() + i * width, (revealed ? depth : height) / 2.0, handZ, 0, revealed, false));
                }
            } else {
                for (int i = 0; i < handCount; i++) {
                    result.add(piece(dimensions, Tile.HIDDEN, seat, Area.HAND, i,
                        publicArea.handLeft() + i * width, height / 2.0, handZ, 0, false, false));
                }
            }

            for (int group = 0; group < melds.size(); group++) {
                var layout = melds.get(group);
                var origin = publicArea.melds().get(group);
                for (int index = 0; index < layout.parts().size(); index++) {
                    var part = layout.parts().get(index);
                    result.add(piece(dimensions, part.tile(), seat, Area.MELD, group * 4 + index,
                        origin.x + part.x(), depth / 2.0, origin.z + part.z(), part.sideways() ? 90 : 0, true, part.back()));
                }
            }
            for (int index = 0; index < player.flowers().size(); index++) {
                var origin = publicArea.flowers().get(index);
                var flower = player.flowers().get(index);
                result.add(piece(dimensions, flower.tile(), seat, Area.FLOWER, flower.index(),
                    origin.x, depth / 2.0, origin.z, 0, true, false));
            }
        }
        result.addAll(riverPieces);
        result.addAll(looseTiles(view, dimensions, console));
        return List.copyOf(result);
    }

    private static List<Piece> looseTiles(FreePlayView view, TileDimensions dimensions, boolean console) {
        if (view.looseCount() <= 0) return List.of();
        int tileCount = view.wall().size();
        int seatCount = view.seatCount();
        double depth = dimensions.depth();
        var cells = new ArrayList<Vec3d>(72);
        for (int row = 0; row < 6; row++) {
            for (int column = 0; column < 12; column++) {
                double x = (column - 5.5) * .12, z = (row - 2.5) * .19;
                if (!console || !TableIndicator.overlapsConsole(x, z, dimensions, 25, 0, .005)) {
                    cells.add(new Vec3d(x, 0, z));
                }
            }
        }
        var result = new ArrayList<Piece>(view.looseCount());
        long seed = view.shuffled() ? 3109L : 0L;
        int stride = looseStride(tileCount);
        int placed = 0;
        for (int index = 0; index < tileCount && placed < view.looseCount(); index++) {
            int side = FreePlayWallLayout.sideOfSlot(seatCount, tileCount, index);
            if ((view.builtSides() & (1 << side)) != 0) continue;
            int slot = (int) ((long) index * stride % tileCount);
            var cell = cells.get(slot % cells.size());
            int layer = slot / cells.size();
            var random = new Random(index * 193L + seed);
            result.add(new Piece(Tile.HIDDEN, side, Area.LOOSE, index,
                new Vec3d(cell.x, TableGeometry.FELT_Y + depth / 2.0 + layer * depth, cell.z),
                (random.nextFloat() - .5f) * 50, true, true, dimensions));
            placed++;
        }
        return result;
    }

    private static int looseStride(int tileCount) {
        if (tileCount <= 1) return 1;
        // Keep 53 for built-in sizes while ensuring every index lands on a distinct slot for multiples of 53.
        int stride = 53;
        while (gcd(stride, tileCount) != 1) stride++;
        return stride;
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int next = a % b;
            a = b;
            b = next;
        }
        return a;
    }

    static TableBoardState boardState(FreePlayView view, FreePlayProfile profile, List<FreePlayView.HandTile> handOrder) {
        var dimensions = dimensions(profile);
        int seatCount = view.seatCount();
        var seats = new ArrayList<TableBoardState.Seat>(seatCount);
        for (int seat = 0; seat < seatCount; seat++) {
            var player = view.seats().get(seat);
            boolean revealed = player.revealed();
            List<Integer> hand;
            if (seat == view.viewerSeat() && handOrder != null) {
                hand = handOrder.stream().map(FreePlayView.HandTile::tile).toList();
            } else if (seat == view.viewerSeat() || revealed) {
                hand = player.hand().stream().map(FreePlayView.HandTile::tile).toList();
            } else {
                hand = Collections.nCopies(player.handCount(), Tile.HIDDEN);
            }
            var customMelds = new ArrayList<MeldLayout>(player.melds().size());
            var boardMelds = new ArrayList<MeldLayout>(player.melds().size());
            for (var meld : player.melds()) {
                customMelds.add(MeldLayout.freePlay(meld, seat, revealed, dimensions));
                boardMelds.add(MeldLayout.freePlay(meld, seat, revealed, dimensions,
                    source -> TableBoard.side(source, view.viewerSeat(), seatCount)));
            }
            var river = new ArrayList<TableBoardState.Discard>(player.river().size());
            for (var discard : player.river()) {
                river.add(new TableBoardState.Discard(discard.tile(), false, discard.sideways(), false));
            }
            var flowers = player.flowers().stream().map(FreePlayView.Flower::tile).toList();
            seats.add(new TableBoardState.Seat(seatScore(view, profile, seat), hand, Tile.ABSENT, List.of(),
                river, flowers, revealed, profile.variant(), customMelds, boardMelds, view.handSize()));
        }
        boolean riichi = profile.variant() == MahjongVariant.RIICHI;
        var markers = view.markers();
        int sticks = riichi ? view.centreSticks() : 0;
        return new TableBoardState(view.viewerSeat(), seatCount, markers.dealer(), markers.roundWind() * seatCount,
            riichi ? markers.repeatCount() : -1, sticks, -1, wallRemaining(view),
            // Free play has no claim window, so no discard waits for a response.
            seats, null,
            false, false, false, 0, sticks);
    }

    private static Piece piece(TileDimensions dimensions, int tile, int seat, Area area, int index,
                               double x, double height, double z, float yaw, boolean flat, boolean back) {
        return new Piece(tile, seat, area, index, TableGeometry.orient(x, TableGeometry.FELT_Y + height, z, seat),
            seat * 90 + yaw, flat, back, dimensions);
    }
}
