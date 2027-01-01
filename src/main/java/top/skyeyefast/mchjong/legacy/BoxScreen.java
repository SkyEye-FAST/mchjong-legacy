package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Items;
import net.minecraft.inventory.Slot;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.util.text.TextFormatting;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.engine.Tile;

/** Dedicated compartments and server-authorized face/back printing with an in-window preset picker. */
final class BoxScreen extends GuiContainer {
    private static final int PANEL_WIDTH = 304;
    private static final int PANEL_HEIGHT = 234;
    private static final int RIGHT_X = 204;
    private static final int RIGHT_W = 90;
    private static final int TAB_Y = 34;
    private static final int ROW_HEIGHT = 20;
    private static final int ROW_GAP = 5;
    private static final int ROW_TOP = TAB_Y + ROW_HEIGHT + 8;
    private static final int ROW_STEP = ROW_HEIGHT + ROW_GAP;
    private static final int[] FACE_SAMPLES = {
        Tile.id(0, 0, false), Tile.id(13, 0, false), Tile.id(26, 0, false), Tile.id(Tile.EAST, 0, false)
    };

    private enum Picker { NONE, FACE, BACK }

    private final BoxContainer box;
    private String selectedFace;
    private String selectedBack;
    private Picker picker = Picker.NONE;
    private boolean localTab, pickerPress;
    private int pickerPage;

    BoxScreen(BoxContainer box) {
        super(box);
        this.box = box;
        xSize = PANEL_WIDTH;
        ySize = PANEL_HEIGHT;
    }

    private String boxTitle() {
        var stack = mc != null && mc.player != null ? mc.player.inventory.getStackInSlot(box.ownerSlot) : box.carrier();
        return stack != null && !stack.isEmpty() && stack.hasDisplayName()
            ? stack.getDisplayName() : I18n.format("item.mchjong.mahjong_box.name");
    }

    private String facePreset() {
        if (selectedFace != null) return selectedFace;
        var first = box.contents.firstTile();
        return !first.isEmpty() && Equipment.face(first) >= 0 ? Equipment.preset(first) : Equipment.DEFAULT_FACE_PRESET;
    }

    private String backPreset() {
        if (selectedBack != null) return selectedBack;
        var first = box.contents.firstTile();
        return !first.isEmpty() ? Equipment.backPreset(first) : VoicePresets.DEFAULT;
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

    private static boolean inside(int x, int y, int w, int h, int mx, int my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private List<String> pickerChoices() {
        var kind = picker == Picker.FACE ? Kind.FACE : Kind.BACK;
        var list = new ArrayList<String>();
        for (var id : ClientPresets.choices(kind)) {
            if (kind == Kind.FACE && VoicePresets.DEFAULT.equals(id)) continue;
            if (ClientPresets.matchesSourceTab(kind, id, localTab)) list.add(id);
        }
        return list;
    }

    private record PickerLayout(int left, int span, int footer, int navigation, int rows, int page, int pages) {
        static PickerLayout of(int width, int height, int entries, int requested) {
            int span = Math.min(PANEL_WIDTH, Math.max(120, width - 32));
            int footer = height - 16 - ROW_HEIGHT;
            int navigation = footer - ROW_HEIGHT - 6;
            int rows = Math.max(1, (footer - ROW_TOP - ROW_GAP + ROW_GAP) / ROW_STEP);
            if (entries > rows) rows = Math.max(1, (navigation - ROW_TOP - ROW_GAP + ROW_GAP) / ROW_STEP);
            int pages = entries == 0 ? 1 : (entries - 1) / rows + 1;
            return new PickerLayout((width - span) / 2, span, footer, navigation, rows,
                Math.clamp(requested, 0, pages - 1), pages);
        }
        int rowY(int index) { return ROW_TOP + index * ROW_STEP; }
        int first() { return page * rows; }
        int end(int size) { return Math.min(size, first() + rows); }
    }

    @Override public void drawScreen(int x, int y, float partialTicks) {
        drawDefaultBackground();
        if (picker != Picker.NONE) {
            drawPicker(x, y);
            return;
        }
        super.drawScreen(x, y, partialTicks);
        Slot hovered = getSlotUnderMouse();
        if (hovered != null && isCarrier(hovered) && mc.player.inventory.getItemStack().isEmpty()) {
            var lines = new ArrayList<>(getItemToolTip(hovered.getStack()));
            lines.add(TextFormatting.GOLD + I18n.format("box.mchjong.locked"));
            drawHoveringText(lines, x, y);
        } else if (isPrinting() && over(RIGHT_X, 134, RIGHT_W, 18, x, y)) {
            drawHoveringText(ClientPresets.sourceTooltip(Kind.FACE, facePreset()), x, y);
        } else if (isPrinting() && over(RIGHT_X, 170, RIGHT_W, 18, x, y)) {
            drawHoveringText(ClientPresets.sourceTooltip(Kind.BACK, backPreset()), x, y);
        } else {
            renderHoveredToolTip(x, y);
        }
    }

    private void drawPicker(int mx, int my) {
        var choices = pickerChoices();
        var layout = PickerLayout.of(width, height, choices.size(), pickerPage);
        pickerPage = layout.page();
        MahjongUi.panel(layout.left() - 10, 8, layout.span() + 20, height - 16);
        String heading = boxTitle() + " \u203A " + I18n.format(picker == Picker.FACE ? "box.mchjong.preset" : "box.mchjong.back_title");
        fontRenderer.drawStringWithShadow(fontRenderer.trimStringToWidth(heading, layout.span()),
            layout.left(), 16, MahjongUi.GOLD);
        int tabW = (layout.span() - 4) / 2;
        MahjongUi.button(layout.left(), TAB_Y, tabW, 20, I18n.format("preset.mchjong.source.server"),
            !localTab ? MahjongUi.Style.SELECTED : MahjongUi.Style.TILE,
            inside(layout.left(), TAB_Y, tabW, 20, mx, my));
        MahjongUi.button(layout.left() + tabW + 4, TAB_Y, tabW, 20, I18n.format("preset.mchjong.source.local"),
            localTab ? MahjongUi.Style.SELECTED : MahjongUi.Style.TILE,
            inside(layout.left() + tabW + 4, TAB_Y, tabW, 20, mx, my));

        List<String> tooltip = null;
        var kind = picker == Picker.FACE ? Kind.FACE : Kind.BACK;
        String current = picker == Picker.FACE ? facePreset() : backPreset();
        int shown = 0;
        for (int i = layout.first(); i < layout.end(choices.size()); i++) {
            String id = choices.get(i);
            int rowY = layout.rowY(shown++);
            int btnX = layout.left() + (picker == Picker.FACE ? 76 : 38);
            int btnW = layout.span() - (picker == Picker.FACE ? 80 : 42);
            if (picker == Picker.FACE) {
                var faces = ClientPresets.face(id, TileFaces.KANSAI);
                for (int s = 0; s < FACE_SAMPLES.length; s++) {
                    faces.draw(FACE_SAMPLES[s], layout.left() + 7 + s * 17, rowY, 13, 19);
                }
            } else {
                GlStateManager.color(1, 1, 1, 1);
                mc.getTextureManager().bindTexture(ClientPresets.backTexture(id));
                Gui.drawModalRectWithCustomSizedTexture(layout.left() + 7, rowY, 0, 0, 14, ROW_HEIGHT, 14, ROW_HEIGHT);
            }
            boolean hovered = inside(btnX, rowY, btnW, ROW_HEIGHT, mx, my);
            MahjongUi.button(btnX, rowY, btnW, ROW_HEIGHT, ClientPresets.label(kind, id),
                id.equals(current) ? MahjongUi.Style.SELECTED : MahjongUi.Style.TILE, hovered);
            if (hovered) tooltip = ClientPresets.sourceTooltip(kind, id);
        }
        if (layout.pages() > 1) {
            MahjongUi.button(layout.left(), layout.navigation(), 30, ROW_HEIGHT, "<",
                pickerPage > 0 ? MahjongUi.Style.TILE : MahjongUi.Style.DISABLED,
                pickerPage > 0 && inside(layout.left(), layout.navigation(), 30, ROW_HEIGHT, mx, my));
            MahjongUi.button(layout.left() + layout.span() - 30, layout.navigation(), 30, ROW_HEIGHT, ">",
                pickerPage + 1 < layout.pages() ? MahjongUi.Style.TILE : MahjongUi.Style.DISABLED,
                pickerPage + 1 < layout.pages() && inside(layout.left() + layout.span() - 30, layout.navigation(), 30, ROW_HEIGHT, mx, my));
            MahjongUi.centered((pickerPage + 1) + " / " + layout.pages(), width / 2,
                layout.navigation() + (ROW_HEIGHT - fontRenderer.FONT_HEIGHT) / 2, layout.span() - 72, MahjongUi.MUTED);
        }
        MahjongUi.button(layout.left(), layout.footer(), layout.span(), ROW_HEIGHT, I18n.format("gui.done"),
            MahjongUi.Style.PRIMARY, inside(layout.left(), layout.footer(), layout.span(), ROW_HEIGHT, mx, my));
        if (tooltip != null) drawHoveringText(tooltip, mx, my);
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
            String presetName = ClientPresets.label(Kind.FACE, facePreset());
            MahjongUi.button(guiLeft + RIGHT_X, guiTop + 134, RIGHT_W, 18,
                I18n.format("box.mchjong.preset_choice", presetName), MahjongUi.Style.TILE,
                over(RIGHT_X, 134, RIGHT_W, 18, x, y));
            boolean hasTiles = box.contents.tileCount() > 0;
            String backName = ClientPresets.label(Kind.BACK, backPreset());
            MahjongUi.button(guiLeft + RIGHT_X, guiTop + 170, RIGHT_W, 18,
                I18n.format("box.mchjong.back_choice", backName),
                hasTiles ? MahjongUi.Style.TILE : MahjongUi.Style.DISABLED,
                hasTiles && over(RIGHT_X, 170, RIGHT_W, 18, x, y));
            boolean canApply = box.contents.canPrint(facePreset(), backPreset());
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
        fontRenderer.drawString(fontRenderer.trimStringToWidth(boxTitle(), 276), 14, 10, MahjongUi.IVORY);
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

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        if (picker != Picker.NONE) {
            int delta = Mouse.getEventDWheel();
            if (delta != 0) {
                var layout = PickerLayout.of(width, height, pickerChoices().size(), pickerPage);
                pickerPage = Math.clamp(pickerPage - Integer.signum(delta), 0, layout.pages() - 1);
            }
        }
    }

    @Override protected void keyTyped(char typedChar, int keyCode) throws IOException {
        // The picker covers the box: its slots answer neither keys nor clicks.
        if (picker == Picker.NONE) super.keyTyped(typedChar, keyCode);
        else if (keyCode == Keyboard.KEY_ESCAPE) picker = Picker.NONE;
    }

    @Override protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (!pickerPress) super.mouseClickMove(x, y, button, elapsed);
    }

    /** The release after a click in the picker would put the stack on the cursor into a slot or throw it away. */
    @Override protected void mouseReleased(int x, int y, int button) {
        if (!pickerPress) super.mouseReleased(x, y, button);
        pickerPress = false;
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        pickerPress = picker != Picker.NONE;
        if (pickerPress) {
            if (button == 0) clickPicker(x, y);
            return;
        }
        if (button == 0) {
            if (box.canFillTiles() && over(RIGHT_X, 56, RIGHT_W, 18, x, y)) {
                MahjongUi.playClick();
                mc.playerController.sendEnchantPacket(box.windowId, 1);
                return;
            }
            if (isPrinting()) {
                if (over(RIGHT_X, 134, RIGHT_W, 18, x, y)) {
                    MahjongUi.playClick();
                    picker = Picker.FACE;
                    pickerPage = 0;
                    localTab = false;
                    return;
                }
                if (box.contents.tileCount() > 0 && over(RIGHT_X, 170, RIGHT_W, 18, x, y)) {
                    MahjongUi.playClick();
                    picker = Picker.BACK;
                    pickerPage = 0;
                    localTab = false;
                    return;
                }
                if (box.contents.canPrint(facePreset(), backPreset())
                    && over(RIGHT_X, 197, RIGHT_W, 20, x, y)) {
                    MahjongUi.playClick();
                    TableNetwork.sendBoxPrint(box.windowId, facePreset(), backPreset());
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

    private void clickPicker(int mx, int my) {
        var choices = pickerChoices();
        var layout = PickerLayout.of(width, height, choices.size(), pickerPage);
        int tabW = (layout.span() - 4) / 2;
        if (inside(layout.left(), TAB_Y, tabW, 20, mx, my)) {
            MahjongUi.playClick();
            localTab = false;
            pickerPage = 0;
            return;
        }
        if (inside(layout.left() + tabW + 4, TAB_Y, tabW, 20, mx, my)) {
            MahjongUi.playClick();
            localTab = true;
            pickerPage = 0;
            return;
        }
        if (layout.pages() > 1) {
            if (pickerPage > 0 && inside(layout.left(), layout.navigation(), 30, ROW_HEIGHT, mx, my)) {
                MahjongUi.playClick();
                pickerPage--;
                return;
            }
            if (pickerPage + 1 < layout.pages() && inside(layout.left() + layout.span() - 30, layout.navigation(), 30, ROW_HEIGHT, mx, my)) {
                MahjongUi.playClick();
                pickerPage++;
                return;
            }
        }
        if (inside(layout.left(), layout.footer(), layout.span(), ROW_HEIGHT, mx, my)) {
            MahjongUi.playClick();
            picker = Picker.NONE;
            return;
        }
        int shown = 0;
        for (int i = layout.first(); i < layout.end(choices.size()); i++) {
            int rowY = layout.rowY(shown++);
            int btnX = layout.left() + (picker == Picker.FACE ? 76 : 38);
            int btnW = layout.span() - (picker == Picker.FACE ? 80 : 42);
            if (inside(btnX, rowY, btnW, ROW_HEIGHT, mx, my)) {
                MahjongUi.playClick();
                if (picker == Picker.FACE) selectedFace = choices.get(i);
                else selectedBack = choices.get(i);
                picker = Picker.NONE;
                return;
            }
        }
    }
}
