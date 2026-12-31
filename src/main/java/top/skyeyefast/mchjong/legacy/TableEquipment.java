package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nonnull;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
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
    private static final int[] CASES = {0, SECOND, THIRD, FOURTH};
    private int activeBox = -1, glassBox = -1;
    private BoxInventory.Design design, glassDesign;
    private final TableEntity table;
    private Equipment.Material wood = Equipment.Material.OAK;
    private boolean legacyCloth, manualPayments, alternateBoxes, requiresGlassSet;
    private TableAppearance appearance = TableAppearance.EMPTY;

    TableEquipment(TableEntity table) {
        super(SIZE);
        this.table = table;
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
        return table.getBlockType() == MchjongLegacy.AUTOMATIC && hasMagazine() ? 4 : 2;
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

    boolean readyForDefault() {
        var session = table.session();
        if (session != null) {
            return hasCloth() && activeBox >= 0
                && (table.getBlockType() == MchjongLegacy.AUTOMATIC || !session.requiresGlassSet() || hasTileBag());
        }
        refreshSelectionForGui();
        return hasCloth() && activeBox >= 0
            && (table.getBlockType() == MchjongLegacy.AUTOMATIC || !requiresGlassSet || hasTileBag());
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
        session.configureDeal(false);
        var problems = new ArrayList<PreparationProblem>();
        if (!hasCloth()) problems.add(PreparationProblem.CLOTH);
        if (!automatic && requiresGlassSet && !hasTileBag()) problems.add(PreparationProblem.TILE_BAG);
        List<PreparationProblem> boxProblems;
        if (requiresGlassSet) {
            boxProblems = selectGlassSetAll(session.requiredTiles(), true);
        } else {
            glassBox = -1;
            glassDesign = null;
            boxProblems = selectSetAll(session);
        }
        for (var p : boxProblems) if (!problems.contains(p)) problems.add(p);
        if (boxProblems.isEmpty()) {
            session.configureDeal(automatic && !requiresGlassSet && alternateBoxes && hasAlternateBox(session.requiredTiles()));
        }
        if (!automatic && session.diceCount() > 0 && !supplied(session.diceCount()))
            if (!problems.contains(PreparationProblem.DICE)) problems.add(PreparationProblem.DICE);
        if (!automatic || manualPayments || session instanceof FreePlaySession) {
            var kit = session.paymentMedium().startingKit(session.startingPaymentBalance(),
                !(session instanceof FreePlaySession) && session.requiresPaymentReserve());
            boolean cards = session.paymentMedium() == PaymentMedium.SCORING_CARDS;
            var item = cards ? Equipment.CARD : Equipment.STICK;
            var counts = new java.util.HashMap<Integer, Integer>();
            for (int i = 0; i < usable(); i++) {
                var box = inventory(i);
                if (box == null) continue;
                for (int slot = BoxInventory.TILES; slot < BoxInventory.REAGENT; slot++) {
                    var stack = box.getStackInSlot(slot);
                    if (stack.getItem() == item) counts.merge(Equipment.points(stack), stack.getCount(), Integer::sum);
                }
            }
            for (var entry : kit.entrySet()) {
                if (counts.getOrDefault(entry.getKey(), 0) >= entry.getValue() * session.capacity()) continue;
                var problem = entry.getKey() < 0
                    ? (cards ? PreparationProblem.DEBT_CARDS : PreparationProblem.BUST_STICKS)
                    : (cards ? PreparationProblem.SCORING_CARDS : PreparationProblem.POINT_STICKS);
                if (!problems.contains(problem)) problems.add(problem);
            }
        }
        return List.copyOf(problems);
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
        return new TableAppearance(wood, color, getStackInSlot(SCORER).getItem() == Equipment.SCORER,
            selected.material(), selected.back(), selected.preset(), glassBack, table.manualPayments(),
            selected.backPreset());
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
        design = null;
        glassDesign = null;
        wood = Equipment.Material.find(tag.getString("Wood"), Equipment.Material.OAK);
        if (!wood.wood()) wood = Equipment.Material.OAK;
        // Old tables rendered a fixed cyan cloth; don't create a free item or silently change the existing world.
        legacyCloth = tag.hasKey("LegacyCloth") ? tag.getBoolean("LegacyCloth") : !tag.isEmpty();
        appearance = project();
    }
}
