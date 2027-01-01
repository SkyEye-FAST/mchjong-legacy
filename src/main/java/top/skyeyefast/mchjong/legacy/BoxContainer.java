package top.skyeyefast.mchjong.legacy;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.SlotItemHandler;

/** Native window synchronization; the owner stack never leaves its slot while this window is live. */
final class BoxContainer extends Container {
    private final EntityPlayer owner;
    final int ownerSlot;
    private final ItemStack box;
    final BoxInventory contents;
    private boolean active = true;

    static BoxContainer open(EntityPlayer player, int slot) {
        if (player.isSpectator() || slot != 40 && slot != player.inventory.currentItem
                || !BoxInventory.valid(player.inventory.getStackInSlot(slot))) return null;
        return new BoxContainer(player, slot);
    }

    BoxContainer(EntityPlayer player, int slot) {
        owner = player;
        ownerSlot = slot;
        box = player.inventory.getStackInSlot(slot);
        // The client gets all contents via normal slot synchronization, including when the offhand holds the box.
        contents = new BoxInventory(player.world.isRemote ? ItemStack.EMPTY : box);
        for (int i = 0; i < BoxInventory.SIZE; i++) {
            int x = i < BoxInventory.TILES ? 14 + (i % 9) * 18
                : i < BoxInventory.REAGENT ? 10 + (i - BoxInventory.TILES) * 18
                : i == BoxInventory.DICE ? 176 : 204;
            int y = i < BoxInventory.TILES ? 22 + (i / 9) * 18
                : i == BoxInventory.REAGENT ? 89 : 121;
            addSlotToContainer(new SlotItemHandler(contents, i, x, y));
        }
        for (int row = 0; row < 3; row++)
            for (int i = 0; i < 9; i++) playerSlot(9 + 9 * row + i, 14 + i * 18, 150 + row * 18);
        for (int i = 0; i < 9; i++) playerSlot(i, 14 + i * 18, 208);
    }

    private void playerSlot(int index, int x, int y) {
        addSlotToContainer(new Slot(owner.inventory, index, x, y) {
            @Override public boolean isItemValid(ItemStack stack) { return index != ownerSlot; }
            @Override public boolean canTakeStack(EntityPlayer player) { return index != ownerSlot; }
        });
    }

    boolean canFillTiles() {
        for (int i = BoxInventory.SIZE; i < inventorySlots.size(); i++) {
            var stack = getSlot(i).getStack();
            if (stack.isEmpty() || stack.getItem() != Equipment.TILE) continue;
            for (int t = 0; t < BoxInventory.TILES; t++) {
                var target = contents.getStackInSlot(t);
                if (target.isEmpty() || ItemStack.areItemsEqual(target, stack)
                    && ItemStack.areItemStackTagsEqual(target, stack)
                    && target.getCount() < target.getMaxStackSize()) return true;
            }
        }
        return false;
    }

    @Override public boolean canInteractWith(EntityPlayer player) {
        if (player != owner || !active) return false;
        if (!player.world.isRemote) active = player.openContainer == this && player.isEntityAlive()
            && !player.isSpectator() && player.inventory.getStackInSlot(ownerSlot) == box && box.getCount() == 1;
        return active;
    }

    @Override public void onContainerClosed(EntityPlayer player) {
        active = false;
        super.onContainerClosed(player);
    }

    private void save() {
        if (!owner.world.isRemote && canInteractWith(owner)) {
            contents.write(box);
            owner.inventory.markDirty();
        }
    }

    @Override public ItemStack slotClick(int index, int button, ClickType type, EntityPlayer player) {
        if (!canInteractWith(player) || type == ClickType.SWAP && button == ownerSlot
                || index >= inventorySlots.size() || index >= BoxInventory.SIZE && getSlot(index).getSlotIndex() == ownerSlot)
            return ItemStack.EMPTY;
        var result = super.slotClick(index, button, type, player);
        save();
        return result;
    }

    @Override public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        if (!canInteractWith(player) || index < 0 || index >= inventorySlots.size()) return ItemStack.EMPTY;
        var source = getSlot(index);
        if (!source.getHasStack() || !source.canTakeStack(player)) return ItemStack.EMPTY;
        var stack = source.getStack();
        var before = stack.copy();
        if (index < BoxInventory.SIZE) {
            if (!mergeItemStack(stack, BoxInventory.SIZE, inventorySlots.size(), true)) return ItemStack.EMPTY;
        } else if (!mergeItemStack(stack, 0, BoxInventory.SIZE, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) source.putStack(ItemStack.EMPTY);
        else source.onSlotChanged();
        source.onTake(player, stack);
        save();
        return before;
    }

    ItemStack carrier() { return box; }

    boolean applyPrint(EntityPlayer player, String faceId, String backId) {
        if (player.world.isRemote || !canInteractWith(player)) return false;
        faceId = Equipment.parsePresetId(faceId);
        if (faceId == null || Equipment.parsePresetId(backId) == null) return false;
        boolean printed = contents.needsFacePrint(faceId);
        if (!contents.applyPrint(faceId, backId)) return false;
        save();
        if (printed) {
            var material = Equipment.material(contents.firstTile());
            MahjongAdvancements.supply(player, "basics/print_deck");
            MahjongAdvancements.supply(player, "basics/material_collector/" + material.texture());
        }
        detectAndSendChanges();
        return true;
    }

    @Override public boolean enchantItem(EntityPlayer player, int action) {
        if (player.world.isRemote || !canInteractWith(player)) return false;
        if (action == 1) {
            boolean any = false;
            for (int i = BoxInventory.SIZE; i < inventorySlots.size(); i++) {
                if (getSlot(i).getStack().getItem() == Equipment.TILE)
                    any |= !transferStackInSlot(player, i).isEmpty();
            }
            if (!any) return false;
        } else if (action == 0) {
            if (!contents.apply(0)) return false;
            save();
        } else return false;
        detectAndSendChanges();
        return true;
    }
}
