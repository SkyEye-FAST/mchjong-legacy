package top.skyeyefast.mchjong.legacy;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Tile;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

/** On-demand wait display button and popup for all scored variants when convenience hints apply. */
final class WaitHintsPanel extends Gui {
    private final TableScreen screen;
    private int btnX, btnY, btnW, btnH;
    private boolean visible;

    WaitHintsPanel(TableScreen screen) { this.screen = screen; }

    void draw(TableView view, List<TableView.Wait> waits, MahjongVariant variant, int right, int y, boolean dealing, int mouseX, int mouseY) {
        if (waits == null || waits.isEmpty() || dealing) {
            visible = false;
            return;
        }
        visible = true;
        String label = "?";
        btnW = 20;
        btnH = 19;
        btnX = right - btnW;
        btnY = y;
        boolean hovered = mouseX >= btnX && mouseX < btnX + btnW && mouseY >= btnY && mouseY < btnY + btnH;
        button(btnX, btnY, btnW, btnH, label, Style.TILE, hovered);
        if (!hovered) return;
        drawPopup(waits, variant, mouseX, mouseY);
    }

    int widthIfVisible() { return visible ? btnW : 0; }

    private void drawPopup(List<TableView.Wait> waits, MahjongVariant variant, int mouseX, int mouseY) {
        var font = Minecraft.getMinecraft().fontRenderer;
        int total = 0;
        for (var wait : waits) total += wait.remaining();
        String heading = I18n.format("hints.mchjong.waits", total);
        int tileW = 14;
        int tileH = Math.round(tileW * TileDimensions.LARGE.ratio());
        int step = 18;
        int cols = Math.min(waits.size(), Math.max(1, (screen.width - 28) / step));
        int rows = (waits.size() + cols - 1) / cols;
        int boxW = Math.max(font.getStringWidth(heading) + 12, cols * step + 10);
        int boxH = rows * (tileH + 12) + 20;
        int x = Math.clamp(mouseX - boxW / 2, 6, Math.max(6, screen.width - boxW - 6));
        int y = Math.clamp(btnY - boxH - 4, 6, Math.max(6, screen.height - boxH - 6));
        groove(x, y, boxW, boxH, false, false);
        font.drawStringWithShadow(heading, x + 6, y + 5, GOLD);
        for (int i = 0; i < waits.size(); i++) {
            var wait = waits.get(i);
            int tx = x + 6 + (i % cols) * step;
            int ty = y + 17 + (i / cols) * (tileH + 12);
            TableScreen.tile(Tile.id(wait.kind(), 0, false), tx, ty, tileW, variant);
            String count = Integer.toString(wait.remaining());
            font.drawStringWithShadow(count, tx + (tileW - font.getStringWidth(count)) / 2,
                ty + tileH + 2, wait.remaining() == 0 ? NEGATIVE : IVORY);
        }
    }
}
