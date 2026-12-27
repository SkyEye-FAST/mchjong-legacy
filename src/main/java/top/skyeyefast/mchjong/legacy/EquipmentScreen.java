package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;

final class EquipmentScreen extends GuiContainer {
    private static final String[] OPTIONS = {"storage.mchjong.physical_payments", "storage.mchjong.alternate_boxes"};
    private final EquipmentContainer menu;

    EquipmentScreen(EquipmentContainer container) {
        super(container);
        menu = container;
        ySize = 180;
    }

    private int control(int x, int y) {
        int offset = y - guiTop - 43;
        if (!menu.automatic || x < guiLeft + 62 || x >= guiLeft + 170 || offset < 0 || offset >= 48
                || offset % 24 >= 20) return -1;
        return offset / 24;
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        int control = control(x, y);
        if (button == 0 && control != -1) {
            if (control == 1 && menu.enabled(2)) return;
            mc.playerController.sendEnchantPacket(menu.windowId, control);
            return;
        }
        super.mouseClicked(x, y, button);
    }

    @Override public void drawScreen(int x, int y, float partialTicks) {
        drawDefaultBackground();
        super.drawScreen(x, y, partialTicks);
        renderHoveredToolTip(x, y);
        int control = control(x, y);
        if (control >= 0) drawHoveringText(fontRenderer.listFormattedStringToWidth(
            I18n.format(OPTIONS[control] + ".description"), Math.min(235, width - 34)), x, y);
    }

    @Override protected void drawGuiContainerBackgroundLayer(float partialTicks, int x, int y) {
        MahjongUi.panel(guiLeft, guiTop, xSize, ySize);
        for (var slot : inventorySlots.inventorySlots) {
            int left = guiLeft + slot.xPos, top = guiTop + slot.yPos;
            MahjongUi.groove(left - 1, top - 1, 18, 18, false, false);
        }
        if (menu.automatic) for (int i = 0; i < OPTIONS.length; i++) {
            boolean locked = i == 1 && menu.enabled(2);
            boolean on = !locked && menu.enabled(i);
            String caption = I18n.format(OPTIONS[i]) + ": " + I18n.format(on ? "options.on" : "options.off");
            MahjongUi.button(guiLeft + 62, guiTop + 43 + 24 * i, 108, 20, caption,
                locked ? MahjongUi.Style.DISABLED : on ? MahjongUi.Style.SELECTED : MahjongUi.Style.TILE,
                !locked && control(x, y) == i);
        }
    }

    @Override protected void drawGuiContainerForegroundLayer(int x, int y) {
        boolean automatic = menu.automatic;
        drawCenteredString(fontRenderer, I18n.format("item.mchjong.mahjong_box.name"), automatic ? 39 : 33, 8, MahjongUi.GOLD);
        String accessory = automatic ? "item.mchjong.box_magazine.name" : "item.mchjong.dice.name";
        drawCenteredString(fontRenderer, I18n.format(accessory), automatic ? 128 : 100, 8, MahjongUi.GOLD);
        if (!automatic) {
            drawCenteredString(fontRenderer, I18n.format("item.mchjong.tile_bag.name"), 150, 8, MahjongUi.GOLD);
        }
        drawCenteredString(fontRenderer, I18n.format("item.mchjong.table_cloth.name"), 39, 40, MahjongUi.GOLD);
        if (!automatic)
            drawCenteredString(fontRenderer, I18n.format("item.mchjong.electronic_scorer.name"), 118, 40, MahjongUi.GOLD);
        if (automatic) return;
        var lines = fontRenderer.listFormattedStringToWidth(I18n.format("legacy.mchjong.dice_count"), 156);
        int top = 82 - lines.size() * 5;
        for (String line : lines) {
            drawCenteredString(fontRenderer, line, 88, top, 0xfff9efd4);
            top += 10;
        }
    }
}
