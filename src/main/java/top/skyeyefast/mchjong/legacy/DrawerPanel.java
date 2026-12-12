package top.skyeyefast.mchjong.legacy;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import top.skyeyefast.mchjong.engine.PaymentMedium;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

final class DrawerPanel extends Gui {
    private static final int IVORY = 0xfff9efd4;
    private static final int GOLD = 0xffffd476;
    private final TableScreen screen;
    private int column;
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
        var table = view.freePlay();
        var medium = VariantDefinitions.freePlayProfile(table.profileId()).orElseThrow().medium();
        boolean sticks = medium == PaymentMedium.POINT_STICKS;
        int width = screen.width, height = screen.height;
        int columns = drawer.values().size();
        int cell = (width - 24) / columns;
        int start = view.viewer() * columns;
        if (column >= columns) column = 0;
        int available = drawer.counts().get(start + column);
        quantity = Math.max(1, Math.min(quantity, available));
        drawCenteredString(font, I18n.format(sticks ? "sticks.mchjong.title" : "cards.mchjong.drawer",
            view.viewer() + 1), width / 2, 13, GOLD);
        for (int i = 0; i < columns; i++) {
            int slot = i, x = 12 + i * cell, amount = drawer.counts().get(start + i);
            int value = drawer.values().get(i);
            boolean hover = screen.target(x, 31, cell - 2, 43, () -> { column = slot; quantity = 1; });
            drawRect(x, 31, x + cell - 2, 74, column == i ? 0xff8b4134 : hover ? 0xff376f60 : 0xff0c241f);
            int w = sticks ? Math.min(96, cell - 8) : 32, h = sticks ? w / 12 : 20;
            GlStateManager.color(1, 1, 1, 1);
            mc.getTextureManager().bindTexture(new ResourceLocation("mchjong:textures/"
                + (sticks ? "point_stick/" : "scoring_card/") + value + ".png"));
            drawModalRectWithCustomSizedTexture(x + (cell - w) / 2, 44 - h / 2, 0, 0, w, h, w, h);
            drawCenteredString(font, value + " ×" + amount, x + cell / 2, 59, amount > 0 ? IVORY : 0xffaaa499);
        }
        int mid = width / 2;
        if (quantity > 1) screen.button(mid - 112, 79, 23, "-", IVORY, () -> quantity--);
        if (quantity < available) screen.button(mid + 89, 79, 23, "+", IVORY, () -> quantity++);
        drawCenteredString(font, I18n.format("legacy.mchjong.payment",
            drawer.values().get(column) * Math.min(quantity, available)), mid, 84, GOLD);
        int rows = table.seatCount() + (sticks ? 1 : 0);
        int row = Math.min(32, (height - 134) / rows);
        for (int i = 0; i < rows; i++) {
            int target = i, y = 102 + i * row;
            boolean centre = i == table.seatCount();
            boolean own = i == view.viewer();
            long balance = centre ? 1000L * table.centreSticks() : medium.displayScore(table.holdings().get(i));
            String label = centre ? I18n.format("free_play.mchjong.drawer_centre") : screen.name(i);
            drawRect(12, y, width - 12, y + row - 1, own ? 0xff74352e : 0xcc091e1b);
            font.drawStringWithShadow(font.trimStringToWidth(label, mid - 36), 17, y + row / 2 - 4, IVORY);
            font.drawStringWithShadow(Long.toString(balance), mid - 13, y + row / 2 - 4, GOLD);
            if (centre && table.centreSticks() > 0) {
                screen.button(width - 91, height - 29, 75, I18n.format("legacy.mchjong.claim"), IVORY,
                    () -> send(view, view.viewer(), drawer.values().indexOf(1000), 1));
            }
            if (!own && available > 0 && (!centre || drawer.values().get(column) == 1000)) {
                screen.button(width - 70, y, 54, I18n.format("legacy.mchjong.pay"), GOLD,
                    () -> send(view, target, column, quantity));
            }
        }
        screen.button(mid - 42, height - 29, 84, I18n.format("gui.back"), IVORY, back);
    }
}
