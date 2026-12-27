package top.skyeyefast.mchjong.legacy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nonnull;
import net.minecraft.init.Items;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import top.skyeyefast.mchjong.engine.RedFives;
import top.skyeyefast.mchjong.engine.Tile;

/** The carried case contains 45 tile slots, 9 payments, one reagent and one dice stack. */
final class BoxInventory extends ItemStackHandler {
    static final int TILES = 45, REAGENT = 54, DICE = 55, SIZE = 56;
    static final String CASE = "MchjongCase";
    private static final String STORAGE = "MchjongInventory";

    BoxInventory(ItemStack box) {
        super(SIZE);
        var tag = box.getTagCompound();
        if (tag != null && tag.hasKey(STORAGE, 10))
            deserializeNBT(tag.getCompoundTag(STORAGE));
    }

    static boolean physical(ItemStack box) {
        var tag = box.getTagCompound();
        return tag != null && (tag.getBoolean(CASE) || tag.hasKey(STORAGE));
    }

    void write(ItemStack box) {
        // Opening a legacy token is harmless; loading supplies into it upgrades it permanently.
        if (stacks.stream().allMatch(ItemStack::isEmpty)) {
            if (!physical(box)) return;
            box.removeSubCompound(STORAGE);
        } else Equipment.tag(box).setTag(STORAGE, serializeNBT());
        Equipment.tag(box).setBoolean(CASE, true);
    }

    // Never resize, discard invalid entries or load another container into a carrier.
    static boolean valid(ItemStack box) {
        if (box.getItem() != MchjongLegacy.BOX || box.getCount() != 1) return false;
        var root = box.getTagCompound();
        if (root == null || !root.hasKey(STORAGE)) return true;
        if (!root.hasKey(STORAGE, 10)) return false;
        var tag = root.getCompoundTag(STORAGE);
        if (tag.getInteger("Size") != SIZE || !tag.hasKey("Items", 9)) return false;
        var list = (net.minecraft.nbt.NBTTagList) tag.getTag("Items");
        if (list.tagCount() > SIZE || list.tagCount() != 0 && list.getTagType() != 10) return false;
        var seen = new boolean[SIZE];
        for (int i = 0; i < list.tagCount(); i++) {
            var data = list.getCompoundTagAt(i);
            int slot = data.getInteger("Slot");
            if (!data.hasKey("Slot", 99) || slot < 0 || slot >= SIZE || seen[slot]) return false;
            seen[slot] = true;
            var stack = new ItemStack(data);
            if (!accepts(slot, stack) || stack.getCount() > stack.getMaxStackSize()) return false;
        }
        return true;
    }

    @Override public boolean isItemValid(int slot, @Nonnull ItemStack stack) { return accepts(slot, stack); }

    static boolean accepts(int slot, ItemStack stack) {
        var tag = stack.getTagCompound();
        if (stack.isEmpty() || slot < 0 || slot >= SIZE || tag != null
                && (tag.hasKey(STORAGE) || tag.hasKey("BlockEntityTag"))) return false;
        var item = stack.getItem();
        if (slot < TILES) return Equipment.validTile(stack);
        if (slot < REAGENT) return item == Equipment.STICK && Equipment.STICKS.contains(Equipment.points(stack))
            || item == Equipment.CARD && Equipment.CARDS.contains(Equipment.points(stack));
        if (slot == DICE) return item == MchjongLegacy.DICE;
        return item == Equipment.DYE || item == Equipment.CREATIVE_DYE || item == Equipment.UNDO
            || item == Items.DYE && stack.getMetadata() >= 0 && stack.getMetadata() < 16;
    }

    int tileCount() {
        int count = 0;
        for (int i = 0; i < TILES; i++) count += getStackInSlot(i).getCount();
        return count;
    }

    ItemStack firstTile() {
        for (int i = 0; i < TILES; i++) if (!getStackInSlot(i).isEmpty()) return getStackInSlot(i);
        return ItemStack.EMPTY;
    }

    boolean complete() {
        int total = tileCount();
        if (total != 136 && total != 144) return false;
        var template = firstTile();
        int[] counts = new int[42];
        for (int i = 0; i < TILES; i++) {
            var stack = getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (Equipment.face(stack) < 0 || Equipment.material(stack) != Equipment.material(template)
                    || Equipment.color(stack) != Equipment.color(template)) return false;
            counts[Equipment.face(stack)] += stack.getCount();
        }
        for (int i = 0; i < 42; i++) if (counts[i] != (i < 34 ? 4 : total == 144 ? 1 : 0)) return false;
        return true;
    }

    record Design(Equipment.Material material, int back, String preset) {}

    /** Select one uniform subset. Spare tiles in the same box never supply a missing face in another finish. */
    Design select(List<Integer> required) {
        return select(required, material -> true);
    }

    /** Select one uniform subset matching the given material predicate. */
    Design select(List<Integer> required, Predicate<Equipment.Material> materials) {
        var stock = new LinkedHashMap<Design, int[]>();
        for (int i = 0; i < TILES; i++) {
            var stack = getStackInSlot(i);
            if (stack.isEmpty() || Equipment.face(stack) < 0) continue;
            var material = Equipment.material(stack);
            if (!materials.test(material)) continue;
            var style = new Design(material, Equipment.color(stack), Equipment.preset(stack));
            int key = Equipment.face(stack) * 2 + (Equipment.red(stack) ? 1 : 0);
            stock.computeIfAbsent(style, _ -> new int[84])[key] += stack.getCount();
        }
        for (var entry : stock.entrySet()) {
            boolean fits = true;
            for (int id : required) {
                int face = Tile.isFlower(id) ? 34 + id - 136 : Tile.kind(id);
                if (--entry.getValue()[face * 2 + (Tile.red(id) ? 1 : 0)] < 0) {
                    fits = false;
                    break;
                }
            }
            if (fits) return entry.getKey();
        }
        return null;
    }

    /** Validate the entire transaction before replacing a single stack. */
    boolean print(String preset) {
        int total = tileCount();
        if (!Equipment.PRESETS.contains(preset) || total != 136 && total != 144) return false;
        var template = firstTile();
        if (Equipment.face(template) == -1) {
            for (int i = 0; i < TILES; i++) {
                var stack = getStackInSlot(i);
                if (!stack.isEmpty() && !ItemStack.areItemStackTagsEqual(template, stack)) return false;
            }
            for (int i = 0; i < TILES; i++) setStackInSlot(i, ItemStack.EMPTY);
            for (int i = 0; i < (total == 144 ? 42 : 34); i++)
                setStackInSlot(i, Equipment.print(template, i, false, i < 34 ? 4 : 1, preset));
            return true;
        }
        if (!complete()) return false;
        boolean changed = false;
        for (int i = 0; i < TILES; i++) {
            var stack = getStackInSlot(i);
            if (stack.isEmpty() || Equipment.preset(stack).equals(preset)) continue;
            Equipment.tag(stack).setString("MchjongPreset", preset);
            changed = true;
        }
        return changed;
    }

    boolean dye(int color) {
        boolean changed = false;
        for (int i = 0; i < TILES; i++) {
            var stack = getStackInSlot(i);
            if (!stack.isEmpty() && color != Equipment.color(stack)) {
                setStackInSlot(i, Equipment.dyed(stack, color));
                changed = true;
            }
        }
        return changed;
    }

    boolean apply(int action) {
        var reagent = getStackInSlot(REAGENT);
        var item = reagent.getItem();
        if (action == 0) {
            if (item != Items.DYE && item != Equipment.UNDO) return false;
            if (!dye(item == Equipment.UNDO ? -1 : EnumDyeColor.byDyeDamage(reagent.getMetadata()).getMetadata())) return false;
        } else {
            if ((item != Equipment.DYE && item != Equipment.CREATIVE_DYE) || action < 2
                    || action >= 2 + Equipment.PRESETS.size() || !print(Equipment.PRESETS.get(action - 2))) return false;
        }
        if (item != Equipment.CREATIVE_DYE) extractItem(REAGENT, 1, false);
        return true;
    }

    static ItemStack stocked(RedFives reds) {
        var box = new ItemStack(MchjongLegacy.BOX);
        var inventory = new BoxInventory(box);
        var blank = Equipment.blank(Equipment.Material.BONE, 1);
        int slot = 0;
        for (int face = 0; face < 42; face++) {
            int red = Equipment.five(face) ? reds.count(face / 9) : 0;
            if (red < 4) inventory.setStackInSlot(slot++, Equipment.print(blank, face, false, face < 34 ? 4 - red : 1, "kansai"));
            if (red > 0) inventory.setStackInSlot(slot++, Equipment.print(blank, face, true, red, "kansai"));
        }
        slot = TILES;
        for (int[] supply : new int[][]{{100, 40}, {1000, 16}, {5000, 8}, {10000, 4}, {-10000, 4}})
            inventory.setStackInSlot(slot++, Equipment.money(Equipment.STICK, supply[0], supply[1]));
        inventory.setStackInSlot(DICE, new ItemStack(MchjongLegacy.DICE, 3));
        inventory.write(box);
        return box;
    }
}
