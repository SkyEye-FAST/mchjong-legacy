package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.ArrayList;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Items;
import net.minecraft.inventory.Slot;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.util.text.TextFormatting;
import top.skyeyefast.mchjong.config.PresetArchives;

/** Dedicated compartments and server-authorized face printing matching the main mod layout. */
final class BoxScreen extends GuiContainer {
    private static final int PANEL_WIDTH = 304;
    private static final int PANEL_HEIGHT = 234;
    private static final int RIGHT_X = 204;
    private static final int RIGHT_W = 90;
    private final BoxContainer box;
    private int preset;
    private int backPreset;

    BoxScreen(BoxContainer box) {
        super(box);
        this.box = box;
        xSize = PANEL_WIDTH;
        ySize = PANEL_HEIGHT;
        var first = box.contents.firstTile();
        if (!first.isEmpty() && Equipment.face(first) >= 0) {
            int index = Equipment.PRESETS.indexOf(Equipment.preset(first));
            if (index >= 0) preset = index;
            int bIndex = Equipment.BACK_PRESETS.indexOf(Equipment.backPreset(first));
            if (bIndex >= 0) backPreset = bIndex;
        }
    }

    private boolean isCarrier(Slot slot) {
        return slot != null && slot.slotNumber >= BoxInventory.SIZE && slot.getSlotIndex() == box.ownerSlot;
    }

    private boolean isPrinting() {
        var item = box.contents.getStackInSlot(BoxInventory.REAGENT).getItem();
        return item == Equipment.DYE || item == Equipment.CREATIVE_DYE;
    }

    private boolean isDyeing() {
        var item = box.contents.getStackInSlot(BoxInventory.REAGENT).getItem();
        return item == Items.DYE || item == Equipment.UNDO;
    }

    private int targetDyeColor() {
        var reagent = box.contents.getStackInSlot(BoxInventory.REAGENT);
        if (reagent.getItem() == Equipment.UNDO) return -1;
        return EnumDyeColor.byDyeDamage(reagent.getMetadata()).getMetadata();
    }

    private boolean over(int rx, int ry, int w, int h, int mx, int my) {
        int left = guiLeft + rx, top = guiTop + ry;
        return mx >= left && mx < left + w && my >= top && my < top + h;
    }

    @Override public void drawScreen(int x, int y, float partialTicks) {
        drawDefaultBackground();
        super.drawScreen(x, y, partialTicks);
        Slot hovered = getSlotUnderMouse();
        if (hovered != null && isCarrier(hovered) && mc.player.inventory.getItemStack().isEmpty()) {
            var lines = new ArrayList<>(getItemToolTip(hovered.getStack()));
            lines.add(TextFormatting.GOLD + I18n.format("box.mchjong.locked"));
            drawHoveringText(lines, x, y);
        } else {
            renderHoveredToolTip(x, y);
        }
    }

    @Override protected void drawGuiContainerBackgroundLayer(float partialTicks, int x, int y) {
        MahjongUi.panel(guiLeft, guiTop, xSize, ySize);
        drawRect(guiLeft + 197, guiTop + 23, guiLeft + 198, guiTop + 111, 0xff405c5e);
        drawRect(guiLeft + 197, guiTop + 141, guiLeft + 198, guiTop + ySize - 8, 0xff405c5e);
        drawRect(guiLeft + RIGHT_X, guiTop + 119, guiLeft + RIGHT_X + RIGHT_W, guiTop + 120, 0xff405c5e);
        for (var slot : inventorySlots.inventorySlots) {
            MahjongUi.groove(guiLeft + slot.xPos - 1, guiTop + slot.yPos - 1, 18, 18, isCarrier(slot), false);
        }
        boolean canFill = box.canFillTiles();
        MahjongUi.button(guiLeft + RIGHT_X, guiTop + 56, RIGHT_W, 18, I18n.format("box.mchjong.fill_tiles"),
            canFill ? MahjongUi.Style.TILE : MahjongUi.Style.DISABLED,
            canFill && over(RIGHT_X, 56, RIGHT_W, 18, x, y));
        if (isPrinting()) {
            String presetName = I18n.format("preset.mchjong." + Equipment.PRESETS.get(preset));
            MahjongUi.button(guiLeft + RIGHT_X, guiTop + 134, RIGHT_W, 18,
                I18n.format("box.mchjong.preset_choice", presetName), MahjongUi.Style.TILE,
                over(RIGHT_X, 134, RIGHT_W, 18, x, y));
            String backName = ClientPresets.label(PresetArchives.Kind.BACK, Equipment.BACK_PRESETS.get(backPreset));
            MahjongUi.button(guiLeft + RIGHT_X, guiTop + 170, RIGHT_W, 18,
                I18n.format("box.mchjong.back_choice", backName), MahjongUi.Style.TILE,
                over(RIGHT_X, 170, RIGHT_W, 18, x, y));
            boolean canApply = box.contents.canPrint(Equipment.PRESETS.get(preset), Equipment.BACK_PRESETS.get(backPreset));
            MahjongUi.button(guiLeft + RIGHT_X, guiTop + 197, RIGHT_W, 20,
                I18n.format("box.mchjong.apply"),
                canApply ? MahjongUi.Style.PRIMARY : MahjongUi.Style.DISABLED,
                canApply && over(RIGHT_X, 197, RIGHT_W, 20, x, y));
        } else if (isDyeing()) {
            boolean undo = box.contents.getStackInSlot(BoxInventory.REAGENT).getItem() == Equipment.UNDO;
            boolean canDye = box.contents.canDye(targetDyeColor());
            MahjongUi.button(guiLeft + RIGHT_X, guiTop + 143, RIGHT_W, 20,
                I18n.format(undo ? "box.mchjong.undo_dye_back" : "box.mchjong.dye_back"),
                canDye ? MahjongUi.Style.PRIMARY : MahjongUi.Style.DISABLED,
                canDye && over(RIGHT_X, 143, RIGHT_W, 20, x, y));
        }
    }

    @Override protected void drawGuiContainerForegroundLayer(int x, int y) {
        fontRenderer.drawString(I18n.format("item.mchjong.mahjong_box.name"), 14, 10, MahjongUi.IVORY);
        fontRenderer.drawString(I18n.format("box.mchjong.supply_storage"), 10, 111, MahjongUi.MUTED);
        MahjongUi.centered(I18n.format("item.mchjong.dice.name"), 184, 111, 40, MahjongUi.MUTED);
        fontRenderer.drawString(I18n.format("container.inventory"), 14, 140, MahjongUi.MUTED);

        int tiles = box.contents.tileCount();
        int supplies = box.contents.supplyCount();
        var set = box.contents.detectedSet();
        fontRenderer.drawString(I18n.format(tiles == 1 ? "box.mchjong.tiles.one" : "box.mchjong.tiles.other", tiles),
            RIGHT_X, 22, MahjongUi.IVORY);
        fontRenderer.drawString(I18n.format(supplies == 1 ? "box.mchjong.supplies.one" : "box.mchjong.supplies.other", supplies),
            RIGHT_X, 33, MahjongUi.MUTED);
        String setLabel = set != null
            ? I18n.format(set.sanma() ? "box.mchjong.sanma_set" : "box.mchjong.set",
                I18n.format(set.redFives().translationKey()))
            : I18n.format("box.mchjong.incomplete");
        fontRenderer.drawString(fontRenderer.trimStringToWidth(setLabel, RIGHT_W),
            RIGHT_X, 44, set != null ? MahjongUi.POSITIVE : MahjongUi.GOLD);

        fontRenderer.drawString(I18n.format("box.mchjong.dye_storage"), RIGHT_X, 77, MahjongUi.IVORY);
        var reagent = box.contents.getStackInSlot(BoxInventory.REAGENT);
        if (!reagent.isEmpty()) {
            String cost = I18n.format(reagent.getItem() == Equipment.CREATIVE_DYE
                ? "box.mchjong.unlimited" : "box.mchjong.dye_cost");
            fontRenderer.drawString(fontRenderer.trimStringToWidth(cost, 68), 226, 94, MahjongUi.MUTED);
        }

        if (isPrinting()) {
            fontRenderer.drawString(I18n.format("box.mchjong.preset"), RIGHT_X, 123, MahjongUi.IVORY);
            fontRenderer.drawString(fontRenderer.trimStringToWidth(I18n.format("box.mchjong.back_title"), RIGHT_W),
                RIGHT_X, 158, MahjongUi.IVORY);
        } else if (isDyeing()) {
            fontRenderer.drawString(fontRenderer.trimStringToWidth(reagent.getDisplayName(), RIGHT_W),
                RIGHT_X, 129, MahjongUi.IVORY);
        } else {
            int row = 131;
            for (String line : fontRenderer.listFormattedStringToWidth(I18n.format("box.mchjong.insert_dye"), RIGHT_W)) {
                fontRenderer.drawString(line, RIGHT_X, row, MahjongUi.MUTED);
                row += 10;
            }
        }
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        if (button == 0) {
            if (box.canFillTiles() && over(RIGHT_X, 56, RIGHT_W, 18, x, y)) {
                MahjongUi.playClick();
                mc.playerController.sendEnchantPacket(box.windowId, 1);
                return;
            }
            if (isPrinting()) {
                if (over(RIGHT_X, 134, RIGHT_W, 18, x, y)) {
                    MahjongUi.playClick();
                    preset = (preset + 1) % Equipment.PRESETS.size();
                    return;
                }
                if (over(RIGHT_X, 170, RIGHT_W, 18, x, y)) {
                    MahjongUi.playClick();
                    backPreset = (backPreset + 1) % Equipment.BACK_PRESETS.size();
                    return;
                }
                if (box.contents.canPrint(Equipment.PRESETS.get(preset), Equipment.BACK_PRESETS.get(backPreset))
                    && over(RIGHT_X, 197, RIGHT_W, 20, x, y)) {
                    MahjongUi.playClick();
                    mc.playerController.sendEnchantPacket(box.windowId, 2 + preset + backPreset * 16);
                    return;
                }
            } else if (isDyeing() && box.contents.canDye(targetDyeColor()) && over(RIGHT_X, 143, RIGHT_W, 20, x, y)) {
                MahjongUi.playClick();
                mc.playerController.sendEnchantPacket(box.windowId, 0);
                return;
            }
        }
        super.mouseClicked(x, y, button);
    }
}
