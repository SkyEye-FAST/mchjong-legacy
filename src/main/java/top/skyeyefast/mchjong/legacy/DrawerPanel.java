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
        boolean scored = view.freePlay() == null && view.game() != null;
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
            if (hover && value == medium.reserveValue()) {
                screen.hint(I18n.format(sticks ? "sticks.mchjong.bust_reserve" : "cards.mchjong.debt_reserve"));
            }
        }
        int mid = width / 2;
        if (quantity > 1) screen.button(mid - 112, 79, 23, "-", Style.TILE, () -> quantity--);
        if (quantity < available) screen.button(mid + 89, 79, 23, "+", Style.TILE, () -> quantity++);
        drawCenteredString(font, I18n.format("legacy.mchjong.payment",
            drawer.values().get(column) * Math.min(quantity, available)), mid, 84, GOLD);
        if (drawer.reserve() && drawer.values().get(column) == medium.reserveValue()) {
            screen.button(width - 91, 79, 75, I18n.format("legacy.mchjong.claim"), Style.TILE,
                () -> send(view, view.viewer(), column, 1));
            if (screen.hovering(width - 91, 79, 75, 19)) {
                screen.hint(I18n.format(sticks ? "sticks.mchjong.bust_reserve" : "cards.mchjong.debt_reserve"));
            }
        }
        int rows = drawer.holdings().size() + (sticks ? 1 : 0);
        int row = Math.min(32, (height - 134) / rows);
        long ownPhysical = view.viewer() >= 0 && view.viewer() < drawer.holdings().size()
            ? drawer.holdings().get(view.viewer()) : 0;
        long ownScore = scored && view.viewer() >= 0 && view.viewer() < view.game().seats().size()
            ? view.game().seats().get(view.viewer()).points() : ownPhysical;
        for (int i = 0; i < rows; i++) {
            int target = i, y = 102 + i * row;
            boolean centre = i == drawer.holdings().size();
            boolean own = i == view.viewer();
            long physical = centre ? 1000L * drawer.centre() : drawer.holdings().get(i);
            long balance = centre ? physical : medium.displayScore(physical);
            String label = centre ? I18n.format("free_play.mchjong.drawer_centre") : screen.name(i);
            groove(12, y, width - 24, row - 1, own, false);
            font.drawStringWithShadow(font.trimStringToWidth(label, mid - 36), 17, y + row / 2 - 4, IVORY);
            if (!centre && scored && i < view.game().seats().size()) {
                long score = view.game().seats().get(i).points();
                long scoreBal = medium.displayScore(score);
                font.drawStringWithShadow(balance + " / " + scoreBal, mid - 13, y + row / 2 - 4,
                    physical == score ? POSITIVE : GOLD);
                if (screen.hovering(12, y, width - 160, row - 1)) {
                    screen.hint(I18n.format(sticks ? "sticks.mchjong.balance" : "cards.mchjong.balance"));
                }
            } else {
                font.drawStringWithShadow(Long.toString(balance), mid - 13, y + row / 2 - 4, GOLD);
            }
            if (centre && drawer.centre() > 0) {
                screen.button(width - 91, height - 29, 75, I18n.format("legacy.mchjong.claim"), Style.TILE,
                    () -> send(view, view.viewer(), drawer.values().indexOf(1000), 1));
            }
            int payX = width - 70;
            if (!own && available > 0 && (!centre || drawer.values().get(column) == 1000)) {
                screen.button(payX, y, 54, I18n.format("legacy.mchjong.pay"), Style.PRIMARY,
                    () -> send(view, target, column, quantity));
            }
            if (!own && !centre && scored && i < view.game().seats().size()) {
                long targetScore = view.game().seats().get(i).points();
                long owed = Math.min(ownPhysical - ownScore, targetScore - physical);
                if (owed > 0 && owed <= Integer.MAX_VALUE) {
                    int payable = PaymentDrawers.maxPayable(drawer.values(), drawer.counts(), (int) owed);
                    if (payable > 0) {
                        String exactLabel = I18n.format("sticks.mchjong.pay_exact");
                        int ew = Math.max(54, font.getStringWidth(exactLabel) + 12);
                        int ex = payX - ew - 4;
                        screen.button(ex, y, ew, exactLabel, Style.PRIMARY,
                            () -> send(view, target, -1, payable));
                        if (screen.hovering(ex, y, ew, 19)) {
                            screen.hint(I18n.format("sticks.mchjong.pay_exact_amount", medium.displayScore(payable)));
                        }
                    }
                }
            }
        }
        screen.button(mid - 42, height - 29, 84, I18n.format("gui.back"), Style.TILE, back);
    }
}
