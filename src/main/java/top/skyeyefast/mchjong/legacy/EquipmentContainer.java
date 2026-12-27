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
    private final TableEntity table;
    private final EntityPlayer owner;
    final boolean automatic;
    final int slots;
    private int options;

    EquipmentContainer(TableEntity table, EntityPlayer player) {
        this.table = table;
        owner = player;
        automatic = table.getBlockType() == MchjongLegacy.AUTOMATIC;
        int[] indices = automatic ? new int[]{0, 6, 8, 9, 7, 4} : new int[]{0, 6, 1, 2, 3, 10, 4, 5};
        int[] x = automatic ? new int[]{12, 32, 52, 72, 120, 30} : new int[]{14, 34, 72, 92, 112, 142, 30, 110};
        slots = indices.length;
        for (int i = 0; i < slots; i++) {
            int index = indices[i];
            int y = automatic ? (i < 5 ? 20 : 52) : (i < 6 ? 20 : 52);
            addSlotToContainer(new SlotItemHandler(table.equipment, index, x[i], y) {
                // Forge's simulated validity/limit checks temporarily clear the slot, which would
                // invalidate a lobby and broadcast a spurious equipment change on every probe.
                @Override public boolean isItemValid(@Nonnull ItemStack stack) {
                    return !stack.isEmpty() && table.equipment.isItemValid(index, stack);
                }
                @Override public int getItemStackLimit(@Nonnull ItemStack stack) { return 1; }
                @Override public boolean canTakeStack(EntityPlayer player) {
                    return (index != TableEquipment.MAGAZINE || !table.equipment.magazineLocked()) && super.canTakeStack(player);
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int i = 0; i < 9; i++)
                addSlotToContainer(new Slot(player.inventory, 9 + 9 * row + i, 8 + i * 18, 97 + row * 18));
        }
        for (int i = 0; i < 9; i++) addSlotToContainer(new Slot(player.inventory, i, 8 + i * 18, 155));
    }

    @Override public boolean canInteractWith(EntityPlayer player) {
        return player == owner && player.openContainer == this && !player.isSpectator() && player.isEntityAlive()
            && !table.isInvalid() && (player.world.isRemote || table.canEquip(player))
            && player.world == table.getWorld() && player.getDistanceSq(table.getPos()) <= 64
            && player.world.getTileEntity(table.getPos()) == table;
    }

    boolean enabled(int control) { return (options & 1 << control) != 0; }

    private int options() {
        return (table.equipment.manualPayments() ? 1 : 0) | (table.equipment.alternateBoxes() ? 2 : 0)
            | (table.equipment.requiresGlassSet() ? 4 : 0);
    }

    @Override public void addListener(IContainerListener listener) {
        super.addListener(listener);
        listener.sendWindowProperty(this, 0, options());
    }

    @Override public void detectAndSendChanges() {
        if (owner.openContainer == this && !canInteractWith(owner)) return;
        super.detectAndSendChanges();
        if (owner.world.isRemote || options == options()) return;
        options = options();
        for (var listener : listeners) listener.sendWindowProperty(this, 0, options);
    }

    @Override public void updateProgressBar(int id, int value) {
        if (id == 0) options = value;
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
