package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Items;

/** Buttons dispatch vanilla container actions. Selection alone does not consume a dye. */
final class BoxScreen extends GuiContainer {
    private final BoxContainer box;
    private int preset;

    BoxScreen(BoxContainer box) {
        super(box);
        this.box = box;
        xSize = 248;
        ySize = 232;
    }

    @Override public void drawScreen(int x, int y, float partialTicks) {
        drawDefaultBackground();
        super.drawScreen(x, y, partialTicks);
        renderHoveredToolTip(x, y);
    }

    @Override protected void drawGuiContainerBackgroundLayer(float partialTicks, int x, int y) {
        MahjongUi.panel(guiLeft, guiTop, xSize, ySize);
        for (var slot : inventorySlots.inventorySlots) {
            MahjongUi.groove(guiLeft + slot.xPos - 1, guiTop + slot.yPos - 1, 18, 18, false, false);
        }
        int count = box.contents.tileCount();
        drawCenteredString(fontRenderer, I18n.format(count == 1 ? "box.mchjong.tiles.one" : "box.mchjong.tiles.other", count),
            guiLeft + 90, guiTop + 8, MahjongUi.GOLD);
        drawCenteredString(fontRenderer, I18n.format("box.mchjong.dye_storage"), guiLeft + 214, guiTop + 82, MahjongUi.GOLD);
        var reagent = box.contents.getStackInSlot(BoxInventory.REAGENT).getItem();
        String action = reagent == Equipment.UNDO ? "undo_dye_back" : reagent == Items.DYE ? "dye_back" : "apply";
        button(0, I18n.format("box.mchjong.fill_tiles"), x, y);
        button(1, I18n.format("box.mchjong.preset_choice", I18n.format("preset.mchjong." + Equipment.PRESETS.get(preset))), x, y);
        button(2, I18n.format("box.mchjong." + action), x, y);
        drawCenteredString(fontRenderer, I18n.format("item.mchjong.dice.name"), guiLeft + 190, guiTop + 111, MahjongUi.GOLD);
    }

    private void button(int index, String label, int x, int y) {
        int left = guiLeft + 176, top = guiTop + 13 + index * 22;
        MahjongUi.button(left, top, 66, 19, label, MahjongUi.Style.TILE,
            x >= left && x < left + 66 && y >= top && y < top + 19);
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        if (button == 0 && x >= guiLeft + 176 && x < guiLeft + 242) {
            int offset = y - guiTop - 13;
            if (offset >= 0 && offset < 66 && offset % 22 < 19) {
                int control = offset / 22;
                if (control == 1) preset = (preset + 1) % Equipment.PRESETS.size();
                else {
                    var reagent = box.contents.getStackInSlot(BoxInventory.REAGENT).getItem();
                    int action = control == 0 ? 1 : reagent == Equipment.UNDO || reagent == Items.DYE ? 0 : preset + 2;
                    mc.playerController.sendEnchantPacket(box.windowId, action);
                }
                return;
            }
        }
        super.mouseClicked(x, y, button);
    }
}
