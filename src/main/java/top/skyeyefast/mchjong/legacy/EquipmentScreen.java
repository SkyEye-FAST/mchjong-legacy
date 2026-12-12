package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;

final class EquipmentScreen extends GuiContainer {
    EquipmentScreen(EquipmentContainer container) {
        super(container);
        ySize = 160;
    }

    @Override public void drawScreen(int x, int y, float partialTicks) {
        drawDefaultBackground();
        super.drawScreen(x, y, partialTicks);
        renderHoveredToolTip(x, y);
    }

    @Override protected void drawGuiContainerBackgroundLayer(float partialTicks, int x, int y) {
        MahjongUi.panel(guiLeft, guiTop, xSize, ySize);
        for (var slot : inventorySlots.inventorySlots) {
            int left = guiLeft + slot.xPos, top = guiTop + slot.yPos;
            drawRect(left - 1, top - 1, left + 17, top + 17, 0xff887552);
            drawRect(left, top, left + 16, top + 16, 0xff20382e);
        }
    }

    @Override protected void drawGuiContainerForegroundLayer(int x, int y) {
        drawCenteredString(fontRenderer, I18n.format("item.mchjong.mahjong_box.name"), 39, 14, 0xffffd476);
        drawCenteredString(fontRenderer, I18n.format("item.mchjong.dice.name"), 118, 14, 0xffffd476);
        var lines = fontRenderer.listFormattedStringToWidth(I18n.format("legacy.mchjong.dice_count"), 156);
        int top = 62 - lines.size() * 5;
        for (String line : lines) {
            drawCenteredString(fontRenderer, line, 88, top, 0xfff9efd4);
            top += 10;
        }
    }
}
