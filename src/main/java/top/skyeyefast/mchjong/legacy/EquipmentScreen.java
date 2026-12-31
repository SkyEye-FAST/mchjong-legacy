package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.ArrayList;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;
import net.minecraft.inventory.Slot;

/** Equipment summary around the native table equipment slots, matching the main mod layout. */
final class EquipmentScreen extends GuiContainer {
    private static final int PANEL_WIDTH = 300;
    private static final int AUTOMATIC_HEIGHT = 220;
    private static final int ORDINARY_HEIGHT = 193;
    private static final int TOGGLE_Y = 188;
    private static final int TOGGLE_WIDTH = 140;
    private static final String[] OPTIONS = {"storage.mchjong.physical_payments", "storage.mchjong.alternate_boxes"};
    private final EquipmentContainer menu;

    EquipmentScreen(EquipmentContainer container) {
        super(container);
        menu = container;
        xSize = PANEL_WIDTH;
        ySize = container.automatic ? AUTOMATIC_HEIGHT : ORDINARY_HEIGHT;
    }

    private int control(int x, int y) {
        if (!menu.automatic || y < guiTop + TOGGLE_Y || y >= guiTop + TOGGLE_Y + 20) return -1;
        if (x >= guiLeft + 7 && x < guiLeft + 7 + TOGGLE_WIDTH) return 0;
        if (!menu.enabled(2) && x >= guiLeft + 153 && x < guiLeft + 153 + TOGGLE_WIDTH) return 1;
        return -1;
    }

    private boolean isLockedExtraBox(Slot slot) {
        return slot != null && menu.automatic && !menu.hasMagazine()
            && (slot.slotNumber == 2 || slot.slotNumber == 3);
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        int control = control(x, y);
        if (button == 0 && control != -1) {
            MahjongUi.playClick();
            mc.playerController.sendEnchantPacket(menu.windowId, control);
            return;
        }
        super.mouseClicked(x, y, button);
    }

    @Override public void drawScreen(int x, int y, float partialTicks) {
        drawDefaultBackground();
        super.drawScreen(x, y, partialTicks);
        Slot hovered = getSlotUnderMouse();
        if (hovered != null && isLockedExtraBox(hovered)) {
            var lines = new ArrayList<String>();
            if (hovered.getHasStack()) lines.addAll(getItemToolTip(hovered.getStack()));
            lines.add(I18n.format("storage.mchjong.box_requires_magazine"));
            drawHoveringText(lines, x, y);
        } else if (hovered != null && menu.automatic && hovered.slotNumber == 4
                && hovered.getHasStack() && menu.extraBoxesOccupied()) {
            var lines = new ArrayList<>(getItemToolTip(hovered.getStack()));
            lines.add(I18n.format("storage.mchjong.magazine_in_use"));
            drawHoveringText(lines, x, y);
        } else {
            renderHoveredToolTip(x, y);
        }
        int control = control(x, y);
        if (control >= 0) drawHoveringText(fontRenderer.listFormattedStringToWidth(
            I18n.format(OPTIONS[control] + ".description"), Math.min(235, width - 34)), x, y);
    }

    @Override protected void drawGuiContainerBackgroundLayer(float partialTicks, int x, int y) {
        MahjongUi.panel(guiLeft, guiTop, xSize, ySize);
        for (var slot : inventorySlots.inventorySlots) {
            int left = guiLeft + slot.xPos, top = guiTop + slot.yPos;
            boolean locked = isLockedExtraBox(slot);
            if (locked) {
                drawRect(left - 1, top - 1, left + 17, top + 17, 0x55060f11);
                MahjongUi.outline(left - 1, top - 1, 18, 18, 0x552e4547);
            } else {
                MahjongUi.groove(left - 1, top - 1, 18, 18, false, false);
            }
        }
        if (menu.automatic) {
            drawToggle(0, guiLeft + 7, x, y);
            if (!menu.enabled(2)) drawToggle(1, guiLeft + 153, x, y);
        }
    }

    private void drawToggle(int index, int left, int mouseX, int mouseY) {
        boolean on = menu.enabled(index);
        String caption = I18n.format("settings.mchjong.toggle", I18n.format(OPTIONS[index]),
            I18n.format(on ? "options.on" : "options.off"));
        MahjongUi.button(left, guiTop + TOGGLE_Y, TOGGLE_WIDTH, 20, caption,
            on ? MahjongUi.Style.SELECTED : MahjongUi.Style.TILE, control(mouseX, mouseY) == index);
    }

    @Override protected void drawGuiContainerForegroundLayer(int x, int y) {
        boolean automatic = menu.automatic;
        boolean requiresGlass = menu.enabled(2);
        String title = I18n.format(automatic ? "tile.mchjong.automatic_mahjong_table.name" : "tile.mchjong.mahjong_table.name");
        MahjongUi.centered(title, PANEL_WIDTH / 2, 10, PANEL_WIDTH - 24, MahjongUi.IVORY);
        int active = menu.activeBox();
        int glass = menu.glassBox();
        if (automatic) {
            boolean hasMagazine = menu.hasMagazine();
            for (int box = 0; box < 4; box++) {
                Slot target = inventorySlots.getSlot(box);
                int centerX = 32 + box * 48;
                MahjongUi.centered(I18n.format("storage.mchjong.box", box + 1), centerX, 23, 46, MahjongUi.MUTED);
                if (box < 2 || hasMagazine) renderBoxStatus(active == box || glass == box, target.getHasStack(), centerX);
            }
            Slot mag = inventorySlots.getSlot(4);
            MahjongUi.centered(I18n.format("item.mchjong.box_magazine.name"), 246, 23, 92, MahjongUi.MUTED);
            boolean installed = mag.getHasStack();
            MahjongUi.centered(I18n.format(installed ? "storage.mchjong.installed" : "storage.mchjong.empty"),
                246, 57, 92, installed ? MahjongUi.POSITIVE : MahjongUi.MUTED);
        } else {
            for (int box = 0; box < 2; box++) {
                Slot target = inventorySlots.getSlot(box);
                int centerX = target.xPos + 8;
                MahjongUi.centered(I18n.format("storage.mchjong.box", box + 1), centerX, 23, 46, MahjongUi.MUTED);
                renderBoxStatus(active == box || glass == box, target.getHasStack(), centerX);
            }
            renderDevice(2, "item.mchjong.electronic_scorer.name", !requiresGlass);
            renderDevice(3, "item.mchjong.tile_bag.name", requiresGlass);
        }
        boolean bagMissing = !automatic && requiresGlass && !inventorySlots.getSlot(3).getHasStack();
        String status = !menu.hasCloth() ? "storage.mchjong.no_cloth" : active < 0 ? "storage.mchjong.no_set"
            : bagMissing ? "storage.mchjong.no_tile_bag" : "storage.mchjong.ready";
        boolean ready = menu.hasCloth() && active >= 0 && !bagMissing;
        MahjongUi.centered(I18n.format(status), PANEL_WIDTH / 2, 79, PANEL_WIDTH - 24,
            ready ? MahjongUi.POSITIVE : MahjongUi.GOLD);
        fontRenderer.drawString(I18n.format("container.inventory"), 69, 94, MahjongUi.MUTED);
    }

    private void renderDevice(int slotIndex, String nameKey, boolean used) {
        Slot slot = inventorySlots.getSlot(slotIndex);
        int centerX = slot.xPos + 8;
        MahjongUi.centered(I18n.format(nameKey), centerX, 23, 92, MahjongUi.MUTED);
        String key = !slot.getHasStack() ? "storage.mchjong.empty" : used ? "storage.mchjong.active" : "storage.mchjong.installed";
        MahjongUi.centered(I18n.format(key), centerX, 57, 92, slot.getHasStack() ? MahjongUi.POSITIVE : MahjongUi.MUTED);
    }

    private void renderBoxStatus(boolean working, boolean hasItem, int centerX) {
        String key = working ? "storage.mchjong.active" : hasItem ? "storage.mchjong.stored" : "storage.mchjong.empty";
        MahjongUi.centered(I18n.format(key), centerX, 57, 46, working ? MahjongUi.POSITIVE : MahjongUi.MUTED);
    }
}
