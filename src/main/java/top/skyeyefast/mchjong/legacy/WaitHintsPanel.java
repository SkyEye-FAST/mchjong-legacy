package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.legacy.RiichiDrawReveal.Rect;

/** On-demand wait display above the private hand, shown while convenience hints apply. */
final class WaitHintsPanel extends Gui {
    static final int WIDTH = 20, HEIGHT = 16;

    /** The pop-up, its tile step and its tile width. */
    record Layout(int x, int y, int width, int height, int step, int tileWidth, int columns) {}

    private final TableScreen screen;
    private List<TableView.Wait> waits = List.of();
    private Layout popup;
    private boolean open;

    WaitHintsPanel(TableScreen screen) { this.screen = screen; }

    void clear() { waits = List.of(); popup = null; open = false; }

    /** Draws the mark at {@code x}, {@code y}; the pop-up follows with {@link #drawPopup} once everything else is drawn. */
    void draw(List<TableView.Wait> next, int x, int y, int left, int right, int bottom, int top) {
        waits = next;
        popup = layout(right, left, top, bottom, next.size());
        open = popup != null && screen.hintTarget(x, y, WIDTH, HEIGHT);
        if (popup == null) return;
        int centerX = x + 10, centerY = y + 8;
        for (int dy = -7; dy <= 7; dy++) {
            int half = 7 - Math.abs(dy);
            drawRect(centerX - half, centerY + dy, centerX + half + 1, centerY + dy + 1, open ? GOLD : 0xff2c6254);
            if (half > 1) drawRect(centerX - half + 1, centerY + dy, centerX + half, centerY + dy + 1, 0xff1f4d42);
        }
        drawRect(centerX, centerY - 3, centerX + 1, centerY + 1, GOLD);
        drawRect(centerX, centerY + 3, centerX + 1, centerY + 4, GOLD);
    }

    Rect popupBounds() { return open ? new Rect(popup.x(), popup.y(), popup.width(), popup.height()) : null; }

    static Layout layout(int right, int left, int top, int bottom, int count) {
        if (count == 0) return null;
        int available = right - left;
        int columns = Math.min(count, (available - 12) / 12);
        if (columns < 1) return null;
        int rows = (count + columns - 1) / columns;
        int step = Math.min(20, (available - 12) / columns);
        float ratio = TileDimensions.LARGE.ratio();
        int tileWidth = Math.min(step - 4, (int) (((bottom - top - 20) / rows - 12) / ratio));
        if (tileWidth < 5) return null;
        int height = rows * (Math.round(tileWidth * ratio) + 12) + 20;
        int width = Math.max(Math.min(112, available), columns * step + 12);
        return new Layout(left + (available - width) / 2, bottom - height, width, height, step, tileWidth, columns);
    }

    void drawPopup(MahjongVariant variant) {
        if (!open) return;
        var font = Minecraft.getMinecraft().fontRenderer;
        var box = popup;
        groove(box.x(), box.y(), box.width(), box.height(), false, false);
        String heading = I18n.format("hints.mchjong.waits", waits.stream().mapToInt(TableView.Wait::remaining).sum());
        text(heading, box.x() + 6, box.y() + 5, box.width() - 12, GOLD, true);
        int tileWidth = box.tileWidth(), tileHeight = Math.round(tileWidth * TileDimensions.LARGE.ratio());
        for (int index = 0; index < waits.size(); index++) {
            var wait = waits.get(index);
            int x = box.x() + 6 + index % box.columns() * box.step();
            int y = box.y() + 17 + index / box.columns() * (tileHeight + 12);
            TableScreen.tile(Tile.id(wait.kind(), 0, false), x, y, tileWidth, variant);
            centered(Integer.toString(wait.remaining()), x + tileWidth / 2, y + 3 + tileHeight, box.step(),
                wait.remaining() == 0 ? NEGATIVE : IVORY);
        }
    }
}
