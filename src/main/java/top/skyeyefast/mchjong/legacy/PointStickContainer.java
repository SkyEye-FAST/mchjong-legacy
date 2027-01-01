package top.skyeyefast.mchjong.legacy;

import java.util.List;
import javax.annotation.Nonnull;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IContainerListener;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.items.SlotItemHandler;

/** Real 10-slot physical payment drawers and central pot, accessible between matches and during play/settlement. */
final class PointStickContainer extends Container {
    static final int DRAWER_SLOTS = 4 * TableEquipment.STICK_SLOTS;
    static final int PLAYER_SLOTS_END = DRAWER_SLOTS + 36;
    static final int CENTRE_START = PLAYER_SLOTS_END;
    static final int CENTRE_SLOTS = TableEquipment.CENTRE_SLOTS;
    static final int ROW_TOP = 26, ROW_HEIGHT = 24;
    static final int CENTRE_ROW_Y = ROW_TOP + 4 * ROW_HEIGHT;
    static final int PAY_EXACT_BUTTON = 4;
    static final int OWNER_BUTTON_BASE = 5;
    private static final int SOLVER_NODE_LIMIT = 10_000;

    private static final int PROP_OWNER = 0;
    private static final int PROP_WITHDRAW = 1;
    private static final int PROP_RECIPIENT = 2;
    private static final int PROP_LOCKED = 3;
    private static final int PROP_CARDS = 4;
    private static final int PROP_FREE_PLAY = 5;
    private static final int PROP_HAS_CENTRE = 6;
    private static final int PROP_SEAT_COUNT = 7;
    private static final int PROP_SCORES = 8;

    private final InventoryPlayer inventory;
    final TableEntity table;
    private int side;
    private int withdrawalMask;
    private int recipientSide;
    private boolean locked;
    private boolean cards;
    private boolean freePlay;
    private boolean hasCentre;
    private int seatCount = 4;
    private final int[] scores = new int[4];
    private final int[] synced = new int[16];
    private boolean internalCursor;
    private boolean cursorFromCentre;
    private int cursorSourceSide = -1;
    private boolean cursorFromReserve;
    /** A table without stools keeps its player seated through the open screen, so this one takes the seat over. */
    private final boolean containerSeat;
    private List<String> names = List.of();

    PointStickContainer(InventoryPlayer inventory, TableEntity table, int side) {
        this.inventory = inventory;
        this.table = table;
        this.side = Math.clamp(side, 0, 3);
        this.recipientSide = this.side;
        containerSeat = !inventory.player.world.isRemote && !TableSeats.physical(table)
            && inventory.player.openContainer instanceof TableContainer seat && seat.belongsTo(table) && seat.handOverSeat();
        if (!inventory.player.world.isRemote) syncFromTable();
        for (int row = 0; row < 4; row++) {
            final int owner = row;
            for (int col = 0; col < TableEquipment.STICK_SLOTS; col++) {
                final boolean reserve = col == TableEquipment.BUST_SLOT;
                addSlotToContainer(new SlotItemHandler(table.equipment.drawers[row], col,
                    113 + col * 18 + (reserve ? 4 : 0), ROW_TOP + row * ROW_HEIGHT) {
                    @Override public boolean isEnabled() { return owner < drawerRows(); }
                    @Override public int getSlotStackLimit() { return reserve ? 1 : super.getSlotStackLimit(); }
                    @Override public int getItemStackLimit(@Nonnull ItemStack stack) {
                        return reserve ? 1 : super.getItemStackLimit(stack);
                    }
                    @Override public void onSlotChanged() { table.equipment.onDrawerChanged(); }
                    @Override public boolean isItemValid(@Nonnull ItemStack stack) {
                        boolean reserveItem = isReserveItem(stack);
                        return isEnabled() && canInteractWith(PointStickContainer.this.inventory.player) && accepts(stack)
                            && (!locked() || internalCursor && canReceive(owner)
                                && (!cursorFromCentre && !reserveItem || canWithdraw(owner)))
                            && (!reserve || reserveItem);
                    }
                    @Override public boolean canTakeStack(EntityPlayer player) {
                        return isEnabled() && canInteractWith(player) && canWithdraw(owner);
                    }
                });
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                playerSlot(col + row * 9 + 9, 113 + col * 18, 132 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) playerSlot(col, 113 + col * 18, 190);
        for (int col = 0; col < CENTRE_SLOTS; col++) {
            addSlotToContainer(new SlotItemHandler(table.equipment.centrePot, col, 113 + col * 18, CENTRE_ROW_Y) {
                @Override public boolean isEnabled() { return hasCentre(); }
                @Override public void onSlotChanged() { table.equipment.onDrawerChanged(); }
                @Override public boolean isItemValid(@Nonnull ItemStack stack) {
                    return canInteractWith(PointStickContainer.this.inventory.player) && hasCentre() && locked() && internalCursor
                        && isThousandPointStick(stack);
                }
                @Override public boolean canTakeStack(EntityPlayer player) {
                    return canInteractWith(player) && hasCentre() && locked();
                }
            });
        }
    }

    private void playerSlot(int index, int x, int y) {
        addSlotToContainer(new Slot(inventory, index, x, y) {
            @Override public boolean isEnabled() { return !hasCentre(); }
            @Override public boolean isItemValid(ItemStack stack) { return !locked() && !hasCentre(); }
            @Override public boolean canTakeStack(EntityPlayer player) { return !locked() && !hasCentre(); }
        });
    }

    boolean belongsTo(TableEntity candidate) { return table == candidate; }
    boolean holdsSeat() { return containerSeat; }
    /** Member names by row, empty for a free seat; no names before the table has a room. */
    List<String> names() { return names; }
    void acceptNames(List<String> names) { this.names = List.copyOf(names); }
    boolean cards() { return cards; }
    boolean freePlay() { return freePlay; }
    boolean hasCentre() { return hasCentre; }
    boolean locked() { return inventory.player.world.isRemote ? locked : !table.canEquip(); }
    int seatCount() { return seatCount; }
    int ownerSide() { return side; }
    int recipientSide() { return clampRecipient(recipientSide); }
    int score(int row) { return freePlay ? 0 : scores[row]; }

    int drawerRows() {
        if (!freePlay || !locked()) return 4;
        return seatCount >= 3 && seatCount <= 4 ? seatCount : 4;
    }

    private int clampRecipient(int row) { return row >= 0 && row < drawerRows() ? row : 0; }
    private int reserveValue() { return cards ? -500 : -10000; }

    private boolean accepts(ItemStack stack) {
        return TableEquipment.validPaymentSupply(stack) && stack.getItem() == (cards ? Equipment.CARD : Equipment.STICK);
    }

    private static boolean isThousandPointStick(ItemStack stack) {
        return TableEquipment.validPaymentSupply(stack) && stack.getItem() == Equipment.STICK && Equipment.points(stack) == 1000;
    }

    private boolean isReserveItem(ItemStack stack) { return Equipment.points(stack) == reserveValue(); }

    boolean canWithdraw(int row) {
        if (inventory.player.world.isRemote) return (withdrawalMask & (1 << row)) != 0;
        return table.canWithdrawSticks(inventory.player, row);
    }

    private boolean canReceive(int row) {
        return row >= 0 && (inventory.player.world.isRemote ? row < seatCount : table.canReceiveSticks(row));
    }

    int totalPoints(int row) {
        return TableEquipment.drawerPoints(table.equipment.drawers[row], cards);
    }

    int centreSticks() { return TableEquipment.centreSticks(table.equipment.centrePot, cards); }
    int centrePoints() { return centreSticks() * 1000; }

    int payableAmount() {
        if (freePlay) return 0;
        int from = ownerSide(), to = recipientSide();
        int[] plan = exactPayment(from, to);
        if (plan == null) return 0;
        return Math.min(score(to) - totalPoints(to), totalPoints(from) - score(from));
    }

    private void syncFromTable() {
        locked = !table.canEquip();
        cards = table.equipment.cards();
        freePlay = table.session() instanceof top.skyeyefast.mchjong.engine.FreePlaySession;
        hasCentre = table.hasFreePlayCentre();
        seatCount = table.session() == null ? 4 : table.session().capacity();
        recipientSide = clampRecipient(recipientSide);
        int mask = 0;
        for (int row = 0; row < 4; row++) {
            if (table.canWithdrawSticks(inventory.player, row)) mask |= 1 << row;
            scores[row] = freePlay ? 0 : table.pointScore(row);
        }
        withdrawalMask = mask;
    }

    private int[] currentProps() {
        int[] props = new int[16];
        props[PROP_OWNER] = side;
        props[PROP_WITHDRAW] = withdrawalMask;
        props[PROP_RECIPIENT] = recipientSide;
        props[PROP_LOCKED] = locked ? 1 : 0;
        props[PROP_CARDS] = cards ? 1 : 0;
        props[PROP_FREE_PLAY] = freePlay ? 1 : 0;
        props[PROP_HAS_CENTRE] = hasCentre ? 1 : 0;
        props[PROP_SEAT_COUNT] = seatCount;
        for (int i = 0; i < 4; i++) {
            props[PROP_SCORES + i * 2] = scores[i] & 0xffff;
            props[PROP_SCORES + i * 2 + 1] = scores[i] >>> 16;
        }
        return props;
    }

    @Override public void addListener(IContainerListener listener) {
        super.addListener(listener);
        if (!inventory.player.world.isRemote) syncFromTable();
        int[] props = currentProps();
        for (int i = 0; i < props.length; i++) {
            synced[i] = props[i];
            listener.sendWindowProperty(this, i, props[i]);
        }
        names = table.memberNames();
        if (listener instanceof EntityPlayerMP player) TableNetwork.sendStickNames(player, windowId, names);
    }

    @Override public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (inventory.player.world.isRemote) return;
        syncFromTable();
        int[] props = currentProps();
        for (int i = 0; i < props.length; i++) {
            if (props[i] == synced[i]) continue;
            synced[i] = props[i];
            for (var listener : listeners) listener.sendWindowProperty(this, i, props[i]);
        }
        var next = table.memberNames();
        if (next.equals(names)) return;
        names = next;
        for (var listener : listeners)
            if (listener instanceof EntityPlayerMP player) TableNetwork.sendStickNames(player, windowId, names);
    }

    @Override public void updateProgressBar(int id, int value) {
        switch (id) {
            case PROP_OWNER -> side = Math.clamp(value, 0, 3);
            case PROP_WITHDRAW -> withdrawalMask = value;
            case PROP_RECIPIENT -> recipientSide = clampRecipient(value);
            case PROP_LOCKED -> locked = value != 0;
            case PROP_CARDS -> cards = value != 0;
            case PROP_FREE_PLAY -> freePlay = value != 0;
            case PROP_HAS_CENTRE -> hasCentre = value != 0;
            case PROP_SEAT_COUNT -> seatCount = value;
            default -> {
                int idx = id - PROP_SCORES;
                if (idx >= 0 && idx < 8) {
                    int row = idx / 2;
                    if (idx % 2 == 0) scores[row] = (scores[row] & 0xffff0000) | (value & 0xffff);
                    else scores[row] = (scores[row] & 0xffff) | (value << 16);
                }
            }
        }
    }

    @Override public boolean canInteractWith(EntityPlayer player) {
        if (player != inventory.player) return false;
        if (player.world.isRemote) return true;
        return player.openContainer == this && table.canUseSticks(player, side);
    }

    private static boolean isCentreSlot(int slot) { return slot >= CENTRE_START && slot < CENTRE_START + CENTRE_SLOTS; }
    private static boolean isTableSlot(int slot) { return slot >= 0 && (slot < DRAWER_SLOTS || isCentreSlot(slot)); }

    // Slot.isEnabled does not exist on a dedicated server.
    private boolean slotEnabled(int slot) {
        if (isCentreSlot(slot)) return hasCentre();
        return slot < DRAWER_SLOTS ? slot / TableEquipment.STICK_SLOTS < drawerRows() : !hasCentre();
    }

    @Override public ItemStack slotClick(int slot, int dragType, ClickType type, EntityPlayer player) {
        if (!canInteractWith(player) || slot >= inventorySlots.size()) return ItemStack.EMPTY;
        if (slot >= 0 && !slotEnabled(slot)) return ItemStack.EMPTY;
        ItemStack carried = player.inventory.getItemStack();
        if (locked() && (slot >= 0 && !isTableSlot(slot) || type == ClickType.SWAP || type == ClickType.CLONE
            || type == ClickType.QUICK_MOVE || type == ClickType.THROW || (slot < 0 && type == ClickType.PICKUP)
            || (type == ClickType.QUICK_CRAFT && extractDragMode(dragType) == 2)
            || (hasCentre() && type == ClickType.PICKUP_ALL)
            || (!carried.isEmpty() && !internalCursor))) {
            return ItemStack.EMPTY;
        }
        if (locked() && isTableSlot(slot) && type == ClickType.PICKUP && internalCursor
            && mergeDelivery(inventorySlots.get(slot), dragType)) {
            if (!player.world.isRemote) table.updateFreePlayHoldings();
            return ItemStack.EMPTY;
        }
        ItemStack beforeCarried = carried.copy();
        ItemStack result = super.slotClick(slot, dragType, type, player);
        ItemStack afterCarried = player.inventory.getItemStack();
        if (afterCarried.isEmpty()) {
            internalCursor = false;
            cursorFromCentre = false;
            cursorSourceSide = -1;
            cursorFromReserve = false;
        } else if (beforeCarried.isEmpty() || (slot >= 0 && type == ClickType.PICKUP && !TableEquipment.sameStack(beforeCarried, afterCarried))) {
            internalCursor = isTableSlot(slot);
            cursorFromCentre = isCentreSlot(slot);
            cursorSourceSide = slot >= 0 && slot < DRAWER_SLOTS ? slot / TableEquipment.STICK_SLOTS : -1;
            cursorFromReserve = slot >= 0 && slot < DRAWER_SLOTS && slot % TableEquipment.STICK_SLOTS == TableEquipment.BUST_SLOT;
        }
        if (!player.world.isRemote) table.updateFreePlayHoldings();
        return result;
    }

    /** A double click gathers sticks of one drawer in a match, and never mixes the table's sticks with the player's own. */
    @Override public boolean canMergeSlot(ItemStack stack, Slot slot) {
        int index = slot.slotNumber;
        if (!locked()) return internalCursor == isTableSlot(index);
        return index < DRAWER_SLOTS && index / TableEquipment.STICK_SLOTS == cursorSourceSide
            && (index % TableEquipment.STICK_SLOTS == TableEquipment.BUST_SLOT) == cursorFromReserve;
    }

    private boolean mergeDelivery(Slot target, int button) {
        ItemStack carried = inventory.player.inventory.getItemStack();
        ItemStack stored = target.getStack();
        if (carried.isEmpty() || stored.isEmpty() || !TableEquipment.validPaymentSupply(carried)
            || !TableEquipment.validPaymentSupply(stored) || carried.getItem() != stored.getItem()
            || Equipment.points(carried) != Equipment.points(stored)
            || TableEquipment.sameStack(carried, stored) || !target.isItemValid(carried)) return false;
        int moved = Math.min(button == 1 ? 1 : carried.getCount(), target.getSlotStackLimit() - stored.getCount());
        if (moved <= 0) return false;
        stored.grow(moved);
        carried.shrink(moved);
        target.onSlotChanged();
        if (carried.isEmpty()) {
            inventory.player.inventory.setItemStack(ItemStack.EMPTY);
            internalCursor = false;
            cursorFromCentre = false;
            cursorSourceSide = -1;
            cursorFromReserve = false;
        }
        return true;
    }

    @Override public boolean enchantItem(EntityPlayer player, int id) {
        if (!canInteractWith(player)) return false;
        if (id >= OWNER_BUTTON_BASE && id < OWNER_BUTTON_BASE + 4) {
            int nextOwner = id - OWNER_BUTTON_BASE;
            if (!canWithdraw(nextOwner)) return false;
            side = nextOwner;
            detectAndSendChanges();
            return true;
        }
        if (id == PAY_EXACT_BUTTON) {
            if (player.world.isRemote || freePlay || !player.inventory.getItemStack().isEmpty()) return false;
            int from = side, to = recipientSide();
            if (from == to || !canWithdraw(from) || !table.canReceiveSticks(to)) return false;
            int[] plan = exactPayment(from, to);
            if (plan == null) return false;
            ItemStack[] targetStacks = planDrawerTransfer(from, plan, to);
            if (targetStacks == null) return false;
            for (int slotIndex = 0; slotIndex < TableEquipment.BUST_SLOT; slotIndex++) {
                int take = plan[slotIndex];
                if (take <= 0) continue;
                var src = table.equipment.drawers[from].getStackInSlot(slotIndex).copy();
                src.shrink(take);
                table.equipment.drawers[from].setStackInSlot(slotIndex, src.isEmpty() ? ItemStack.EMPTY : src);
            }
            for (int slotIndex = 0; slotIndex < TableEquipment.BUST_SLOT; slotIndex++) {
                table.equipment.drawers[to].setStackInSlot(slotIndex, targetStacks[slotIndex]);
            }
            table.markDirty();
            detectAndSendChanges();
            return true;
        }
        if (id < 0 || id >= drawerRows() || (locked() && !table.canReceiveSticks(id))) return false;
        recipientSide = id;
        return true;
    }

    int[] exactPayment(int fromRow, int toRow) {
        if (freePlay || fromRow == toRow || fromRow < 0 || fromRow >= 4 || toRow < 0 || toRow >= 4 || !canWithdraw(fromRow))
            return null;
        if (!inventory.player.world.isRemote && !table.canReceiveSticks(toRow)) return null;
        int surplus = totalPoints(fromRow) - score(fromRow);
        int deficit = score(toRow) - totalPoints(toRow);
        int amount = Math.min(surplus, deficit);
        if (amount <= 0) return null;

        record Source(int slot, int denom, int count) {}
        var sources = new java.util.ArrayList<Source>();
        for (int s = 0; s < TableEquipment.BUST_SLOT; s++) {
            ItemStack stack = table.equipment.drawers[fromRow].getStackInSlot(s);
            if (stack.isEmpty() || !accepts(stack)) continue;
            int cap = Math.min(stack.getCount(), maxReceivable(toRow, stack));
            int denom = Equipment.points(stack);
            if (denom > 0 && cap > 0) sources.add(new Source(s, denom, cap));
        }
        if (sources.isEmpty()) return null;
        sources.sort((a, b) -> Integer.compare(b.denom(), a.denom()));
        int n = sources.size();
        int[] suffixMax = new int[n + 1];
        for (int i = n - 1; i >= 0; i--) {
            long sum = (long) sources.get(i).denom() * sources.get(i).count() + suffixMax[i + 1];
            suffixMax[i] = (int) Math.min(Integer.MAX_VALUE, sum);
        }
        if (suffixMax[0] < amount) return null;

        int[] bestCounts = new int[TableEquipment.BUST_SLOT];
        int[] bestTotal = {Integer.MAX_VALUE};
        int[] working = new int[TableEquipment.BUST_SLOT];
        int[] nodes = {0};

        class Solver {
            void dfs(int idx, int remaining, int usedSticks) {
                if (nodes[0] >= SOLVER_NODE_LIMIT || usedSticks >= bestTotal[0]) return;
                nodes[0]++;
                if (remaining == 0) {
                    if (planDrawerTransfer(fromRow, working, toRow) != null) {
                        bestTotal[0] = usedSticks;
                        System.arraycopy(working, 0, bestCounts, 0, working.length);
                    }
                    return;
                }
                if (idx >= n || remaining > suffixMax[idx]) return;
                var src = sources.get(idx);
                int maxTake = Math.min(src.count(), remaining / src.denom());
                if (usedSticks + (remaining + src.denom() - 1) / src.denom() >= bestTotal[0]) return;
                for (int take = maxTake; take >= 0; take--) {
                    working[src.slot()] = take;
                    dfs(idx + 1, remaining - take * src.denom(), usedSticks + take);
                    if (nodes[0] >= SOLVER_NODE_LIMIT) break;
                }
                working[src.slot()] = 0;
            }
        }
        new Solver().dfs(0, amount, 0);
        return bestTotal[0] == Integer.MAX_VALUE ? null : bestCounts;
    }

    private int maxReceivable(int toRow, ItemStack sample) {
        int space = 0;
        int maxStack = sample.getMaxStackSize();
        for (int s = 0; s < TableEquipment.BUST_SLOT; s++) {
            ItemStack existing = table.equipment.drawers[toRow].getStackInSlot(s);
            if (existing.isEmpty()) space += maxStack;
            else if (TableEquipment.sameStack(existing, sample)) {
                int cap = Math.min(maxStack, existing.getMaxStackSize());
                if (cap > existing.getCount()) space += cap - existing.getCount();
            }
        }
        return space;
    }

    private ItemStack[] planDrawerTransfer(int fromRow, int[] counts, int toRow) {
        ItemStack[] simStacks = new ItemStack[TableEquipment.BUST_SLOT];
        for (int s = 0; s < TableEquipment.BUST_SLOT; s++) {
            simStacks[s] = table.equipment.drawers[toRow].getStackInSlot(s).copy();
        }
        for (int s = 0; s < TableEquipment.BUST_SLOT; s++) {
            int take = counts[s];
            if (take <= 0) continue;
            ItemStack src = table.equipment.drawers[fromRow].getStackInSlot(s);
            if (!accepts(src) || src.getCount() < take) return null;
            int remaining = take;
            for (int t = 0; t < TableEquipment.BUST_SLOT && remaining > 0; t++) {
                if (!simStacks[t].isEmpty() && TableEquipment.sameStack(simStacks[t], src)) {
                    int add = Math.min(remaining, simStacks[t].getMaxStackSize() - simStacks[t].getCount());
                    if (add > 0) { simStacks[t].grow(add); remaining -= add; }
                }
            }
            for (int t = 0; t < TableEquipment.BUST_SLOT && remaining > 0; t++) {
                if (simStacks[t].isEmpty()) {
                    int add = Math.min(remaining, src.getMaxStackSize());
                    var copy = src.copy();
                    copy.setCount(add);
                    simStacks[t] = copy;
                    remaining -= add;
                }
            }
            if (remaining > 0) return null;
        }
        return simStacks;
    }

    @Override public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        if (!canInteractWith(player) || locked() || index < 0 || index >= PLAYER_SLOTS_END) return ItemStack.EMPTY;
        Slot slot = inventorySlots.get(index);
        if (!slotEnabled(index) || !slot.getHasStack() || !slot.canTakeStack(player)) return ItemStack.EMPTY;
        ItemStack source = slot.getStack(), original = source.copy();
        if (index < DRAWER_SLOTS) {
            if (!mergeItemStack(source, DRAWER_SLOTS, PLAYER_SLOTS_END, true)) return ItemStack.EMPTY;
        } else {
            int targetRow = recipientSide();
            if (targetRow < 0 || targetRow >= drawerRows()) return ItemStack.EMPTY;
            boolean reserve = isReserveItem(source);
            int start = targetRow * TableEquipment.STICK_SLOTS + (reserve ? TableEquipment.BUST_SLOT : 0);
            int end = targetRow * TableEquipment.STICK_SLOTS + (reserve ? TableEquipment.STICK_SLOTS : TableEquipment.BUST_SLOT);
            if (!accepts(source) || !mergeItemStack(source, start, end, false)) return ItemStack.EMPTY;
        }
        if (source.isEmpty()) slot.putStack(ItemStack.EMPTY);
        else slot.onSlotChanged();
        slot.onTake(player, source);
        return original;
    }

    @Override public void onContainerClosed(EntityPlayer player) {
        ItemStack carried = player.inventory.getItemStack();
        if (!player.world.isRemote && internalCursor && !carried.isEmpty() && accepts(carried)
            && (locked() || table.equipment.matchActive())) {
            int returnSide = cursorSourceSide >= 0 ? cursorSourceSide : side;
            if (cursorFromCentre) table.equipment.returnCentreSticks(carried, returnSide);
            else table.equipment.returnSticks(carried, returnSide, cursorFromReserve);
            // The drawers get their starting stock back after the match, so none of it may leave the table now.
            if (carried.isEmpty() || table.equipment.matchActive()) player.inventory.setItemStack(ItemStack.EMPTY);
            internalCursor = false;
            cursorFromCentre = false;
            cursorSourceSide = -1;
            cursorFromReserve = false;
        }
        super.onContainerClosed(player);
        if (containerSeat) table.stoodUp(player.getUniqueID(), false);
    }

    /** Leaving the world closes the player's own inventory first, which would drop sticks held from a drawer. */
    @Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
    public static final class Departures {
        @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { close(event.player); }
        @SubscribeEvent(priority = EventPriority.LOWEST) public static void travel(EntityTravelToDimensionEvent event) { close(event.getEntity()); }

        private static void close(Entity entity) {
            if (entity instanceof EntityPlayerMP player && player.openContainer instanceof PointStickContainer) player.closeScreen();
        }
    }
}
