package top.skyeyefast.mchjong.legacy;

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

/** Slots 0–3 retain their original positions in old saves. Cloth, scorer, extra cases, magazine, and tile bag are appended. */
final class TableEquipment extends ItemStackHandler {
    static final int CLOTH = 4, SCORER = 5, SECOND = 6, MAGAZINE = 7, THIRD = 8, FOURTH = 9, BAG = 10, SIZE = 11;
    private static final int[] CASES = {0, SECOND, THIRD, FOURTH};
    private int activeBox, glassBox = -1;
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
        activeBox = 0;
        glassBox = -1;
        table.equipmentChanged();
        refresh();
    }

    boolean manualPayments() { return manualPayments; }
    boolean alternateBoxes() { return alternateBoxes; }
    boolean requiresGlassSet() { return requiresGlassSet; }
    boolean hasTileBag() { return getStackInSlot(BAG).getItem() == Equipment.TILE_BAG; }

    void setManualPayments(boolean enabled) {
        if (manualPayments == enabled) return;
        manualPayments = enabled;
        table.equipmentChanged();
    }

    void setAlternateBoxes(boolean enabled) {
        if (alternateBoxes == enabled) return;
        alternateBoxes = enabled;
        table.equipmentChanged();
    }

    boolean magazineLocked() {
        return !getStackInSlot(THIRD).isEmpty() || !getStackInSlot(FOURTH).isEmpty();
    }

    private int usable() {
        return getStackInSlot(MAGAZINE).getItem() == Equipment.MAGAZINE ? 4 : 2;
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
            var box = getStackInSlot(CASES[i]);
            if (BoxInventory.physical(box)) return true;
        }
        return false;
    }

    private boolean select(List<Integer> required, boolean rotate, boolean commit) {
        int slots = usable();
        for (int offset = rotate ? 1 : 0; offset < slots; offset++) {
            int next = (activeBox + offset) % slots;
            var contents = inventory(next);
            var candidate = contents == null ? null : contents.select(required);
            if (candidate == null) continue;
            if (commit && (next != activeBox || !candidate.equals(design))) {
                activeBox = next;
                design = candidate;
                refresh();
            }
            return true;
        }
        return false;
    }

    boolean rotate(TableSession session) {
        return !requiresGlassSet && alternateBoxes && physical() && select(session.requiredTiles(), true, true);
    }

    private boolean selectGlassSet(List<Integer> required) {
        int slots = usable();
        int opaqueSlot = -1, glassSlot = -1;
        BoxInventory.Design opaque = null, glass = null;
        for (int i = 0; i < slots; i++) {
            var contents = inventory(i);
            if (contents == null) continue;
            if (opaque == null) {
                var candidate = contents.select(required, m -> m != Equipment.Material.GLASS);
                if (candidate != null) { opaqueSlot = i; opaque = candidate; }
            }
            if (glass == null) {
                var candidate = contents.select(required, m -> m == Equipment.Material.GLASS);
                if (candidate != null) { glassSlot = i; glass = candidate; }
            }
        }
        if (opaque == null || glass == null) return false;
        if (opaqueSlot != activeBox || !opaque.equals(design) || glassSlot != glassBox || !glass.equals(glassDesign)) {
            activeBox = opaqueSlot;
            design = opaque;
            glassBox = glassSlot;
            glassDesign = glass;
            refresh();
        }
        return true;
    }

    /** Match only a supported stock option in the lobby. Never alter a saved game during restoration. */
    private boolean selectSet(TableSession session) {
        if (select(session.requiredTiles(), false, true)) return true;
        if (!session.lobby()) return false;
        if (session instanceof RiichiSession riichi) {
            for (var reds : new RedFives[]{RedFives.THREE, RedFives.FOUR, RedFives.NONE}) {
                if (reds == riichi.rules().redFives() || !riichi.rules().preset().allows(reds)) continue;
                if (select(Tile.set(riichi.rules().sanma(), reds), false, false) && riichi.configureStockRedFives(reds))
                    return select(session.requiredTiles(), false, true);
            }
        } else if (session instanceof FreePlaySession free) {
            var sets = free.profile().tileSets();
            for (int i = 0; i < sets.size(); i++) {
                if (i != free.tileSet() && select(sets.get(i).tiles(), false, false) && free.configureTileSet(i))
                    return select(session.requiredTiles(), false, true);
            }
        }
        return false;
    }

    PreparationProblem prepare(TableSession session, boolean automatic) {
        requiresGlassSet = session.requiresGlassSet();
        session.configureDeal(false);
        if (!automatic && requiresGlassSet && !hasTileBag()) return PreparationProblem.TILE_BAG;
        if (!automatic && session.diceCount() > 0 && !supplied(session.diceCount())) return PreparationProblem.DICE;
        // A pre-port table/box had no physical components. Keep that world playable until a real set is installed.
        if (!physical()) return automatic && manualPayments ? PreparationProblem.CASE : requiresGlassSet ? PreparationProblem.GLASS_TILES : null;
        if (appearance.cloth() < 0) return PreparationProblem.CLOTH;
        if (requiresGlassSet) {
            if (!selectGlassSet(session.requiredTiles())) return PreparationProblem.GLASS_TILES;
        } else {
            glassBox = -1;
            glassDesign = null;
            if (!selectSet(session)) return PreparationProblem.UNIFORM_SET;
        }
        session.configureDeal(automatic && !requiresGlassSet && alternateBoxes && select(session.requiredTiles(), true, false));
        if (automatic && !manualPayments && !(session instanceof FreePlaySession)) return null;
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
            if (entry.getKey() < 0) return cards ? PreparationProblem.DEBT_CARDS : PreparationProblem.BUST_STICKS;
            return cards ? PreparationProblem.SCORING_CARDS : PreparationProblem.POINT_STICKS;
        }
        return null;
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
            var inventory = inventory(activeBox);
            var tile = inventory != null ? inventory.firstTile() : ItemStack.EMPTY;
            selected = new BoxInventory.Design(Equipment.material(tile), Equipment.color(tile),
                tile.isEmpty() ? "" : Equipment.preset(tile));
        }
        int glassBack = glassDesign != null ? glassDesign.back() : -1;
        return new TableAppearance(wood, color, getStackInSlot(SCORER).getItem() == Equipment.SCORER,
            selected.material(), selected.back(), selected.preset(), glassBack);
    }

    TableAppearance appearance() { return appearance; }
    void acceptAppearance(NBTTagCompound tag) { appearance = TableAppearance.read(tag); }

    private void refresh() {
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
        activeBox = Math.clamp(tag.getInteger("ActiveBox"), 0, usable() - 1);
        glassBox = tag.hasKey("GlassBox", 99) ? Math.clamp(tag.getInteger("GlassBox"), -1, usable() - 1) : -1;
        manualPayments = tag.getBoolean("ManualPayments");
        alternateBoxes = tag.getBoolean("AlternateBoxes");
        design = null;
        glassDesign = null;
        wood = Equipment.Material.find(tag.getString("Wood"), Equipment.Material.OAK);
        if (!wood.wood()) wood = Equipment.Material.OAK;
        // Old tables rendered a fixed cyan cloth; don't create a free item or silently change the existing world.
        legacyCloth = !tag.hasKey("LegacyCloth") || tag.getBoolean("LegacyCloth");
        appearance = project();
    }
}
