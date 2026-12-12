package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.Tile;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

/** The viewer sits at the bottom. Each other player faces the center of the felt. */
final class TableBoard extends Gui {
    private TableBoard() {}

    static void draw(TableScreen screen, TableView view, int bottom, int mouseX, int mouseY) {
        var game = view.game();
        int players = game.seats().size();
        int cx = screen.width / 2, cy = (bottom + 30) / 2;
        int badge = Math.min(91, (screen.width - 174) / 2);
        int halfHeight = Math.min(cy - 32, cx - badge - 20);
        int halfWidth = Math.min(cx - badge - 17, halfHeight * 3 / 2);
        int handSize = Math.min(18, halfHeight / 6);
        int rows = 1;
        for (var seat : game.seats()) rows = Math.max(rows, Math.ceilDiv(seat.river().size(), 6));
        // Six discards and one sideways declaration fit along each edge of the center.
        int size = Math.max(3, Math.min(16, (halfHeight - handSize * 3 / 2 - 3) * 4 / (13 + 6 * rows)));
        int radius = size * 13 / 4 + 1;
        int previewSeat = -1, previewIndex = -1;
        plaque(cx - radius, cy - radius, 2 * radius, 2 * radius, false);
        if (game.focus() >= 0) {
            int focus = Math.min(25, (radius - 3) * 4 / 3);
            TableScreen.tile(game.focus(), cx - focus / 2, cy - focus * 3 / 4, focus);
        } else {
            centered(I18n.format("replay.mchjong.wall"), cx, cy - 10, 2 * radius - 5, IVORY);
            centered(Integer.toString(game.remaining()), cx, cy + 2, 2 * radius - 5, GOLD);
        }
        for (int i = 0; i < players; i++) {
            var seat = game.seats().get(i);
            int side = SeatTiles.side(i, view.viewer(), players);
            boolean vertical = side == 1 || side == 3;
            int distance = vertical ? halfWidth : halfHeight;
            int span = vertical ? 2 * halfHeight : 2 * (halfWidth - handSize * 3 / 2 - 2);
            GlStateManager.pushMatrix();
            GlStateManager.translate(cx, cy, 0);
            GlStateManager.rotate(-90 * side, 0, 0, 1);
            int localX = mouseX - cx, localY = mouseY - cy;
            for (int turn = 0; turn < side; turn++) {
                int oldX = localX;
                localX = -localY;
                localY = oldX;
            }
            SeatTiles.draw(seat, i, view.viewer(), players, view.variant(),
                -span / 2, distance - handSize * 3 / 2, span, handSize, false);
            if (game.turn() == i) drawRect(2 - radius, radius - 2, radius - 2, radius, GOLD);
            int x = 0;
            for (int n = 0; n < seat.river().size(); n++) {
                if (n % 6 == 0) x = 1 - radius;
                int id = seat.river().get(n);
                int y = radius + 2 + n / 6 * (size * 3 / 2);
                boolean sideways = id == seat.sideways();
                boolean hover = localX >= x && localX < x + (sideways ? size * 3 / 2 : size)
                    && localY >= y + (sideways ? size / 2 : 0) && localY < y + size * 3 / 2;
                if (hover) {
                    previewSeat = i;
                    previewIndex = n;
                }
                x += SeatTiles.tile(id, x, y, size, sideways, hover || id == game.focus());
            }
            GlStateManager.popMatrix();

            int left = side == 0 || side == 3 ? 12 : screen.width - badge - 12;
            int top = side == 0 ? bottom - 33 : side == 2 ? 32 : cy - 15;
            plaque(left, top, badge, 30, side == 0);
            String name = view.members().get(i).seated() ? screen.name(i) : "(" + screen.name(i) + ")";
            int color = game.turn() == i ? GOLD : IVORY;
            centered(name, left + badge / 2, top + 5, badge - 8, color);
            if (game.dealer() == i) TableScreen.tile(Tile.id(Tile.EAST, 0, false), left + 5, top + 14, 9);
            centered(Long.toString(seat.points()), left + badge / 2, top + 17, badge - 30, color);
        }
        if (previewSeat >= 0) preview(game.seats().get(previewSeat), previewIndex, cx, cy, mouseY);
    }

    private static void preview(TableView.Seat seat, int index, int cx, int cy, int mouseY) {
        int start = index / 6 * 6;
        int end = Math.min(start + 6, seat.river().size());
        int span = (end - start) * 22 + (seat.river().subList(start, end).contains(seat.sideways()) ? 11 : 0);
        int x = cx - span / 2;
        int y = mouseY < cy ? cy + 8 : cy - 41;
        plaque(x - 5, y - 5, span + 10, 43, false);
        for (int i = start; i < end; i++) {
            int id = seat.river().get(i);
            x += SeatTiles.tile(id, x, y, 22, id == seat.sideways(), i == index);
        }
    }
}
