package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.PointStickContainer.ROW_HEIGHT;
import static top.skyeyefast.mchjong.legacy.PointStickContainer.ROW_TOP;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Slot;
import org.lwjgl.input.Mouse;

/** GUI for the real 10-slot physical payment drawers and central pot. */
final class PointStickScreen extends GuiContainer {
    private static final int INSET = 10, ROW_LABEL_WIDTH = 96;
    private final PointStickContainer menu;
    private final boolean returnToTable;
    private boolean closing;

    PointStickScreen(PointStickContainer container, boolean returnToTable) {
        super(container);
        this.menu = container;
        this.returnToTable = returnToTable;
        xSize = 308;
        ySize = 220;
    }

    @Override public void initGui() {
        super.initGui();
        if (height - ySize >= 34) guiTop = Math.min(guiTop, height - ySize - 24);
    }

    private int rowAt(int mx, int my) {
        int x = mx - guiLeft, y = my - guiTop - ROW_TOP;
        if (x < INSET || x >= INSET + ROW_LABEL_WIDTH || y < 0 || y >= 4 * ROW_HEIGHT || y % ROW_HEIGHT >= 20) return -1;
        int row = y / ROW_HEIGHT;
        return row < players() ? row : -1;
    }

    private int players() { return menu.freePlay() ? menu.drawerRows() : menu.seatCount(); }

    static boolean seatedAt(EntityPlayer player, TableEntity table) {
        return !TableSeats.physical(table)
            || player.getRidingEntity() instanceof SeatEntity seat && seat.tablePos().equals(table.getPos());
    }

    static void receiveNames(int window, List<String> names) {
        var minecraft = Minecraft.getMinecraft();
        minecraft.addScheduledTask(() -> {
            if (minecraft.player != null && minecraft.player.openContainer instanceof PointStickContainer container
                && container.windowId == window) container.acceptNames(names);
        });
    }

    private boolean overPayExact(int mx, int my) {
        return !menu.freePlay() && mx >= guiLeft + INSET && mx < guiLeft + INSET + ROW_LABEL_WIDTH
            && my >= guiTop + 132 && my < guiTop + 152;
    }

    private boolean canPayExact() {
        return !menu.freePlay() && menu.payableAmount() > 0 && mc.player.inventory.getItemStack().isEmpty()
            && menu.recipientSide() < players();
    }

    @Override protected void mouseClicked(int mx, int my, int button) throws IOException {
        if (button == 0 && overPayExact(mx, my)) {
            if (canPayExact()) {
                MahjongUi.playClick();
                mc.playerController.sendEnchantPacket(menu.windowId, PointStickContainer.PAY_EXACT_BUTTON);
            }
            return;
        }
        int row = rowAt(mx, my);
        if (row >= 0) {
            if (button == 1 && menu.canWithdraw(row)) {
                MahjongUi.playClick();
                mc.playerController.sendEnchantPacket(menu.windowId, PointStickContainer.OWNER_BUTTON_BASE + row);
                return;
            }
            if (button == 0) {
                MahjongUi.playClick();
                menu.enchantItem(mc.player, row);
                mc.playerController.sendEnchantPacket(menu.windowId, row);
                return;
            }
        }
        super.mouseClicked(mx, my, button);
    }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;
        int mx = Mouse.getEventX() * width / mc.displayWidth;
        int my = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        if (mx < guiLeft || mx >= guiLeft + xSize || my < guiTop || my >= guiTop + ROW_TOP + 4 * ROW_HEIGHT) return;
        int next = Math.floorMod(menu.recipientSide() + (wheel > 0 ? -1 : 1), players());
        menu.enchantItem(mc.player, next);
        mc.playerController.sendEnchantPacket(menu.windowId, next);
    }

    @Override protected void drawGuiContainerBackgroundLayer(float partialTicks, int mx, int my) {
        drawDefaultBackground();
        MahjongUi.panel(guiLeft, guiTop, xSize, ySize);
        int visible = menu.drawerRows();
        for (Slot slot : inventorySlots.inventorySlots) {
            if (!slot.isEnabled()) continue;
            if (slot.slotNumber < PointStickContainer.DRAWER_SLOTS
                && slot.slotNumber / TableEquipment.STICK_SLOTS >= visible) continue;
            boolean highlight = slot.slotNumber < PointStickContainer.DRAWER_SLOTS
                && slot.slotNumber / TableEquipment.STICK_SLOTS == menu.recipientSide();
            MahjongUi.groove(guiLeft + slot.xPos - 1, guiTop + slot.yPos - 1, 18, 18, highlight, false);
        }
        if (!menu.freePlay()) {
            boolean enabled = canPayExact();
            boolean hover = enabled && overPayExact(mx, my);
            MahjongUi.button(guiLeft + INSET, guiTop + 132, ROW_LABEL_WIDTH, 20,
                I18n.format("sticks.mchjong.pay_exact"),
                enabled ? MahjongUi.Style.PRIMARY : MahjongUi.Style.DISABLED, hover);
        }
    }

    @Override protected void drawGuiContainerForegroundLayer(int mx, int my) {
        boolean cards = menu.cards();
        String title = I18n.format(cards ? "cards.mchjong.title" : "sticks.mchjong.title", menu.ownerSide() + 1);
        fontRenderer.drawStringWithShadow(fontRenderer.trimStringToWidth(title, xSize - 2 * INSET), INSET, INSET, MahjongUi.IVORY);
        int visible = menu.drawerRows();
        for (int row = 0; row < visible; row++) {
            int y = ROW_TOP + row * ROW_HEIGHT;
            var names = menu.names();
            String name = row >= names.size() ? I18n.format(cards ? "cards.mchjong.seat" : "sticks.mchjong.seat", row + 1)
                : names.get(row).isEmpty() ? I18n.format("room.mchjong.empty") : RoomMembers.name(names.get(row));
            boolean withdraw = menu.canWithdraw(row);
            boolean activeOwner = row == menu.ownerSide() && menu.locked();
            String label = (activeOwner ? "▶ " : "") + name;
            fontRenderer.drawString(fontRenderer.trimStringToWidth(label, ROW_LABEL_WIDTH), INSET, y,
                withdraw ? MahjongUi.POSITIVE : MahjongUi.IVORY);
            int total = menu.totalPoints(row);
            if (menu.freePlay()) {
                fontRenderer.drawString(Integer.toString(total), INSET, y + 10, MahjongUi.IVORY);
            } else {
                int score = menu.score(row);
                fontRenderer.drawString(total + " / " + score, INSET, y + 10,
                    total == score ? MahjongUi.POSITIVE : MahjongUi.GOLD);
            }
        }
        if (menu.hasCentre()) {
            int cy = PointStickContainer.CENTRE_ROW_Y;
            fontRenderer.drawString(fontRenderer.trimStringToWidth(I18n.format("free_play.mchjong.drawer_centre"), ROW_LABEL_WIDTH),
                INSET, cy, MahjongUi.IVORY);
            int cp = menu.centrePoints();
            fontRenderer.drawString(Integer.toString(cp), INSET, cy + 10, cp > 0 ? MahjongUi.GOLD : MahjongUi.MUTED);
        } else {
            fontRenderer.drawString(I18n.format("container.inventory"), 113, 120, MahjongUi.MUTED);
        }
        int payable = menu.payableAmount();
        if (!menu.freePlay() && payable > 0) {
            fontRenderer.drawString(fontRenderer.trimStringToWidth(I18n.format("sticks.mchjong.pay_exact_amount", payable),
                ROW_LABEL_WIDTH), INSET, 156, MahjongUi.GOLD);
        }
    }

    @Override public void drawScreen(int mx, int my, float partialTicks) {
        super.drawScreen(mx, my, partialTicks);
        Slot hovered = getSlotUnderMouse();
        if (hovered != null && hovered.slotNumber < PointStickContainer.DRAWER_SLOTS
            && hovered.slotNumber % TableEquipment.STICK_SLOTS == TableEquipment.BUST_SLOT) {
            var lines = new ArrayList<String>();
            if (hovered.getHasStack()) lines.addAll(getItemToolTip(hovered.getStack()));
            lines.add(I18n.format(menu.cards() ? "cards.mchjong.debt_reserve" : "sticks.mchjong.bust_reserve"));
            drawHoveringText(lines, mx, my);
        } else if (!menu.freePlay() && rowAt(mx, my) >= 0) {
            var lines = new ArrayList<>(fontRenderer.listFormattedStringToWidth(
                I18n.format(menu.cards() ? "cards.mchjong.balance" : "sticks.mchjong.balance"), 200));
            int row = rowAt(mx, my);
            if (menu.locked() && row != menu.ownerSide() && menu.canWithdraw(row))
                lines.addAll(fontRenderer.listFormattedStringToWidth(I18n.format("legacy.mchjong.pay_from"), 200));
            drawHoveringText(lines, mx, my);
        } else {
            renderHoveredToolTip(mx, my);
        }
    }

    @Override public void onGuiClosed() {
        super.onGuiClosed();
        if (returnToTable && !closing && mc.player != null && mc.player.isEntityAlive()
            && seatedAt(mc.player, menu.table)) {
            closing = true;
            TableNetwork.reopenTable(menu.table.getPos());
        }
    }
}
