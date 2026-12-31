package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

/** Recipe viewer data, without any viewer classes on the server or in the item model. */
public final class SupplyExamples {
    public record Example(ResourceLocation recipe, List<List<ItemStack>> inputs, ItemStack output, boolean shaped) {}

    private SupplyExamples() {}

    public static Item item(String name) {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation(MchjongLegacy.ID, name));
    }

    // JEI 4 takes a string instead of a component key. Normalize defaults and ignore display names.
    public static String subtype(ItemStack stack) {
        var item = stack.getItem();
        if (item == Equipment.TILE) return Equipment.material(stack).key + ":" + Equipment.color(stack)
            + ":" + Equipment.face(stack) + ":" + Equipment.red(stack) + ":" + Equipment.preset(stack)
            + ":" + Equipment.backPreset(stack);
        if (item == Equipment.CLOTH) return Integer.toString(Equipment.cloth(stack));
        if (item == Equipment.STICK || item == Equipment.CARD) return Integer.toString(Equipment.points(stack));
        if (item == MchjongLegacy.BOX) {
            var tag = stack.getTagCompound();
            return tag == null ? "" : tag.getCompoundTag("MchjongInventory").toString();
        }
        if (item == MchjongLegacy.SCORING_CHART) return ScoringChartItem.size(stack).serializedName();
        var name = item.getRegistryName();
        if (name != null && name.getPath().equals("mahjong_stool"))
            return Equipment.wood(stack).key + ":" + Math.max(0, Equipment.color(stack));
        return Equipment.wood(stack).key;
    }

    private static ItemStack completeBox(Equipment.Material material, int color) {
        var box = new ItemStack(MchjongLegacy.BOX);
        var inv = new BoxInventory(box);
        var blank = Equipment.dyed(Equipment.blank(material, 1), color);
        for (int face = 0; face < 34; face++) {
            inv.setStackInSlot(face, Equipment.print(blank, face, false, 4, "kansai"));
        }
        inv.write(box);
        return box;
    }

    private static ItemStack blanksBox(Equipment.Material material, int color) {
        var box = new ItemStack(MchjongLegacy.BOX);
        var inv = new BoxInventory(box);
        var blank = Equipment.dyed(Equipment.blank(material, 1), color);
        inv.setStackInSlot(0, copyCount(blank, 64));
        inv.setStackInSlot(1, copyCount(blank, 64));
        inv.setStackInSlot(2, copyCount(blank, 16));
        inv.setStackInSlot(BoxInventory.TILES, Equipment.money(Equipment.STICK, 1000, 4));
        inv.write(box);
        return box;
    }

    private static ItemStack copyCount(ItemStack template, int count) {
        var copy = template.copy();
        copy.setCount(count);
        return copy;
    }

    private static ItemStack recolor(ItemStack target, int color) {
        var item = target.getItem();
        if (item == MchjongLegacy.BOX) {
            var inv = new BoxInventory(target);
            if (!inv.dye(color)) return ItemStack.EMPTY;
            var copy = target.copy();
            inv.write(copy);
            return copy;
        }
        return Equipment.dyed(Equipment.one(target), color);
    }

    private static boolean containsStack(List<ItemStack> list, ItemStack candidate) {
        for (var existing : list) if (ItemStack.areItemStacksEqual(existing, candidate)) return true;
        return false;
    }

    public static List<Example> create() {
        var examples = new ArrayList<Example>();
        for (var color : EnumDyeColor.values()) {
            var dye = new ItemStack(Items.DYE, 1, color.getDyeDamage());
            for (var supply : List.of(Equipment.STICK, Equipment.CARD)) {
                var inputs = new ArrayList<>(Collections.nCopies(8, Equipment.money(supply, 0, 1)));
                inputs.add(dye);
                add(examples, "mark_stick", inputs);
            }
            var cloth = Equipment.dyed(new ItemStack(Equipment.CLOTH), (color.getMetadata() + 1) % 16);
            add(examples, "dye", List.of(cloth, dye));
            var stool = item("mahjong_stool");
            int baseColor = (color.getMetadata() + 1) % 16;
            for (var material : Equipment.Material.values()) {
                var blank = Equipment.blank(material, 1);
                add(examples, "dye", List.of(blank, dye));
                add(examples, "dye", List.of(Equipment.dyed(Equipment.print(blank, 4, true, 1, "kansai"), baseColor), dye));
                add(examples, "dye", List.of(Equipment.dyed(Equipment.print(blank, 41, false, 1, "taiwan"), baseColor), dye));
                add(examples, "dye", List.of(completeBox(material, baseColor), dye));
                add(examples, "dye", List.of(blanksBox(material, baseColor), dye));
                if (material.wood() && material.ordinal() < 6 && stool != null && stool != Items.AIR) {
                    var seat = StoolBlock.stack(material, baseColor);
                    add(examples, "dye", List.of(seat, dye));
                }
            }
        }
        for (var material : Equipment.Material.values()) {
            var blank = Equipment.blank(material, 1);
            for (int face : new int[]{4, 13, 22}) {
                add(examples, "red_five", List.of(Equipment.print(blank, face, false, 1, "kansai"),
                    new ItemStack(Equipment.RED_DYE)));
                add(examples, "undo_red_five", List.of(Equipment.print(blank, face, true, 1, "kansai"),
                    new ItemStack(Equipment.UNDO)));
            }
            // The ordinary viewer already lists the default oak upgrade.
            if (material.wood() && material.ordinal() < 6 && material != Equipment.Material.OAK) {
                var iron = new ItemStack(Items.IRON_INGOT);
                var gold = new ItemStack(Items.GOLD_INGOT);
                var lift = new ItemStack(Equipment.ELEVATOR);
                add(examples, "upgrade_table", List.of(iron, new ItemStack(Equipment.SCORER), iron,
                    lift, Equipment.table(MchjongLegacy.MANUAL, material), lift, gold, new ItemStack(Equipment.SHUFFLER), gold));
            }
        }
        return List.copyOf(examples);
    }

    /** Only advertise examples accepted by the registered recipes, including their exact output tags. */
    private static void add(List<Example> examples, String name, List<ItemStack> inputs) {
        var id = new ResourceLocation(MchjongLegacy.ID, name);
        var recipe = ForgeRegistries.RECIPES.getValue(id);
        if (!(recipe instanceof SupplyRecipe) && !(name.equals("upgrade_table") && recipe != null
                && recipe.getClass().getEnclosingClass() == SupplyRecipe.class)) return;
        var grid = new InventoryCrafting(new Container() {
            @Override public boolean canInteractWith(EntityPlayer player) { return false; }
        }, 3, 3);
        for (int i = 0; i < inputs.size(); i++) grid.setInventorySlotContents(i, inputs.get(i));
        if (!recipe.matches(grid, null)) return;
        var output = recipe.getCraftingResult(grid);
        if (output.isEmpty()) return;

        var slots = new ArrayList<List<ItemStack>>(inputs.size());
        if (name.equals("dye") && !inputs.isEmpty()) {
            var alternatives = new ArrayList<ItemStack>();
            alternatives.add(inputs.get(0));
            for (int c = -1; c < 16; c++) {
                var candidate = recolor(inputs.get(0), c);
                if (candidate.isEmpty() || containsStack(alternatives, candidate)) continue;
                var test = new InventoryCrafting(new Container() {
                    @Override public boolean canInteractWith(EntityPlayer player) { return false; }
                }, 3, 3);
                test.setInventorySlotContents(0, candidate);
                for (int i = 1; i < inputs.size(); i++) test.setInventorySlotContents(i, inputs.get(i));
                if (recipe.matches(test, null) && ItemStack.areItemStacksEqual(output, recipe.getCraftingResult(test))) {
                    alternatives.add(candidate);
                }
            }
            slots.add(List.copyOf(alternatives));
            for (int i = 1; i < inputs.size(); i++) slots.add(List.of(inputs.get(i)));
        } else {
            for (var stack : inputs) slots.add(List.of(stack));
        }
        examples.add(new Example(id, List.copyOf(slots), output, name.equals("upgrade_table")));
    }
}
