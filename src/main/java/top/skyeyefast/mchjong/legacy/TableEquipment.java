package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nonnull;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.PaymentMedium;
import top.skyeyefast.mchjong.engine.PreparationProblem;
import top.skyeyefast.mchjong.engine.RedFives;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.Tile;

/** Slots 0-3 retain their original positions in old saves. Cloth, scorer, extra cases, magazine, and tile bag are appended. */
final class TableEquipment extends ItemStackHandler {
    static final int CLOTH = 4, SCORER = 5, SECOND = 6, MAGAZINE = 7, THIRD = 8, FOURTH = 9, BAG = 10, SIZE = 11;
    static final int STICK_SLOTS = 10, BUST_SLOT = 9, CENTRE_SLOTS = 9;
    private static final int[] CASES = {0, SECOND, THIRD, FOURTH};
    private int activeBox = -1, glassBox = -1;
    private BoxInventory.Design design, glassDesign;
    private final TableEntity table;
    private Equipment.Material wood = Equipment.Material.OAK;
    private boolean legacyCloth, manualPayments, alternateBoxes, requiresGlassSet;
    private TableAppearance appearance = TableAppearance.EMPTY;
    final ItemStackHandler[] drawers = new ItemStackHandler[4];
    final ItemStackHandler centrePot;
    private List<ItemStack> matchSticks = List.of();
    private long drawerVersion = 1;
    private boolean loading, hasSavedDrawers;
    private PaymentMedium paymentMedium = PaymentMedium.POINT_STICKS;
    private int startingBalance, paymentSeats = 4;
    private boolean paymentReserve, forceManualPayments;

    TableEquipment(TableEntity table) {
        super(SIZE);
        this.table = table;
        for (int i = 0; i < drawers.length; i++) {
            drawers[i] = new ItemStackHandler(STICK_SLOTS) {
                @Override protected void onContentsChanged(int slot) { onDrawerChanged(); }
            };
        }
        centrePot = new ItemStackHandler(CENTRE_SLOTS) {
            @Override protected void onContentsChanged(int slot) { onDrawerChanged(); }
        };
    }

    void onDrawerChanged() {
        if (loading || (table.getWorld() != null && table.getWorld().isRemote)) return;
        drawerVersion++;
        table.equipmentChanged();
    }

    long drawerVersion() { return drawerVersion; }
    boolean hasSavedDrawers() { return hasSavedDrawers; }
    boolean matchActive() { return !matchSticks.isEmpty(); }
    boolean cards() { return paymentMedium == PaymentMedium.SCORING_CARDS; }
    Item paymentItem() { return cards() ? Equipment.CARD : Equipment.STICK; }
    int reserveValue() { return paymentMedium.reserveValue(); }

    void selectSupplies(TableSession session) {
        paymentMedium = session.paymentMedium();
        startingBalance = session.startingPaymentBalance();
        paymentReserve = session.requiresPaymentReserve();
        paymentSeats = session.capacity();
        forceManualPayments = session instanceof FreePlaySession;
    }

    static boolean validPaymentSupply(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var item = stack.getItem();
        if (item != Equipment.STICK && item != Equipment.CARD) return false;
        var tag = stack.getTagCompound();
        if (tag != null && (tag.hasKey("MchjongInventory") || tag.hasKey("BlockEntityTag"))) return false;
        return Equipment.points(stack) != 0;
    }

    static boolean sameStack(ItemStack a, ItemStack b) {
        return !a.isEmpty() && !b.isEmpty() && a.getItem() == b.getItem()
            && a.getMetadata() == b.getMetadata() && ItemStack.areItemStackTagsEqual(a, b);
    }

    int denomination(ItemStack stack) {
        return stack.getItem() == paymentItem() && validPaymentSupply(stack) ? Equipment.points(stack) : 0;
    }

    static int drawerPoints(IItemHandler drawer, boolean cards) {
        var expected = cards ? Equipment.CARD : Equipment.STICK;
        long total = 0;
        for (int slot = 0; slot < BUST_SLOT; slot++) {
            var stack = drawer.getStackInSlot(slot);
            if (stack.getItem() == expected && validPaymentSupply(stack)) {
                int pts = Equipment.points(stack);
                if (pts != 0) total += (long) stack.getCount() * pts;
            }
        }
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, total));
    }

    int drawerPoints(int side) { return drawerPoints(drawers[side], cards()); }

    static int centreSticks(IItemHandler centre, boolean cards) {
        if (cards) return 0;
        int sticks = 0;
        for (int slot = 0; slot < centre.getSlots(); slot++) {
            var stack = centre.getStackInSlot(slot);
            if (stack.getItem() == Equipment.STICK && validPaymentSupply(stack) && Equipment.points(stack) == 1000) {
                sticks += stack.getCount();
            }
        }
        return sticks;
    }

    int centreSticks() { return centreSticks(centrePot, cards()); }

    private void beginMatch() {
        var snapshot = new ArrayList<ItemStack>(4 * STICK_SLOTS);
        for (int side = 0; side < 4; side++) {
            for (int slot = 0; slot < STICK_SLOTS; slot++) {
                snapshot.add(drawers[side].getStackInSlot(slot).copy());
            }
        }
        matchSticks = List.copyOf(snapshot);
        drawerVersion++;
    }

    void endMatch() {
        if (!matchActive()) return;
        loading = true;
        try {
            for (int i = 0; i < matchSticks.size(); i++) {
                drawers[i / STICK_SLOTS].setStackInSlot(i % STICK_SLOTS, matchSticks.get(i).copy());
            }
            for (int slot = 0; slot < CENTRE_SLOTS; slot++) centrePot.setStackInSlot(slot, ItemStack.EMPTY);
        } finally {
            loading = false;
        }
        matchSticks = List.of();
        drawerVersion++;
        table.markDirty();
    }

    List<ItemStack> abandonMatch() {
        matchSticks = List.of();
        var pot = new ArrayList<ItemStack>();
        loading = true;
        try {
            for (int slot = 0; slot < CENTRE_SLOTS; slot++) {
                var stack = centrePot.getStackInSlot(slot);
                if (!stack.isEmpty()) pot.add(stack.copy());
                centrePot.setStackInSlot(slot, ItemStack.EMPTY);
            }
        } finally {
            loading = false;
        }
        drawerVersion++;
        table.markDirty();
        return List.copyOf(pot);
    }

    List<ItemStack> disableManualPayments() {
        var returned = new ArrayList<ItemStack>();
        loading = true;
        try {
            for (int side = 0; side < 4; side++) {
                for (int slot = 0; slot < STICK_SLOTS; slot++) {
                    var stack = drawers[side].getStackInSlot(slot);
                    if (!stack.isEmpty()) returned.add(stack.copy());
                    drawers[side].setStackInSlot(slot, ItemStack.EMPTY);
                }
            }
        } finally {
            loading = false;
        }
        returned.addAll(abandonMatch());
        setManualPayments(false);
        drawerVersion++;
        return returned;
    }

    List<ItemStack> drainDrawersAndPot() {
        var dropped = new ArrayList<ItemStack>();
        loading = true;
        try {
            for (int side = 0; side < 4; side++) {
                for (int slot = 0; slot < STICK_SLOTS; slot++) {
                    var stack = drawers[side].getStackInSlot(slot);
                    if (!stack.isEmpty()) dropped.add(stack.copy());
                    drawers[side].setStackInSlot(slot, ItemStack.EMPTY);
                }
            }
            for (int slot = 0; slot < CENTRE_SLOTS; slot++) {
                var stack = centrePot.getStackInSlot(slot);
                if (!stack.isEmpty()) dropped.add(stack.copy());
                centrePot.setStackInSlot(slot, ItemStack.EMPTY);
            }
        } finally {
            loading = false;
        }
        matchSticks = List.of();
        return dropped;
    }

    private record PreparedSupplies(List<ItemStack> boxes, List<List<ItemStack>> drawers,
                                    List<PreparationProblem> problems) {
        static PreparedSupplies rejected(List<PreparationProblem> problems) {
            return new PreparedSupplies(List.of(), List.of(), List.copyOf(problems));
        }
    }

    private PreparedSupplies preparedSupplies(boolean automatic) {
        var problems = new ArrayList<PreparationProblem>();
        int slots = usable();
        var boxCopies = new ArrayList<ItemStack>(slots);
        var inventories = new ArrayList<BoxInventory>(slots);
        for (int i = 0; i < slots; i++) {
            var box = getStackInSlot(CASES[i]).copy();
            boxCopies.add(box);
            inventories.add(BoxInventory.valid(box) ? new BoxInventory(box) : null);
        }
        var copies = new ArrayList<List<ItemStack>>(4);
        for (int seat = 0; seat < 4; seat++) {
            var row = new ArrayList<ItemStack>(STICK_SLOTS);
            for (int slot = 0; slot < STICK_SLOTS; slot++) {
                var stack = matchActive() ? matchSticks.get(seat * STICK_SLOTS + slot) : drawers[seat].getStackInSlot(slot);
                if (!stack.isEmpty() && (stack.getItem() != paymentItem() || !validPaymentSupply(stack) || denomination(stack) == 0)
                    && !problems.contains(PreparationProblem.DRAWER_SPACE)) {
                    problems.add(PreparationProblem.DRAWER_SPACE);
                }
                row.add(stack.copy());
            }
            copies.add(row);
        }
        var kit = paymentMedium.startingKit(startingBalance, paymentReserve);
        for (var entry : kit.entrySet()) {
            int denom = entry.getKey();
            int needed = 0;
            int start = denom < 0 ? BUST_SLOT : 0;
            int end = denom < 0 ? STICK_SLOTS : BUST_SLOT;
            for (int seat = 0; seat < paymentSeats; seat++) {
                int present = 0;
                for (int slot = start; slot < end; slot++) {
                    var stack = copies.get(seat).get(slot);
                    if (denomination(stack) == denom) present += stack.getCount();
                }
                needed += Math.max(0, entry.getValue() - present);
            }
            int available = 0;
            for (var inv : inventories) {
                if (inv == null) continue;
                for (int slot = BoxInventory.TILES; slot < BoxInventory.REAGENT; slot++) {
                    var stack = inv.getStackInSlot(slot);
                    if (denomination(stack) == denom) available += stack.getCount();
                }
            }
            if (available < needed) {
                var problem = cards()
                    ? (denom < 0 ? PreparationProblem.DEBT_CARDS : PreparationProblem.SCORING_CARDS)
                    : (denom < 0 ? PreparationProblem.BUST_STICKS : PreparationProblem.POINT_STICKS);
                if (!problems.contains(problem)) problems.add(problem);
            }
        }
        if (!problems.isEmpty()) return PreparedSupplies.rejected(problems);
        for (int seat = 0; seat < paymentSeats; seat++) {
            var row = copies.get(seat);
            for (var entry : kit.entrySet()) {
                int denom = entry.getKey();
                int missing = entry.getValue();
                int start = denom < 0 ? BUST_SLOT : 0;
                int end = denom < 0 ? STICK_SLOTS : BUST_SLOT;
                for (int slot = start; slot < end; slot++) {
                    if (denomination(row.get(slot)) == denom) missing -= row.get(slot).getCount();
                }
                for (var inv : inventories) {
                    if (inv == null) continue;
                    for (int slot = BoxInventory.TILES; slot < BoxInventory.REAGENT && missing > 0; slot++) {
                        var source = inv.getStackInSlot(slot);
                        if (denomination(source) != denom) continue;
                        for (int pass = 0; pass < 2 && missing > 0 && !source.isEmpty(); pass++) {
                            for (int target = start; target < end && missing > 0 && !source.isEmpty(); target++) {
                                var stack = row.get(target);
                                if (pass == 0 && sameStack(source, stack)) {
                                    int count = Math.min(missing, Math.min(source.getCount(), stack.getMaxStackSize() - stack.getCount()));
                                    if (count > 0) {
                                        stack.grow(count);
                                        source.shrink(count);
                                        missing -= count;
                                    }
                                } else if (pass == 1 && stack.isEmpty()) {
                                    int count = Math.min(missing, Math.min(source.getCount(), source.getMaxStackSize()));
                                    row.set(target, source.splitStack(count));
                                    missing -= count;
                                }
                            }
                        }
                        if (source.isEmpty()) inv.setStackInSlot(slot, ItemStack.EMPTY);
                    }
                }
                if (missing > 0) return PreparedSupplies.rejected(List.of(PreparationProblem.DRAWER_SPACE));
            }
            if (!forceManualPayments) {
                long sum = 0;
                for (int slot = 0; slot < BUST_SLOT; slot++) {
                    var stack = row.get(slot);
                    sum += (long) denomination(stack) * stack.getCount();
                }
                if (sum != startingBalance) return PreparedSupplies.rejected(List.of(PreparationProblem.DRAWER_SPACE));
            }
        }
        for (int i = 0; i < slots; i++) {
            var inv = inventories.get(i);
            if (inv != null) inv.write(boxCopies.get(i));
        }
        return new PreparedSupplies(boxCopies, copies, List.of());
    }

    boolean prepareMatch(TableSession session, boolean automatic) {
        selectSupplies(session);
        return reserveSupplies(automatic);
    }

    private boolean reserveSupplies(boolean automatic) {
        var prepared = preparedSupplies(automatic);
        if (!prepared.problems().isEmpty()) return false;
        loading = true;
        try {
            int slots = usable();
            for (int i = 0; i < slots; i++) setStackInSlot(CASES[i], prepared.boxes().get(i));
            for (int seat = 0; seat < 4; seat++) {
                for (int slot = 0; slot < STICK_SLOTS; slot++) {
                    drawers[seat].setStackInSlot(slot, prepared.drawers().get(seat).get(slot));
                }
            }
        } finally {
            loading = false;
        }
        beginMatch();
        table.markDirty();
        return true;
    }

    /** Losslessly migrates an older virtual int-array drawer ledger into real physical stacks. */
    boolean migrateLegacyDrawers(TableSession session, PaymentDrawers legacy) {
        selectSupplies(session);
        paymentReserve = legacy.tracksReserve();
        if (!reserveSupplies(true)) return false;
        var pool = new ArrayList<ItemStack>();
        var reserves = new ArrayList<ItemStack>();
        for (int seat = 0; seat < 4; seat++) {
            for (int slot = 0; slot < STICK_SLOTS; slot++) {
                var stack = drawers[seat].getStackInSlot(slot).copy();
                if (stack.isEmpty()) continue;
                if (denomination(stack) == reserveValue()) reserves.add(stack);
                else pool.add(stack);
            }
        }
        var targetDrawers = new ArrayList<List<ItemStack>>(4);
        for (int seat = 0; seat < 4; seat++) {
            var row = new ArrayList<ItemStack>(STICK_SLOTS);
            for (int slot = 0; slot < STICK_SLOTS; slot++) row.add(ItemStack.EMPTY);
            targetDrawers.add(row);
        }
        var targetPot = new ArrayList<ItemStack>();
        for (int seat = 0; seat < paymentSeats; seat++) {
            for (int value : legacy.values()) {
                int need = legacy.seatCount(seat, value);
                if (need <= 0) continue;
                // A bust stick or debt card paid to another player lies among their ordinary sticks.
                if (!extractToRow(value < 0 ? reserves : pool, targetDrawers.get(seat), value, need, BUST_SLOT)) {
                    endMatch();
                    return false;
                }
            }
            if (legacy.hasReserve(seat)) {
                reserves.removeIf(ItemStack::isEmpty);
                if (reserves.isEmpty()) {
                    endMatch();
                    return false;
                }
                var r = reserves.removeLast();
                targetDrawers.get(seat).set(BUST_SLOT, r.splitStack(1));
                if (!r.isEmpty()) reserves.add(r);
            }
        }
        int centreNeed = legacy.centre();
        if (centreNeed > 0 && !extractToRow(pool, targetPot, 1000, centreNeed, CENTRE_SLOTS)) {
            endMatch();
            return false;
        }
        for (var stack : pool) if (!stack.isEmpty()) { endMatch(); return false; }
        for (var stack : reserves) if (!stack.isEmpty()) { endMatch(); return false; }
        loading = true;
        try {
            for (int seat = 0; seat < 4; seat++) {
                for (int slot = 0; slot < STICK_SLOTS; slot++) {
                    drawers[seat].setStackInSlot(slot, targetDrawers.get(seat).get(slot));
                }
            }
            for (int slot = 0; slot < CENTRE_SLOTS; slot++) {
                centrePot.setStackInSlot(slot, slot < targetPot.size() ? targetPot.get(slot) : ItemStack.EMPTY);
            }
        } finally {
            loading = false;
        }
        drawerVersion++;
        table.markDirty();
        return true;
    }

    private boolean extractToRow(List<ItemStack> pool, List<ItemStack> row, int denom, int count, int maxSlots) {
        int remaining = count;
        for (var source : pool) {
            if (remaining <= 0) break;
            if (source.isEmpty() || denomination(source) != denom) continue;
            while (remaining > 0 && !source.isEmpty()) {
                boolean placed = false;
                for (int i = 0; i < row.size() && i < maxSlots; i++) {
                    var target = row.get(i);
                    if (sameStack(target, source) && target.getCount() < target.getMaxStackSize()) {
                        int add = Math.min(remaining, Math.min(source.getCount(), target.getMaxStackSize() - target.getCount()));
                        target.grow(add);
                        source.shrink(add);
                        remaining -= add;
                        placed = true;
                        break;
                    }
                }
                if (placed) continue;
                int emptySlot = -1;
                if (row.size() < maxSlots) {
                    emptySlot = row.size();
                    row.add(ItemStack.EMPTY);
                } else {
                    for (int i = 0; i < maxSlots; i++) {
                        if (row.get(i).isEmpty()) { emptySlot = i; break; }
                    }
                }
                if (emptySlot < 0) return false;
                int add = Math.min(remaining, Math.min(source.getCount(), source.getMaxStackSize()));
                row.set(emptySlot, source.splitStack(add));
                remaining -= add;
            }
        }
        return remaining == 0;
    }

    /** Redistributes the match's physical supplies only when every balance can be represented. */
    boolean settleAutomatically(List<Integer> changes, int deposits) {
        if (!matchActive()) return false;
        var pool = new ArrayList<ItemStack>();
        var debts = new ArrayList<ItemStack>();
        for (int slot = 0; slot < CENTRE_SLOTS; slot++) {
            var stack = centrePot.getStackInSlot(slot);
            if (!stack.isEmpty()) pool.add(stack.copy());
        }
        var balances = new long[changes.size()];
        var rows = new ArrayList<List<ItemStack>>(changes.size());
        for (int seat = 0; seat < changes.size(); seat++) {
            var row = new ArrayList<ItemStack>();
            for (int slot = 0; slot < STICK_SLOTS; slot++) {
                var current = drawers[seat].getStackInSlot(slot);
                if (!current.isEmpty()) {
                    if (!validPaymentSupply(current)) return false;
                    int d = denomination(current);
                    if (d > 0) pool.add(current.copy());
                    else if (d == reserveValue() && current.getCount() == 1) debts.add(current.copy());
                    else return false;
                }
                if (slot != BUST_SLOT) {
                    var start = matchSticks.get(seat * STICK_SLOTS + slot);
                    balances[seat] += (long) denomination(start) * start.getCount();
                }
            }
            balances[seat] += changes.get(seat);
            rows.add(row);
        }
        for (int seat = 0; seat < balances.length; seat++) {
            if (balances[seat] < 0 && !debts.isEmpty()) {
                rows.get(seat).add(debts.removeLast());
                balances[seat] -= reserveValue();
            }
        }
        var pot = new ArrayList<ItemStack>();
        for (var stack : pool) {
            if (deposits > 0 && denomination(stack) == 1000) {
                int count = Math.min(deposits, stack.getCount());
                pot.add(stack.splitStack(count));
                deposits -= count;
            }
        }
        if (deposits != 0) return false;
        var mergedPot = new ArrayList<ItemStack>();
        for (var stack : pot) {
            for (var existing : mergedPot) {
                if (!stack.isEmpty() && sameStack(existing, stack) && existing.getCount() < existing.getMaxStackSize()) {
                    int add = Math.min(stack.getCount(), existing.getMaxStackSize() - existing.getCount());
                    existing.grow(add);
                    stack.shrink(add);
                }
            }
            if (!stack.isEmpty()) mergedPot.add(stack);
        }
        if (mergedPot.size() > CENTRE_SLOTS) return false;
        pool.removeIf(ItemStack::isEmpty);
        pool.sort((a, b) -> Integer.compare(denomination(b), denomination(a)));
        var order = new ArrayList<Integer>(balances.length);
        for (int i = 0; i < balances.length; i++) order.add(i);
        order.sort((a, b) -> Long.compare(balances[a], balances[b]));
        for (int seat : order) {
            var row = rows.get(seat);
            long remaining = balances[seat];
            if (remaining < 0 || remaining > Integer.MAX_VALUE || !takePayment(pool, row, (int) remaining)) return false;
            while (row.size() < BUST_SLOT) row.add(ItemStack.EMPTY);
            boolean hasReserve = row.stream().anyMatch(s -> denomination(s) == reserveValue());
            row.add(hasReserve || debts.isEmpty() ? ItemStack.EMPTY : debts.removeLast());
        }
        if (!debts.isEmpty() || pool.stream().anyMatch(s -> !s.isEmpty())) return false;
        loading = true;
        try {
            for (int seat = 0; seat < rows.size(); seat++) {
                for (int slot = 0; slot < STICK_SLOTS; slot++) {
                    drawers[seat].setStackInSlot(slot, rows.get(seat).get(slot));
                }
            }
            for (int slot = 0; slot < CENTRE_SLOTS; slot++) {
                centrePot.setStackInSlot(slot, slot < mergedPot.size() ? mergedPot.get(slot) : ItemStack.EMPTY);
            }
        } finally {
            loading = false;
        }
        drawerVersion++;
        table.markDirty();
        return true;
    }

    private boolean takePayment(List<ItemStack> pool, List<ItemStack> row, int remaining) {
        if (remaining == 0) return true;
        int unit = paymentMedium.unit();
        if (remaining % unit != 0) return false;
        long total = 0;
        for (var s : pool) total += (long) denomination(s) * s.getCount();
        if (remaining > total) return false;
        remaining /= unit;
        var source = new int[remaining + 1];
        java.util.Arrays.fill(source, -1);
        source[0] = -2;
        for (int index = 0; index < pool.size() && source[remaining] < 0; index++) {
            var stack = pool.get(index);
            int value = denomination(stack) / unit;
            for (int copy = 0; copy < stack.getCount() && source[remaining] < 0; copy++) {
                for (int sum = remaining; sum >= value; sum--) {
                    if (source[sum] == -1 && source[sum - value] != -1) source[sum] = index;
                }
            }
        }
        if (source[remaining] == -1) return false;
        while (remaining > 0) {
            var stack = pool.get(source[remaining]);
            remaining -= denomination(stack) / unit;
            var item = stack.splitStack(1);
            ItemStack target = null;
            for (var slot : row) {
                if (sameStack(slot, item) && slot.getCount() < slot.getMaxStackSize()) {
                    target = slot;
                    break;
                }
            }
            if (target != null) target.grow(1);
            else if (row.size() < BUST_SLOT) row.add(item);
            else return false;
        }
        return true;
    }

    void returnSticks(ItemStack carried, int side, boolean fromReserve) {
        if (carried.isEmpty()) return;
        if (carried.getItem() != paymentItem() || !validPaymentSupply(carried) || denomination(carried) == 0)
            throw new IllegalArgumentException("Not an active table payment supply");
        returnToDrawers(carried, side, fromReserve);
        if (!carried.isEmpty()) {
            // Split stacks can take up every slot. What does not fit after joining them is left in the hand.
            for (var drawer : drawers) joinStacks(drawer);
            returnToDrawers(carried, side, fromReserve);
        }
        onDrawerChanged();
    }

    private void returnToDrawers(ItemStack carried, int side, boolean fromReserve) {
        int own = Math.floorMod(side, drawers.length);
        returnToDrawer(carried, drawers[own], fromReserve);
        int seats = Math.max(1, Math.min(drawers.length, paymentSeats));
        int start = Math.floorMod(side, seats);
        for (int offset = 0; offset < seats && !carried.isEmpty(); offset++) {
            int index = (start + offset) % seats;
            if (index != own) returnToDrawer(carried, drawers[index], fromReserve);
        }
    }

    private static void joinStacks(ItemStackHandler drawer) {
        for (int slot = 1; slot < BUST_SLOT; slot++) {
            var stack = drawer.getStackInSlot(slot);
            for (int first = 0; first < slot && !stack.isEmpty(); first++) {
                var target = drawer.getStackInSlot(first);
                int count = sameStack(target, stack) ? Math.min(stack.getCount(), target.getMaxStackSize() - target.getCount()) : 0;
                if (count <= 0) continue;
                target.grow(count);
                stack.shrink(count);
            }
            if (stack.isEmpty()) drawer.setStackInSlot(slot, ItemStack.EMPTY);
        }
    }

    private void returnToDrawer(ItemStack carried, ItemStackHandler drawer, boolean fromReserve) {
        if (carried.isEmpty()) return;
        if (denomination(carried) != reserveValue()) {
            returnToNormalSlots(carried, drawer);
            return;
        }
        if (fromReserve) {
            returnToReserveSlot(carried, drawer);
            returnToNormalSlots(carried, drawer);
        } else {
            returnToNormalSlots(carried, drawer);
            returnToReserveSlot(carried, drawer);
        }
    }

    private static void returnToReserveSlot(ItemStack carried, ItemStackHandler drawer) {
        if (!carried.isEmpty() && drawer.getStackInSlot(BUST_SLOT).isEmpty()) {
            drawer.setStackInSlot(BUST_SLOT, carried.splitStack(1));
        }
    }

    private static void returnToNormalSlots(ItemStack carried, ItemStackHandler drawer) {
        for (int pass = 0; pass < 2 && !carried.isEmpty(); pass++) {
            for (int slot = 0; slot < BUST_SLOT && !carried.isEmpty(); slot++) {
                var target = drawer.getStackInSlot(slot);
                if (pass == 0 && sameStack(target, carried)) {
                    int count = Math.min(carried.getCount(), target.getMaxStackSize() - target.getCount());
                    if (count > 0) {
                        target.grow(count);
                        carried.shrink(count);
                    }
                } else if (pass == 1 && target.isEmpty()) {
                    drawer.setStackInSlot(slot, carried.splitStack(carried.getMaxStackSize()));
                }
            }
        }
    }

    void returnCentreSticks(ItemStack carried, int fallbackSide) {
        if (carried.isEmpty()) return;
        if (carried.getItem() != Equipment.STICK || !validPaymentSupply(carried) || denomination(carried) != 1000) {
            returnSticks(carried, fallbackSide, false);
            return;
        }
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = 0; slot < CENTRE_SLOTS && !carried.isEmpty(); slot++) {
                var target = centrePot.getStackInSlot(slot);
                if (pass == 0 && sameStack(target, carried)) {
                    int count = Math.min(carried.getCount(), target.getMaxStackSize() - target.getCount());
                    if (count > 0) {
                        target.grow(count);
                        carried.shrink(count);
                    }
                } else if (pass == 1 && target.isEmpty()) {
                    centrePot.setStackInSlot(slot, carried.splitStack(carried.getMaxStackSize()));
                }
            }
        }
        if (!carried.isEmpty()) returnSticks(carried, fallbackSide, false);
        else onDrawerChanged();
    }

    @Override public int getSlotLimit(int slot) { return 1; }
    @Override public boolean isItemValid(int slot, @Nonnull ItemStack stack) {
        return switch (slot) {
            case 0, SECOND -> BoxInventory.valid(stack);
            case MAGAZINE -> table.getBlockType() == MchjongLegacy.AUTOMATIC && stack.getItem() == Equipment.MAGAZINE;
            case THIRD, FOURTH -> usable() == 4 && BoxInventory.valid(stack);
            case CLOTH -> stack.getItem() == Equipment.CLOTH;
            case SCORER -> table.getBlockType() == MchjongLegacy.MANUAL && stack.getItem() == Equipment.SCORER;
            case BAG -> table.getBlockType() == MchjongLegacy.MANUAL && stack.getItem() == Equipment.TILE_BAG;
            default -> stack.getItem() == MchjongLegacy.DICE;
        };
    }

    @Override protected void onContentsChanged(int slot) {
        if (table.getWorld() != null && table.getWorld().isRemote) return;
        if (slot == CLOTH && !getStackInSlot(CLOTH).isEmpty()) legacyCloth = false;
        design = null;
        glassDesign = null;
        activeBox = -1;
        glassBox = -1;
        table.equipmentChanged();
        refreshSelectionForGui();
        refresh();
    }

    boolean manualPayments() { return manualPayments; }
    boolean alternateBoxes() { return alternateBoxes; }
    boolean requiresGlassSet() { return requiresGlassSet; }
    boolean hasTileBag() { return getStackInSlot(BAG).getItem() == Equipment.TILE_BAG; }
    boolean hasMagazine() { return getStackInSlot(MAGAZINE).getItem() == Equipment.MAGAZINE; }
    boolean hasCloth() { return appearance.cloth() >= 0 || !getStackInSlot(CLOTH).isEmpty() || legacyCloth; }
    int activeBox() { return activeBox; }
    int glassBox() { return glassBox; }

    void setManualPayments(boolean enabled) {
        if (manualPayments == enabled) return;
        manualPayments = enabled;
        table.equipmentChanged();
        refresh();
    }

    void setAlternateBoxes(boolean enabled) {
        if (alternateBoxes == enabled) return;
        alternateBoxes = enabled;
        table.equipmentChanged();
    }

    boolean magazineLocked() {
        return !getStackInSlot(THIRD).isEmpty() || !getStackInSlot(FOURTH).isEmpty();
    }

    ItemStack installCloth(ItemStack source) {
        var previous = getStackInSlot(CLOTH).copy();
        legacyCloth = false;
        setStackInSlot(CLOTH, Equipment.one(source));
        return previous;
    }

    ItemStack removeCloth() {
        var current = getStackInSlot(CLOTH);
        if (current.isEmpty()) return ItemStack.EMPTY;
        legacyCloth = false;
        var removed = current.copy();
        setStackInSlot(CLOTH, ItemStack.EMPTY);
        return removed;
    }

    List<ItemStack> drainLegacyDice() {
        var drained = new ArrayList<ItemStack>();
        for (int i = 1; i <= 3; i++) {
            var stack = getStackInSlot(i);
            if (!stack.isEmpty()) {
                drained.add(stack.copy());
                setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        return drained;
    }

    private int usable() {
        // The block is unknown while the table loads, but only an automatic one ever holds a magazine.
        var type = table.getBlockType();
        return hasMagazine() && (type == null || type == MchjongLegacy.AUTOMATIC) ? 4 : 2;
    }

    private BoxInventory inventory(int i) {
        var box = getStackInSlot(CASES[i]);
        return BoxInventory.valid(box) ? new BoxInventory(box) : null;
    }

    boolean supplied(int dice) {
        boolean box = false;
        for (int i = 0; i < usable(); i++) {
            var inventory = inventory(i);
            if (inventory == null) continue;
            box = true;
            dice -= inventory.getStackInSlot(BoxInventory.DICE).getCount();
        }
        for (int i = 1; i <= 3; i++) if (getStackInSlot(i).getItem() == MchjongLegacy.DICE) dice--;
        return box && dice <= 0;
    }

    boolean physical() {
        for (int i = 0; i < usable(); i++) {
            if (!getStackInSlot(CASES[i]).isEmpty()) return true;
        }
        return false;
    }

    /** A new room starts as four-player Riichi mahjong and adopts whichever red fives its box has. */
    List<PreparationProblem> missingForNewRoom() {
        var problems = new ArrayList<PreparationProblem>();
        if (!hasCloth()) problems.add(PreparationProblem.CLOTH);
        if (java.util.Arrays.stream(RedFives.values()).noneMatch(reds -> canSupplyReds(false, reds)))
            problems.addAll(select(BoxInventory.requirementCounts(Tile.set(false, RedFives.THREE)), false, false).problems());
        if (table.getBlockType() != MchjongLegacy.AUTOMATIC && !supplied(2) && !problems.contains(PreparationProblem.DICE))
            problems.add(PreparationProblem.DICE);
        return problems;
    }

    void refreshSelectionForGui() {
        var session = table.session();
        List<Integer> required = session != null ? session.requiredTiles() : Tile.set(false, RedFives.THREE);
        boolean glass = session != null && session.requiresGlassSet();
        requiresGlassSet = glass;
        if (glass) {
            selectGlassSet(required, false);
        } else {
            glassBox = -1;
            glassDesign = null;
            select(BoxInventory.requirementCounts(required), false, false);
        }
    }

    private static boolean opaque(Equipment.Material material) { return material != Equipment.Material.GLASS; }
    private static boolean glass(Equipment.Material material) { return material == Equipment.Material.GLASS; }

    private BoxInventory.Check select(int[] required, boolean rotate, boolean notify) {
        int slots = usable();
        int start = activeBox >= 0 && activeBox < slots ? activeBox : 0;
        BoxInventory.Check best = null;
        for (int offset = rotate ? 1 : 0; offset < slots; offset++) {
            int next = (start + offset) % slots;
            var check = BoxInventory.inspectBox(getStackInSlot(CASES[next]), required, _ -> true);
            if (check.design() != null) {
                if (next != activeBox || !check.design().equals(design)) {
                    activeBox = next;
                    design = check.design();
                    if (notify) refresh();
                }
                return check;
            }
            if (best == null || check.missing() < best.missing()
                || check.missing() == best.missing() && !getStackInSlot(CASES[next]).isEmpty()) {
                best = check;
            }
        }
        if (!rotate && (activeBox != -1 || design != null)) {
            activeBox = -1;
            design = null;
            if (notify) refresh();
        }
        return best != null ? best : new BoxInventory.Check(null, List.of(PreparationProblem.CASE), 1);
    }

    private boolean hasAlternateBox(List<Integer> required) {
        int slots = usable();
        if (activeBox < 0 || activeBox >= slots) return false;
        var counts = BoxInventory.requirementCounts(required);
        for (int offset = 1; offset < slots; offset++) {
            int next = (activeBox + offset) % slots;
            if (BoxInventory.inspectBox(getStackInSlot(CASES[next]), counts, _ -> true).design() != null) return true;
        }
        return false;
    }

    boolean rotate(TableSession session) {
        return !requiresGlassSet && alternateBoxes
            && select(BoxInventory.requirementCounts(session.requiredTiles()), true, true).design() != null;
    }

    private List<PreparationProblem> selectGlassSetAll(List<Integer> required, boolean notify) {
        var opaqueRequired = BoxInventory.glassRequirementCounts(required, false);
        var glassRequired = BoxInventory.glassRequirementCounts(required, true);
        int slots = usable();
        var opaqueChecks = new BoxInventory.Check[slots];
        var glassChecks = new BoxInventory.Check[slots];
        for (int i = 0; i < slots; i++) {
            var box = getStackInSlot(CASES[i]);
            opaqueChecks[i] = BoxInventory.inspectBox(box, opaqueRequired, TableEquipment::opaque);
            glassChecks[i] = BoxInventory.inspectBox(box, glassRequired, TableEquipment::glass);
        }
        for (int o = 0; o < slots; o++) {
            var opaque = opaqueChecks[o].design();
            if (opaque == null) continue;
            for (int g = 0; g < slots; g++) {
                var glass = glassChecks[g].design();
                if (glass != null && opaque.preset().equals(glass.preset())) {
                    if (o != activeBox || !opaque.equals(design) || g != glassBox || !glass.equals(glassDesign)) {
                        activeBox = o;
                        design = opaque;
                        glassBox = g;
                        glassDesign = glass;
                        if (notify) refresh();
                    }
                    return List.of();
                }
            }
        }
        boolean hasOpaque = false, hasGlass = false;
        BoxInventory.Check bestOpaque = null;
        for (int i = 0; i < slots; i++) {
            if (opaqueChecks[i].design() != null) hasOpaque = true;
            if (glassChecks[i].design() != null) hasGlass = true;
            var check = opaqueChecks[i];
            if (check.design() == null && (bestOpaque == null || check.missing() < bestOpaque.missing()
                || check.missing() == bestOpaque.missing() && !getStackInSlot(CASES[i]).isEmpty())) {
                bestOpaque = check;
            }
        }
        if (activeBox != -1 || glassBox != -1 || design != null || glassDesign != null) {
            activeBox = -1;
            glassBox = -1;
            design = null;
            glassDesign = null;
            if (notify) refresh();
        }
        if (hasOpaque && hasGlass) return List.of(PreparationProblem.FACE);
        var problems = new ArrayList<PreparationProblem>();
        if (!hasOpaque && bestOpaque != null) problems.addAll(bestOpaque.problems());
        if (!hasGlass) problems.add(PreparationProblem.GLASS_TILES);
        return List.copyOf(problems);
    }

    private PreparationProblem selectGlassSet(List<Integer> required, boolean notify) {
        var problems = selectGlassSetAll(required, notify);
        return problems.isEmpty() ? null : problems.getFirst();
    }

    /** Match only a supported stock option in the lobby. Never alter a saved game during restoration. */
    private List<PreparationProblem> selectSetAll(TableSession session) {
        var check = select(BoxInventory.requirementCounts(session.requiredTiles()), false, true);
        if (check.design() != null) return List.of();
        if (!session.lobby()) return check.problems().isEmpty() ? List.of(PreparationProblem.UNIFORM_SET) : check.problems();
        if (session instanceof RiichiSession riichi) {
            for (var reds : new RedFives[]{RedFives.THREE, RedFives.FOUR, RedFives.NONE}) {
                if (reds == riichi.rules().redFives() || !riichi.rules().preset().allows(reds)) continue;
                if (hasMatchingBox(Tile.set(riichi.rules().sanma(), reds)) && riichi.configureStockRedFives(reds)) {
                    var selected = select(BoxInventory.requirementCounts(session.requiredTiles()), false, true);
                    if (selected.design() != null) return List.of();
                }
            }
        } else if (session instanceof FreePlaySession free) {
            var sets = free.profile().tileSets();
            for (int i = 0; i < sets.size(); i++) {
                if (i != free.tileSet() && hasMatchingBox(sets.get(i).tiles()) && free.configureTileSet(i)) {
                    var selected = select(BoxInventory.requirementCounts(session.requiredTiles()), false, true);
                    if (selected.design() != null) return List.of();
                }
            }
        }
        return check.problems().isEmpty() ? List.of(PreparationProblem.UNIFORM_SET) : check.problems();
    }

    boolean canSupplyReds(boolean sanma, RedFives reds) {
        var required = BoxInventory.requirementCounts(Tile.set(sanma, reds));
        int slots = usable();
        for (int i = 0; i < slots; i++) {
            if (BoxInventory.inspectBox(getStackInSlot(CASES[i]), required, _ -> true).design() != null) return true;
        }
        return false;
    }

    /** Six public capability bits, not an inventory dump: three compositions per player count. */
    int redOptions() {
        int mask = 0;
        for (boolean sanma : new boolean[]{false, true}) {
            for (var reds : RedFives.values()) {
                if (canSupplyReds(sanma, reds)) mask |= 1 << ((sanma ? 3 : 0) + reds.ordinal());
            }
        }
        return mask;
    }

    private boolean hasMatchingBox(List<Integer> required) {
        var counts = BoxInventory.requirementCounts(required);
        int slots = usable();
        for (int i = 0; i < slots; i++) {
            if (BoxInventory.inspectBox(getStackInSlot(CASES[i]), counts, _ -> true).design() != null) return true;
        }
        return false;
    }

    PreparationProblem prepare(TableSession session, boolean automatic) {
        var problems = prepareAll(session, automatic);
        return problems.isEmpty() ? null : problems.getFirst();
    }

    List<PreparationProblem> prepareAll(TableSession session, boolean automatic) {
        requiresGlassSet = session.requiresGlassSet();
        var problems = new ArrayList<PreparationProblem>();
        if (!hasCloth()) problems.add(PreparationProblem.CLOTH);
        if (!automatic && requiresGlassSet && !hasTileBag()) problems.add(PreparationProblem.TILE_BAG);
        for (var p : selectBoxes(session, automatic)) if (!problems.contains(p)) problems.add(p);
        if (!automatic && session.diceCount() > 0 && !supplied(session.diceCount()))
            if (!problems.contains(PreparationProblem.DICE)) problems.add(PreparationProblem.DICE);
        if (!automatic || manualPayments || session instanceof FreePlaySession) {
            selectSupplies(session);
            for (var p : preparedSupplies(automatic).problems()) {
                if (!problems.contains(p)) problems.add(p);
            }
        }
        return List.copyOf(problems);
    }

    /** Finds the boxes of a running match again, for their look and the pace of the deal; its supplies stay as they are. */
    void restoreSelection(TableSession session, boolean automatic) {
        requiresGlassSet = session.requiresGlassSet();
        selectBoxes(session, automatic);
        refresh();
    }

    private List<PreparationProblem> selectBoxes(TableSession session, boolean automatic) {
        List<PreparationProblem> problems;
        if (requiresGlassSet) problems = selectGlassSetAll(session.requiredTiles(), true);
        else {
            glassBox = -1;
            glassDesign = null;
            problems = selectSetAll(session);
        }
        session.configureDeal(problems.isEmpty() && automatic && !requiresGlassSet && alternateBoxes
            && hasAlternateBox(session.requiredTiles()));
        return problems;
    }

    void placed(ItemStack stack) {
        wood = Equipment.wood(stack);
        refresh();
    }

    private TableAppearance project() {
        var cloth = getStackInSlot(CLOTH);
        int color = cloth.isEmpty() ? legacyCloth ? EnumDyeColor.CYAN.getMetadata() : -1 : Equipment.cloth(cloth);
        var selected = design;
        if (selected == null) {
            var inventory = activeBox >= 0 && activeBox < usable() ? inventory(activeBox) : null;
            var tile = inventory != null ? inventory.firstTile() : ItemStack.EMPTY;
            selected = new BoxInventory.Design(Equipment.material(tile), Equipment.color(tile),
                tile.isEmpty() ? "" : Equipment.preset(tile));
        }
        int glassBack = glassDesign != null ? glassDesign.back() : -1;
        String glassBackPreset = glassDesign != null ? glassDesign.backPreset() : "";
        return new TableAppearance(wood, color, getStackInSlot(SCORER).getItem() == Equipment.SCORER,
            selected.material(), selected.back(), selected.preset(), glassBack, table.manualPayments(),
            selected.backPreset(), glassBackPreset);
    }

    TableAppearance appearance() { return appearance; }
    void acceptAppearance(NBTTagCompound tag) { appearance = TableAppearance.read(tag); }

    void refresh() {
        table.markDirty();
        var next = project();
        if (next.equals(appearance)) return;
        appearance = next;
        var world = table.getWorld();
        if (world == null || world.isRemote) return;
        var state = world.getBlockState(table.getPos());
        world.notifyBlockUpdate(table.getPos(), state, state, 2);
    }

    @Override public NBTTagCompound serializeNBT() {
        var tag = super.serializeNBT();
        tag.setString("Wood", wood.key);
        tag.setInteger("ActiveBox", activeBox);
        if (glassBox >= 0) tag.setInteger("GlassBox", glassBox);
        tag.setBoolean("LegacyCloth", legacyCloth);
        tag.setBoolean("ManualPayments", manualPayments);
        tag.setBoolean("AlternateBoxes", alternateBoxes);
        var storedDrawers = new NBTTagList();
        for (int side = 0; side < 4; side++) {
            for (int slot = 0; slot < STICK_SLOTS; slot++) {
                storedDrawers.appendTag(drawers[side].getStackInSlot(slot).serializeNBT());
            }
        }
        tag.setTag("StickDrawers", storedDrawers);
        var storedMatch = new NBTTagList();
        for (var stack : matchSticks) storedMatch.appendTag(stack.serializeNBT());
        if (storedMatch.tagCount() > 0) tag.setTag("MatchSticks", storedMatch);
        var storedPot = new NBTTagList();
        for (int slot = 0; slot < CENTRE_SLOTS; slot++) {
            var stack = centrePot.getStackInSlot(slot);
            if (!stack.isEmpty()) storedPot.appendTag(stack.serializeNBT());
        }
        if (storedPot.tagCount() > 0) tag.setTag("RiichiPot", storedPot);
        return tag;
    }

    @Override public void deserializeNBT(NBTTagCompound tag) {
        var copy = tag.copy();
        copy.setInteger("Size", SIZE);
        super.deserializeNBT(copy);
        activeBox = tag.hasKey("ActiveBox", 99) ? Math.clamp(tag.getInteger("ActiveBox"), -1, usable() - 1) : -1;
        glassBox = tag.hasKey("GlassBox", 99) ? Math.clamp(tag.getInteger("GlassBox"), -1, usable() - 1) : -1;
        manualPayments = tag.getBoolean("ManualPayments");
        alternateBoxes = tag.getBoolean("AlternateBoxes");
        hasSavedDrawers = tag.hasKey("StickDrawers", 9) || tag.hasKey("MatchSticks", 9);
        loading = true;
        try {
            var storedDrawers = tag.getTagList("StickDrawers", 10);
            for (int side = 0; side < 4; side++) {
                for (int slot = 0; slot < STICK_SLOTS; slot++) {
                    int idx = side * STICK_SLOTS + slot;
                    drawers[side].setStackInSlot(slot, idx < storedDrawers.tagCount()
                        ? new ItemStack(storedDrawers.getCompoundTagAt(idx)) : ItemStack.EMPTY);
                }
            }
            var storedMatch = tag.getTagList("MatchSticks", 10);
            if (storedMatch.tagCount() == 4 * STICK_SLOTS) {
                var list = new ArrayList<ItemStack>(storedMatch.tagCount());
                for (int i = 0; i < storedMatch.tagCount(); i++) {
                    list.add(new ItemStack(storedMatch.getCompoundTagAt(i)));
                }
                matchSticks = List.copyOf(list);
            } else {
                matchSticks = List.of();
            }
            var storedPot = tag.getTagList("RiichiPot", 10);
            for (int slot = 0; slot < CENTRE_SLOTS; slot++) {
                centrePot.setStackInSlot(slot, slot < storedPot.tagCount()
                    ? new ItemStack(storedPot.getCompoundTagAt(slot)) : ItemStack.EMPTY);
            }
        } finally {
            loading = false;
        }
        design = null;
        glassDesign = null;
        wood = Equipment.Material.find(tag.getString("Wood"), Equipment.Material.OAK);
        if (!wood.wood()) wood = Equipment.Material.OAK;
        // Old tables rendered a fixed cyan cloth; don't create a free item or silently change the existing world.
        legacyCloth = tag.hasKey("LegacyCloth") ? tag.getBoolean("LegacyCloth") : !tag.isEmpty();
        appearance = project();
    }
}
