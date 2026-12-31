package top.skyeyefast.mchjong.legacy;

import javax.annotation.Nonnull;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IContainerListener;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.SlotItemHandler;

final class EquipmentContainer extends Container {
    private static final int PROP_OPTIONS = 0;
    private static final int PROP_CLOTH = 1;
    private static final int PROP_ACTIVE_BOX = 2;
    private static final int PROP_GLASS_BOX = 3;
    private static final int PROP_MAGAZINE = 4;

    private final TableEntity table;
    private final EntityPlayer owner;
    final boolean automatic;
    final int slots;
    private int options;
    private int clothState;
    private int activeBox = -1;
    private int glassBox = -1;
    private int magazineState;

    EquipmentContainer(TableEntity table, EntityPlayer player) {
        this.table = table;
        owner = player;
        automatic = table.getBlockType() == MchjongLegacy.AUTOMATIC;
        int[] indices = automatic
            ? new int[]{0, TableEquipment.SECOND, TableEquipment.THIRD, TableEquipment.FOURTH, TableEquipment.MAGAZINE}
            : new int[]{0, TableEquipment.SECOND, TableEquipment.SCORER, TableEquipment.BAG};
        int[] x = automatic
            ? new int[]{24, 72, 120, 168, 238}
            : new int[]{24, 72, 146, 238};
        slots = indices.length;
        for (int i = 0; i < slots; i++) {
            int index = indices[i];
            int slotPos = i;
            addSlotToContainer(new SlotItemHandler(table.equipment, index, x[i], 36) {
                // Forge's simulated validity/limit checks temporarily clear the slot, which would
                // invalidate a lobby and broadcast a spurious equipment change on every probe.
                @Override public boolean isItemValid(@Nonnull ItemStack stack) {
                    if (stack.isEmpty()) return false;
                    if (automatic && (slotPos == 2 || slotPos == 3) && !hasMagazine()) return false;
                    return table.equipment.isItemValid(index, stack);
                }
                @Override public int getItemStackLimit(@Nonnull ItemStack stack) { return 1; }
                @Override public boolean canTakeStack(EntityPlayer player) {
                    return (index != TableEquipment.MAGAZINE || !table.equipment.magazineLocked()) && super.canTakeStack(player);
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++)
                addSlotToContainer(new Slot(player.inventory, 9 + 9 * row + iCol(col), 69 + col * 18, 106 + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlotToContainer(new Slot(player.inventory, col, 69 + col * 18, 164));
        if (!player.world.isRemote) {
            table.equipment.refreshSelectionForGui();
            syncFromTable();
        }
    }

    private static int iCol(int col) { return col; }

    @Override public boolean canInteractWith(EntityPlayer player) {
        return player == owner && player.openContainer == this && !player.isSpectator() && player.isEntityAlive()
            && !table.isInvalid() && (player.world.isRemote || table.canEquip(player))
            && player.world == table.getWorld() && player.getDistanceSq(table.getPos()) <= 64
            && player.world.getTileEntity(table.getPos()) == table;
    }

    boolean enabled(int control) { return (options & 1 << control) != 0; }
    boolean hasCloth() { return clothState != 0; }
    int activeBox() { return activeBox; }
    int glassBox() { return glassBox; }
    boolean hasMagazine() { return magazineState != 0; }
    boolean extraBoxesOccupied() {
        return automatic && (getSlot(2).getHasStack() || getSlot(3).getHasStack());
    }

    private void syncFromTable() {
        options = (table.equipment.manualPayments() ? 1 : 0) | (table.equipment.alternateBoxes() ? 2 : 0)
            | (table.equipment.requiresGlassSet() ? 4 : 0);
        clothState = table.equipment.hasCloth() ? 1 : 0;
        activeBox = table.equipment.activeBox();
        glassBox = table.equipment.glassBox();
        magazineState = table.equipment.hasMagazine() ? 1 : 0;
    }

    @Override public void addListener(IContainerListener listener) {
        super.addListener(listener);
        if (!owner.world.isRemote) {
            table.equipment.refreshSelectionForGui();
            syncFromTable();
        }
        listener.sendWindowProperty(this, PROP_OPTIONS, options);
        listener.sendWindowProperty(this, PROP_CLOTH, clothState);
        listener.sendWindowProperty(this, PROP_ACTIVE_BOX, activeBox);
        listener.sendWindowProperty(this, PROP_GLASS_BOX, glassBox);
        listener.sendWindowProperty(this, PROP_MAGAZINE, magazineState);
    }

    @Override public void detectAndSendChanges() {
        if (owner.openContainer == this && !canInteractWith(owner)) return;
        super.detectAndSendChanges();
        if (owner.world.isRemote) return;
        int prevOptions = options, prevCloth = clothState, prevActive = activeBox, prevGlass = glassBox, prevMag = magazineState;
        syncFromTable();
        for (var listener : listeners) {
            if (options != prevOptions) listener.sendWindowProperty(this, PROP_OPTIONS, options);
            if (clothState != prevCloth) listener.sendWindowProperty(this, PROP_CLOTH, clothState);
            if (activeBox != prevActive) listener.sendWindowProperty(this, PROP_ACTIVE_BOX, activeBox);
            if (glassBox != prevGlass) listener.sendWindowProperty(this, PROP_GLASS_BOX, glassBox);
            if (magazineState != prevMag) listener.sendWindowProperty(this, PROP_MAGAZINE, magazineState);
        }
    }

    @Override public void updateProgressBar(int id, int value) {
        switch (id) {
            case PROP_OPTIONS -> options = value;
            case PROP_CLOTH -> clothState = value;
            case PROP_ACTIVE_BOX -> activeBox = value;
            case PROP_GLASS_BOX -> glassBox = value;
            case PROP_MAGAZINE -> magazineState = value;
        }
    }

    @Override public boolean enchantItem(EntityPlayer player, int control) {
        if (!automatic || player.world.isRemote || !canInteractWith(player)) return false;
        if (control == 0) table.equipment.setManualPayments(!table.equipment.manualPayments());
        else if (control == 1 && !table.equipment.requiresGlassSet())
            table.equipment.setAlternateBoxes(!table.equipment.alternateBoxes());
        else return false;
        detectAndSendChanges();
        return true;
    }

    @Override public ItemStack slotClick(int index, int button, ClickType type, EntityPlayer player) {
        if (!canInteractWith(player) || index >= inventorySlots.size()) return ItemStack.EMPTY;
        return super.slotClick(index, button, type, player);
    }

    @Override public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        if (!canInteractWith(player) || index < 0 || index >= inventorySlots.size()) return ItemStack.EMPTY;
        Slot source = getSlot(index);
        if (!source.getHasStack() || !source.canTakeStack(player)) return ItemStack.EMPTY;
        ItemStack stack = source.getStack();
        ItemStack before = stack.copy();
        int end = slots;
        if (index < end) {
            if (!mergeItemStack(stack, end, inventorySlots.size(), true)) return ItemStack.EMPTY;
        } else {
            for (int i = 0; i < end && !stack.isEmpty(); i++) {
                Slot dest = getSlot(i);
                if (!dest.getHasStack() && dest.isItemValid(stack)) dest.putStack(stack.splitStack(1));
            }
            if (stack.getCount() == before.getCount()) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) source.putStack(ItemStack.EMPTY);
        else source.onSlotChanged();
        source.onTake(player, stack);
        return before;
    }
}
