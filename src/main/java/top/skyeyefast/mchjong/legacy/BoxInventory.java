package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nonnull;
import net.minecraft.init.Items;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import top.skyeyefast.mchjong.engine.PreparationProblem;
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

    record Design(Equipment.Material material, int back, String preset, String backPreset) {
        Design(Equipment.Material material, int back, String preset) {
            this(material, back, preset, VoicePresets.DEFAULT);
        }
    }
    record Check(Design design, List<PreparationProblem> problems, int missing) {
        Check { problems = List.copyOf(problems); }
    }

    static int[] requirementCounts(List<Integer> tiles) {
        var required = new int[84];
        for (int tile : tiles) {
            int face = Tile.isFlower(tile) ? 34 + tile - 136 : Tile.kind(tile);
            required[2 * face + (Tile.red(tile) ? 1 : 0)]++;
        }
        return required;
    }

    static int[] glassRequirementCounts(List<Integer> tiles, boolean glass) {
        var required = new int[84];
        for (int tile : tiles) {
            boolean tileGlass = !Tile.isFlower(tile) && Tile.physicalId(tile) % 4 != 0;
            if (tileGlass != glass) continue;
            int face = Tile.isFlower(tile) ? 34 + tile - 136 : Tile.kind(tile);
            required[2 * face + (Tile.red(tile) ? 1 : 0)]++;
        }
        return required;
    }

    static Check inspectBox(ItemStack box, int[] required, Predicate<Equipment.Material> materials) {
        if (box.isEmpty()) return new Check(null, List.of(PreparationProblem.CASE), total(required));
        if (!valid(box)) return new Check(null, List.of(PreparationProblem.INVALID_CASE), total(required));
        return new BoxInventory(box).inspect(required, materials);
    }

    Check inspect(int[] required, Predicate<Equipment.Material> materials) {
        var stock = new LinkedHashMap<Design, int[]>();
        for (int i = 0; i < TILES; i++) {
            var stack = getStackInSlot(i);
            if (stack.isEmpty() || Equipment.face(stack) < 0) continue;
            var material = Equipment.material(stack);
            if (!materials.test(material)) continue;
            var style = new Design(material, Equipment.color(stack), Equipment.preset(stack), Equipment.backPreset(stack));
            int key = Equipment.face(stack) * 2 + (Equipment.red(stack) ? 1 : 0);
            if (key < 0 || key >= required.length || required[key] == 0) continue;
            stock.computeIfAbsent(style, _ -> new int[required.length])[key] += stack.getCount();
        }
        for (var entry : stock.entrySet()) {
            if (missing(entry.getValue(), required) == 0) return new Check(entry.getKey(), List.of(), 0);
        }
        int[] combined = new int[required.length];
        for (var counts : stock.values()) add(combined, counts);
        var problems = new ArrayList<PreparationProblem>();
        for (int i = 0; i < required.length; i++) if (combined[i] < required[i]) {
            var problem = i >= 68 ? PreparationProblem.FLOWERS : i % 2 == 1 ? PreparationProblem.RED_FIVES : PreparationProblem.TILES;
            if (!problems.contains(problem)) problems.add(problem);
        }
        if (!stock.isEmpty()) {
            if (!completeGroup(stock, Design::material, required)) problems.add(PreparationProblem.MATERIAL);
            if (!completeGroup(stock, d -> java.util.Arrays.asList(d.back(), d.backPreset()), required)) problems.add(PreparationProblem.BACK);
            if (!completeGroup(stock, Design::preset, required)) problems.add(PreparationProblem.FACE);
        }
        if (missing(combined, required) > 0)
            problems.removeIf(p -> p == PreparationProblem.MATERIAL || p == PreparationProblem.BACK || p == PreparationProblem.FACE);
        if (problems.isEmpty()) problems.add(PreparationProblem.UNIFORM_SET);
        int bestMissing = stock.values().stream().mapToInt(counts -> missing(counts, required)).min().orElse(total(required));
        return new Check(null, problems, bestMissing);
    }

    private static boolean completeGroup(LinkedHashMap<Design, int[]> stocks, Function<Design, ?> key, int[] required) {
        var groups = new LinkedHashMap<Object, int[]>();
        stocks.forEach((design, counts) -> add(groups.computeIfAbsent(key.apply(design), _ -> new int[required.length]), counts));
        return groups.values().stream().anyMatch(counts -> missing(counts, required) == 0);
    }

    private static void add(int[] target, int[] source) {
        for (int i = 0; i < target.length; i++) target[i] += source[i];
    }

    private static int total(int[] required) {
        int sum = 0;
        for (int count : required) sum += count;
        return sum;
    }

    private static int missing(int[] stock, int[] required) {
        int count = 0;
        for (int i = 0; i < required.length; i++) count += Math.max(0, required[i] - stock[i]);
        return count;
    }

    /** Select one uniform subset. Spare tiles in the same box never supply a missing face in another finish. */
    Design select(List<Integer> required) {
        return select(required, material -> true);
    }

    /** Select one uniform subset matching the given material predicate. */
    Design select(List<Integer> required, Predicate<Equipment.Material> materials) {
        return inspect(requirementCounts(required), materials).design();
    }

    record DetectedSet(boolean sanma, RedFives redFives) {}

    DetectedSet detectedSet() {
        for (boolean sanma : new boolean[]{false, true}) {
            for (var reds : new RedFives[]{RedFives.THREE, RedFives.FOUR, RedFives.NONE}) {
                if (inspect(requirementCounts(Tile.set(sanma, reds)), _ -> true).design() != null)
                    return new DetectedSet(sanma, reds);
            }
        }
        return null;
    }

    int supplyCount() {
        int count = 0;
        for (int i = TILES; i < REAGENT; i++) {
            var stack = getStackInSlot(i);
            if (stack.getItem() == Equipment.STICK || stack.getItem() == Equipment.CARD) count += stack.getCount();
        }
        return count;
    }

    boolean canPrint(String preset) {
        return canPrint(preset, VoicePresets.DEFAULT);
    }

    boolean canPrint(String preset, String backPreset) {
        String faceId = Equipment.parsePresetId(preset);
        String backId = Equipment.parsePresetId(backPreset);
        int total = tileCount();
        if (faceId == null || backId == null || total == 0) return false;
        boolean backChanged = false, needsFacePrint = false;
        for (int i = 0; i < TILES; i++) {
            var stack = getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (!Equipment.backPreset(stack).equals(backId)) backChanged = true;
            if (Equipment.face(stack) < 0 || !Equipment.preset(stack).equals(faceId)) needsFacePrint = true;
        }
        if (!backChanged && !needsFacePrint) return false;
        if (!needsFacePrint) return true;
        if (total != 136 && total != 144) return false;
        var template = firstTile();
        if (Equipment.face(template) == -1) {
            for (int i = 0; i < TILES; i++) {
                var stack = getStackInSlot(i);
                if (!stack.isEmpty() && (Equipment.face(stack) != -1
                    || Equipment.material(stack) != Equipment.material(template)
                    || Equipment.color(stack) != Equipment.color(template))) return false;
            }
            return true;
        }
        return complete();
    }

    boolean canDye(int color) {
        for (int i = 0; i < TILES; i++) {
            var stack = getStackInSlot(i);
            if (!stack.isEmpty() && color != Equipment.color(stack)) return true;
        }
        return false;
    }

    /** Validate the entire transaction before replacing a single stack. */
    boolean print(String preset) {
        return print(preset, VoicePresets.DEFAULT);
    }

    boolean print(String preset, String backPreset) {
        String faceId = Equipment.parsePresetId(preset);
        String backId = Equipment.parsePresetId(backPreset);
        if (!canPrint(faceId, backId)) return false;
        boolean needsFacePrint = false;
        for (int i = 0; i < TILES; i++) {
            var stack = getStackInSlot(i);
            if (!stack.isEmpty() && (Equipment.face(stack) < 0 || !Equipment.preset(stack).equals(faceId))) {
                needsFacePrint = true;
                break;
            }
        }
        var template = firstTile();
        if (needsFacePrint && Equipment.face(template) == -1) {
            int total = tileCount();
            for (int i = 0; i < TILES; i++) setStackInSlot(i, ItemStack.EMPTY);
            for (int i = 0; i < (total == 144 ? 42 : 34); i++)
                setStackInSlot(i, Equipment.print(template, i, false, i < 34 ? 4 : 1, faceId, backId));
            return true;
        }
        for (int i = 0; i < TILES; i++) {
            var stack = getStackInSlot(i);
            if (stack.isEmpty()) continue;
            var root = Equipment.tag(stack);
            if (needsFacePrint) root.setString("MchjongPreset", Equipment.storedFacePreset(faceId));
            if (VoicePresets.DEFAULT.equals(backId)) root.removeTag("MchjongBackPreset");
            else root.setString("MchjongBackPreset", backId);
        }
        return true;
    }

    boolean applyPrint(String faceId, String backId) {
        var reagent = getStackInSlot(REAGENT);
        var item = reagent.getItem();
        if ((item != Equipment.DYE && item != Equipment.CREATIVE_DYE) || !print(faceId, backId)) return false;
        if (item != Equipment.CREATIVE_DYE) extractItem(REAGENT, 1, false);
        return true;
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
        if (action != 0 || (item != Items.DYE && item != Equipment.UNDO)) return false;
        if (!dye(item == Equipment.UNDO ? -1 : EnumDyeColor.byDyeDamage(reagent.getMetadata()).getMetadata())) return false;
        extractItem(REAGENT, 1, false);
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
