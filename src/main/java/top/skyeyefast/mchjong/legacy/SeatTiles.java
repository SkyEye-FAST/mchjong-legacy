package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.Tile;

/** Tile arrangements shared by the live table and replay viewer. */
final class SeatTiles {
    private SeatTiles() {}

    static int draw(TableView.Seat seat, int owner, int viewer, int players, String variant,
                     int x, int y, int space, int size, boolean reveal) {
        var game = MahjongVariant.valueOf(variant.toUpperCase(java.util.Locale.ROOT));
        boolean stacked = game == MahjongVariant.RIICHI || game == MahjongVariant.SICHUAN;
        List<Integer> hand = owner == viewer && !reveal ? List.of() : seat.hand();
        int halves = 2 * (hand.size() + seat.extras().size());
        int gap = 3;
        int groups = (hand.isEmpty() ? 0 : 1) + (seat.extras().isEmpty() ? 0 : 1) + seat.melds().size();
        boolean hasStack = false;
        for (var meld : seat.melds()) {
            boolean added = stacked && meld.type() == Meld.Type.ADDED_QUAD;
            hasStack |= added;
            halves += 2 * (meld.tiles().size() - (added ? 1 : 0)) + (meld.closed() ? 0 : 1);
        }
        int h = size * 3 / 2;
        int w = Math.min(hasStack ? h / 2 : size, 2 * (space - gap * Math.max(0, groups - 1)) / Math.max(1, halves));
        if (!reveal) x += (space - w * halves / 2 - gap * Math.max(0, groups - 1)) / 2;
        int top = y + h - w * 3 / 2;
        if (!hand.isEmpty()) {
            TableScreen.line(hand, x, top, space, w, game);
            x += hand.size() * w + gap;
        }
        if (!seat.extras().isEmpty()) {
            TableScreen.line(seat.extras(), x, top, space, w, game);
            x += seat.extras().size() * w + gap;
        }
        for (var meld : seat.melds()) {
            int direction = Math.floorMod(side(meld.fromSeat(), viewer, players) - side(owner, viewer, players), 4);
            x = meld(meld, direction, stacked, reveal, x, top, w, game) + gap;
        }
        return x;
    }

    // In three-player games the seat across from the viewer is vacant.
    static int side(int seat, int viewer, int players) {
        return TableBoard.side(seat, viewer, players);
    }

    private static int meld(Meld meld, int direction, boolean stacked, boolean reveal, int x, int y, int w,
                            MahjongVariant variant) {
        if (meld.closed()) {
            for (int i = 0; i < meld.tiles().size(); i++) {
                boolean back = stacked && !reveal && (i == 0 || i == 3);
                TableScreen.tile(back ? Tile.HIDDEN : meld.tiles().get(i), x, y, w, variant);
                x += w;
            }
            return x;
        }
        var tiles = new ArrayList<>(meld.tiles());
        int added = stacked && meld.type() == Meld.Type.ADDED_QUAD ? tiles.removeLast() : Tile.ABSENT;
        tiles.remove(Integer.valueOf(meld.calledTile()));
        tiles.sort(Tile.ORDER);
        int called = direction == 3 ? 0 : direction == 2 ? 1 : stacked ? 2 : tiles.size();
        tiles.add(called, meld.calledTile());
        for (int i = 0; i < tiles.size(); i++) {
            boolean rotated = i == called;
            if (rotated && added != Tile.ABSENT) tile(added, x, y - w, w, true, false, variant);
            x += tile(tiles.get(i), x, y, w, rotated, false, variant);
        }
        return x;
    }

    static int meldWidth(MeldLayout layout, int tileW) {
        return (int) Math.ceil(layout.width() * tileW / layout.dimensions().width());
    }

    static int drawMeld(MeldLayout layout, int x, int y, int tileW, MahjongVariant variant) {
        double scale = tileW / (double) layout.dimensions().width();
        int tileH = tileW * 3 / 2;
        for (var part : layout.parts()) {
            int id = part.back() ? Tile.HIDDEN : part.tile();
            double cx = x + part.x() * scale;
            double cy = y + tileH / 2.0 + part.z() * scale;
            if (part.sideways()) {
                int left = (int) Math.round(cx - tileH / 2.0);
                int top = (int) Math.round(cy - tileW / 2.0);
                GlStateManager.pushMatrix();
                GlStateManager.translate(left + tileH, top, 0);
                GlStateManager.rotate(90, 0, 0, 1);
                TableScreen.tile(id, 0, 0, tileW, variant);
                GlStateManager.popMatrix();
            } else {
                int left = (int) Math.round(cx - tileW / 2.0);
                int top = (int) Math.round(cy - tileH / 2.0);
                TableScreen.tile(id, left, top, tileW, variant);
            }
        }
        return x + meldWidth(layout, tileW);
    }

    static void river(TableView.Seat seat, int x, int y, int space, int size, MahjongVariant variant) {
        int halves = seat.river().size() * 2 + (seat.sideways() == Tile.ABSENT ? 0 : 1);
        int w = Math.min(size, space * 2 / Math.max(1, halves));
        for (int id : seat.river()) x += tile(id, x, y, w, id == seat.sideways(), false, variant);
    }

    static int tile(int id, int x, int y, int w, boolean sideways, boolean highlight, MahjongVariant variant) {
        int h = w * 3 / 2;
        int span = sideways ? h : w;
        if (sideways) y += h - w;
        if (highlight) Gui.drawRect(x - 1, y - 1, x + span, y + (sideways ? w : h) + 1, MahjongUi.GOLD);
        if (sideways) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x + h, y, 0);
            GlStateManager.rotate(90, 0, 0, 1);
            TableScreen.tile(id, 0, 0, w, variant);
            GlStateManager.popMatrix();
        } else TableScreen.tile(id, x, y, w, variant);
        return span;
    }
}
