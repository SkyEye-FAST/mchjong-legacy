package top.skyeyefast.mchjong.legacy;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.SlotItemHandler;

final class EquipmentContainer extends Container {
    private final TableEntity table;

    EquipmentContainer(TableEntity table, EntityPlayer player) {
        this.table = table;
        for (int i = 0; i < table.equipment.getSlots(); i++) {
            addSlotToContainer(new SlotItemHandler(table.equipment, i, i == 0 ? 30 : 70 + 20 * i, 31));
        }
        for (int row = 0; row < 3; row++) {
            for (int i = 0; i < 9; i++)
                addSlotToContainer(new Slot(player.inventory, 9 + 9 * row + i, 8 + i * 18, 78 + row * 18));
        }
        for (int i = 0; i < 9; i++) addSlotToContainer(new Slot(player.inventory, i, 8 + i * 18, 136));
    }

    @Override public boolean canInteractWith(EntityPlayer player) {
        return !player.isSpectator() && player.isEntityAlive() && !table.isInvalid() && table.canEquip()
            && player.world == table.getWorld() && player.getDistanceSq(table.getPos()) <= 64
            && player.world.getTileEntity(table.getPos()) == table;
    }

    @Override public ItemStack slotClick(int index, int button, ClickType type, EntityPlayer player) {
        return canInteractWith(player) ? super.slotClick(index, button, type, player) : ItemStack.EMPTY;
    }

    @Override public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        if (!canInteractWith(player) || index < 0 || index >= inventorySlots.size()) return ItemStack.EMPTY;
        Slot source = getSlot(index);
        if (!source.getHasStack()) return ItemStack.EMPTY;
        ItemStack stack = source.getStack();
        ItemStack before = stack.copy();
        int end = table.equipment.getSlots();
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
