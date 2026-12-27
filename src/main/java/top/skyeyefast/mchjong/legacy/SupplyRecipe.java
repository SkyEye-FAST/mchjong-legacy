package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nonnull;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.oredict.ShapelessOreRecipe;
import net.minecraftforge.registries.IForgeRegistryEntry;

/** 1.12 has neither a stonecutter nor vanilla copper. Flint cuts blanks; gold conducts in mechanisms. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class SupplyRecipe extends IForgeRegistryEntry.Impl<IRecipe> implements IRecipe {
    private enum Operation { DYE, RED_FIVE, UNDO_RED_FIVE, MARK_STICK }
    private final Operation operation;
    private SupplyRecipe(Operation operation) { this.operation = operation; }

    private static ResourceLocation id(String path) { return new ResourceLocation(MchjongLegacy.ID, path); }
    private static ItemStack dye(EnumDyeColor color) { return new ItemStack(Items.DYE, 1, color.getDyeDamage()); }

    @SubscribeEvent public static void register(RegistryEvent.Register<IRecipe> event) {
        var registry = event.getRegistry();
        for (var operation : Operation.values())
            registry.register(new SupplyRecipe(operation).setRegistryName(id(operation.name().toLowerCase(Locale.ROOT))));
        for (var color : EnumDyeColor.values()) {
            var cloth = Equipment.dyed(new ItemStack(Equipment.CLOTH), color.getMetadata());
            registry.register(new ShapedOreRecipe(id("table_cloth"), cloth, "CCC", 'C',
                new ItemStack(Blocks.CARPET, 1, color.getMetadata())).setRegistryName(id("table_cloth_" + color.getName())));
        }
        var fences = new Block[]{Blocks.OAK_FENCE, Blocks.SPRUCE_FENCE, Blocks.BIRCH_FENCE, Blocks.JUNGLE_FENCE,
            Blocks.ACACIA_FENCE, Blocks.DARK_OAK_FENCE};
        for (int i = 0; i < fences.length; i++) {
            var wood = Equipment.Material.values()[i];
            registry.register(new ShapedOreRecipe(id("mahjong_table"), Equipment.table(MchjongLegacy.MANUAL, wood),
                "SSS", "S S", "F F", 'S', new ItemStack(Blocks.WOODEN_SLAB, 1, i), 'F', fences[i])
                .setRegistryName(id("mahjong_table_" + wood.key)));
            blanks(event, wood, new ItemStack(Blocks.PLANKS, 1, i));
            StoolBlock.recipes(registry, i, wood, fences[i]);
        }
        blanks(event, Equipment.Material.BONE, new ItemStack(Blocks.BONE_BLOCK));
        blanks(event, Equipment.Material.QUARTZ, new ItemStack(Blocks.QUARTZ_BLOCK));
        blanks(event, Equipment.Material.GLASS, new ItemStack(Blocks.GLASS));
        registry.register(new ShapelessOreRecipe(id("blank_point_sticks"), Equipment.money(Equipment.STICK, 0, 24),
            Blocks.BONE_BLOCK, Items.FLINT, Items.FLINT).setRegistryName(id("blank_point_sticks")));
        registry.register(new ShapelessOreRecipe(id("blank_scoring_cards"), Equipment.money(Equipment.CARD, 0, 24),
            Items.PAPER, Items.PAPER, Items.PAPER).setRegistryName(id("blank_scoring_cards")));
        registry.register(new ShapelessOreRecipe(id("mahjong_dye"), Equipment.DYE, dye(EnumDyeColor.BLACK),
            dye(EnumDyeColor.RED), dye(EnumDyeColor.GREEN), dye(EnumDyeColor.BLUE), dye(EnumDyeColor.WHITE))
            .setRegistryName(id("mahjong_dye")));
        registry.register(new ShapelessOreRecipe(id("red_dora_dye"), new ItemStack(Equipment.RED_DYE, 4),
            dye(EnumDyeColor.RED)).setRegistryName(id("red_dora_dye")));
        registry.register(new ShapelessOreRecipe(id("undo_dye"), new ItemStack(Equipment.UNDO, 4),
            dye(EnumDyeColor.BLACK)).setRegistryName(id("undo_dye")));
        registry.register(new ShapedOreRecipe(id("shuffling_mechanism"), Equipment.SHUFFLER,
            " I ", "CHC", "RIR", 'I', "ingotIron", 'C', "ingotGold", 'H', Blocks.HOPPER, 'R', "dustRedstone")
            .setRegistryName(id("shuffling_mechanism")));
        registry.register(new ShapedOreRecipe(id("tile_elevator"), Equipment.ELEVATOR,
            "NPN", "CRC", "NIN", 'N', "nuggetIron", 'P', Blocks.PISTON, 'C', "ingotGold", 'R', "dustRedstone",
            'I', "ingotIron").setRegistryName(id("tile_elevator")));
        registry.register(new ShapedOreRecipe(id("electronic_scorer"), Equipment.SCORER,
            " G ", "CTC", "IRI", 'G', Blocks.GLASS_PANE, 'C', "ingotGold", 'T', Blocks.REDSTONE_TORCH,
            'I', "ingotIron", 'R', "dustRedstone").setRegistryName(id("electronic_scorer")));
        registry.register(new ShapelessOreRecipe(id("calculator_from_scorer"), MchjongLegacy.CALCULATOR,
            Equipment.SCORER, Equipment.TILE).setRegistryName(id("calculator_from_scorer")));
        registry.register(new ShapedOreRecipe(id("box_magazine"), Equipment.MAGAZINE, "CHC", "IPI", "WWW",
            'C', "ingotGold", 'H', Blocks.HOPPER, 'I', "ingotIron", 'P', Blocks.PISTON, 'W', "plankWood")
            .setRegistryName(id("box_magazine")));
        registry.register(new ShapedOreRecipe(id("tile_bag"), Equipment.TILE_BAG, " S ", "W W", "WWW",
            'S', Items.STRING, 'W', new ItemStack(Blocks.WOOL, 1, OreDictionary.WILDCARD_VALUE))
            .setRegistryName(id("tile_bag")));
        registry.register(new ShapedOreRecipe(id("scoring_chart"), MchjongLegacy.SCORING_CHART, "SSS", "PBP", "SSS",
            'S', "slabWood", 'P', Items.PAPER, 'B', dye(EnumDyeColor.BLACK))
            .setRegistryName(id("scoring_chart")));
        registry.register(new Upgrade().setRegistryName(id("upgrade_table")));
    }

    private static void blanks(RegistryEvent.Register<IRecipe> event, Equipment.Material material, ItemStack input) {
        event.getRegistry().register(new ShapelessOreRecipe(id("blanks"), Equipment.blank(material, 16),
            input, Items.FLINT).setRegistryName(id("blanks_" + material.key)));
    }

    @Override public boolean isDynamic() { return true; }
    @Override public boolean canFit(int width, int height) { return width * height >= (operation == Operation.MARK_STICK ? 9 : 2); }
    @Override public ItemStack getRecipeOutput() { return ItemStack.EMPTY; }
    @Override public boolean matches(InventoryCrafting inv, World world) { return !getCraftingResult(inv).isEmpty(); }

    @Override public ItemStack getCraftingResult(InventoryCrafting inv) {
        var ingredients = new ArrayList<ItemStack>();
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            var stack = inv.getStackInSlot(i);
            if (!stack.isEmpty()) ingredients.add(stack);
        }
        if (operation == Operation.MARK_STICK) return mark(ingredients);
        if (ingredients.size() != 2) return ItemStack.EMPTY;
        for (int i = 0; i < 2; i++) {
            var target = ingredients.get(i);
            var reagent = ingredients.get(1 - i);
            if (operation == Operation.DYE && reagent.getItem() == Items.DYE) {
                int color = EnumDyeColor.byDyeDamage(reagent.getMetadata()).getMetadata();
                if (target.getItem() == Equipment.CLOTH || Equipment.validTile(target)
                        || id("mahjong_stool").equals(target.getItem().getRegistryName()))
                    return Equipment.dyed(Equipment.one(target), color);
                if (BoxInventory.valid(target)) {
                    var contents = new BoxInventory(target);
                    if (!contents.dye(color)) return ItemStack.EMPTY;
                    var box = target.copy();
                    contents.write(box);
                    return box;
                }
            }
            boolean red = operation == Operation.RED_FIVE;
            if (operation != Operation.DYE && reagent.getItem() == (red ? Equipment.RED_DYE : Equipment.UNDO)
                    && Equipment.validTile(target) && Equipment.five(Equipment.face(target)) && Equipment.red(target) != red)
                return Equipment.print(target, Equipment.face(target), red, 1, Equipment.preset(target));
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack mark(List<ItemStack> ingredients) {
        if (ingredients.size() != 9) return ItemStack.EMPTY;
        ItemStack template = ItemStack.EMPTY, reagent = ItemStack.EMPTY;
        for (var stack : ingredients) {
            if (stack.getItem() == Items.DYE && reagent.isEmpty()) reagent = stack;
            else if ((stack.getItem() == Equipment.STICK || stack.getItem() == Equipment.CARD) && Equipment.points(stack) == 0) {
                if (template.isEmpty()) template = stack;
                else if (!ItemStack.areItemsEqual(stack, template) || !ItemStack.areItemStackTagsEqual(stack, template))
                    return ItemStack.EMPTY;
            } else return ItemStack.EMPTY;
        }
        if (reagent.isEmpty() || template.isEmpty()) return ItemStack.EMPTY;
        boolean card = template.getItem() == Equipment.CARD;
        int value = switch (EnumDyeColor.byDyeDamage(reagent.getMetadata())) {
            case WHITE -> card ? 1 : 100;
            case GREEN -> card ? 8 : 0;
            case BLUE -> card ? 10 : 1000;
            case YELLOW -> card ? 50 : 5000;
            case RED -> card ? 100 : 10000;
            case BLACK -> card ? -500 : -10000;
            default -> 0;
        };
        if (value == 0) return ItemStack.EMPTY;
        var result = template.copy();
        result.setCount(8);
        Equipment.tag(result).setInteger("MchjongPoints", value);
        return result;
    }

    private static final class Upgrade extends ShapedOreRecipe {
        Upgrade() {
            super(id("upgrade_table"), MchjongLegacy.AUTOMATIC, "IEI", "LTL", "CSC", 'I', "ingotIron",
                'E', Equipment.SCORER, 'L', Equipment.ELEVATOR, 'T', MchjongLegacy.MANUAL, 'C', "ingotGold", 'S', Equipment.SHUFFLER);
        }

        @Override public boolean matches(@Nonnull InventoryCrafting inv, @Nonnull World world) {
            if (inv.getWidth() != 3 || inv.getHeight() != 3 || !super.matches(inv, world)) return false;
            var table = inv.getStackInSlot(4);
            var tag = table.getTagCompound();
            return tag == null || !tag.hasKey("BlockEntityTag");
        }

        @Override public @Nonnull ItemStack getCraftingResult(@Nonnull InventoryCrafting inv) {
            var source = inv.getStackInSlot(4);
            var result = Equipment.table(MchjongLegacy.AUTOMATIC, Equipment.wood(source));
            if (source.hasDisplayName()) result.setStackDisplayName(source.getDisplayName());
            return result;
        }
    }
}
