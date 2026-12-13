package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import top.skyeyefast.mchjong.engine.PaymentMedium;

final class DrawerPanel extends Gui {
    private final TableScreen screen;
    private int column = -1;
    private int quantity = 1;

    DrawerPanel(TableScreen screen) { this.screen = screen; }

    private void send(TableView view, int target, int slot, int amount) {
        TableNetwork.choose(screen.inventorySlots.windowId, view.incarnation(), TableNetwork.Kind.PAYMENT,
            view.drawers().revision(), target, List.of(slot, amount));
        quantity = 1;
    }

    void draw(TableView view, Runnable back) {
        var mc = Minecraft.getMinecraft();
        var font = mc.fontRenderer;
        var drawer = view.drawers();
        var medium = drawer.medium();
        boolean sticks = medium == PaymentMedium.POINT_STICKS;
        int width = screen.width, height = screen.height;
        int columns = drawer.values().size();
        int cell = (width - 24) / columns;
        if (column < 0 || column >= columns) column = drawer.values().getFirst() < 0 && columns > 1 ? 1 : 0;
        int available = drawer.counts().get(column);
        quantity = Math.max(1, Math.min(quantity, available));
        drawCenteredString(font, I18n.format(sticks ? "sticks.mchjong.title" : "cards.mchjong.drawer",
            view.viewer() + 1), width / 2, 13, GOLD);
        for (int i = 0; i < columns; i++) {
            int slot = i, x = 12 + i * cell, amount = drawer.counts().get(i);
            int value = drawer.values().get(i);
            boolean hover = screen.target(x, 31, cell - 2, 43, () -> { column = slot; quantity = 1; });
            groove(x, 31, cell - 2, 43, column == i, hover);
            int w = sticks ? Math.min(96, cell - 8) : 32, h = sticks ? w / 12 : 20;
            GlStateManager.color(1, 1, 1, 1);
            mc.getTextureManager().bindTexture(new ResourceLocation("mchjong:textures/"
                + (sticks ? "point_stick/" : "scoring_card/") + value + ".png"));
            drawModalRectWithCustomSizedTexture(x + (cell - w) / 2, 44 - h / 2, 0, 0, w, h, w, h);
            drawCenteredString(font, value + " ×" + amount, x + cell / 2, 59, amount > 0 ? IVORY : 0xffaaa499);
        }
        int mid = width / 2;
        if (quantity > 1) screen.button(mid - 112, 79, 23, "-", Style.TILE, () -> quantity--);
        if (quantity < available) screen.button(mid + 89, 79, 23, "+", Style.TILE, () -> quantity++);
        drawCenteredString(font, I18n.format("legacy.mchjong.payment",
            drawer.values().get(column) * Math.min(quantity, available)), mid, 84, GOLD);
        if (drawer.reserve() && drawer.values().get(column) == medium.reserveValue())
            screen.button(width - 91, 79, 75, I18n.format("legacy.mchjong.claim"), Style.TILE,
                () -> send(view, view.viewer(), column, 1));
        int rows = drawer.holdings().size() + (sticks ? 1 : 0);
        int row = Math.min(32, (height - 134) / rows);
        for (int i = 0; i < rows; i++) {
            int target = i, y = 102 + i * row;
            boolean centre = i == drawer.holdings().size();
            boolean own = i == view.viewer();
            long balance = centre ? 1000L * drawer.centre() : medium.displayScore(drawer.holdings().get(i));
            String label = centre ? I18n.format("free_play.mchjong.drawer_centre") : screen.name(i);
            groove(12, y, width - 24, row - 1, own, false);
            font.drawStringWithShadow(font.trimStringToWidth(label, mid - 36), 17, y + row / 2 - 4, IVORY);
            font.drawStringWithShadow(Long.toString(balance), mid - 13, y + row / 2 - 4, GOLD);
            if (centre && drawer.centre() > 0) {
                screen.button(width - 91, height - 29, 75, I18n.format("legacy.mchjong.claim"), Style.TILE,
                    () -> send(view, view.viewer(), drawer.values().indexOf(1000), 1));
            }
            if (!own && available > 0 && (!centre || drawer.values().get(column) == 1000)) {
                screen.button(width - 70, y, 54, I18n.format("legacy.mchjong.pay"), Style.PRIMARY,
                    () -> send(view, target, column, quantity));
            }
        }
        screen.button(mid - 42, height - 29, 84, I18n.format("gui.back"), Style.TILE, back);
    }
}
