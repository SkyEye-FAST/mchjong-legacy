package top.skyeyefast.mchjong.legacy.compat;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nonnull;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.IModRegistry;
import mezz.jei.api.ISubtypeRegistry;
import mezz.jei.api.JEIPlugin;
import mezz.jei.api.ingredients.IIngredients;
import mezz.jei.api.ingredients.VanillaTypes;
import mezz.jei.api.recipe.VanillaRecipeCategoryUid;
import mezz.jei.api.recipe.wrapper.ICraftingRecipeWrapper;
import mezz.jei.api.recipe.wrapper.IShapedCraftingRecipeWrapper;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;
import net.minecraft.util.ResourceLocation;
import top.skyeyefast.mchjong.legacy.MchjongLegacy;
import top.skyeyefast.mchjong.legacy.SupplyExamples;

@JEIPlugin
public final class JeiPlugin implements IModPlugin {
    @Override public void registerItemSubtypes(@Nonnull ISubtypeRegistry registry) {
        for (String id : List.of("automatic_mahjong_table", "mahjong_table", "mahjong_stool", "mahjong_box",
                "mahjong_tile", "table_cloth", "point_stick", "scoring_card", "scoring_chart")) {
            var item = SupplyExamples.item(id);
            if (item != null && item != Items.AIR) registry.registerSubtypeInterpreter(item, SupplyExamples::subtype);
        }
    }

    @Override public void register(@Nonnull IModRegistry registry) {
        info(registry, Item.getItemFromBlock(MchjongLegacy.AUTOMATIC), "play", "turn", "view");
        info(registry, Item.getItemFromBlock(MchjongLegacy.MANUAL), "equipment", "manual");
        info(registry, MchjongLegacy.BOX, "print", "equipment");
        info(registry, MchjongLegacy.DICE, "equipment");
        info(registry, MchjongLegacy.CALCULATOR, "calculator");
        info(registry, SupplyExamples.item("mahjong_tile"), "print");
        info(registry, SupplyExamples.item("mahjong_dye"), "print");
        var examples = new ArrayList<ICraftingRecipeWrapper>();
        for (var data : SupplyExamples.create()) examples.add(data.shaped() ? new Upgrade(data) : new Example(data));
        registry.addRecipes(examples, VanillaRecipeCategoryUid.CRAFTING);
    }

    private static void info(IModRegistry registry, Item item, String... keys) {
        if (item == null || item == Items.AIR) return;
        var variants = NonNullList.<ItemStack>create();
        item.getSubItems(CreativeTabs.SEARCH, variants);
        if (variants.isEmpty()) variants.add(new ItemStack(item));
        for (int i = 0; i < keys.length; i++) keys[i] = "legacy.mchjong.guide." + keys[i];
        registry.addIngredientInfo(variants, VanillaTypes.ITEM, keys);
    }

    private static class Example implements ICraftingRecipeWrapper {
        private final SupplyExamples.Example data;
        Example(SupplyExamples.Example data) { this.data = data; }
        @Override public ResourceLocation getRegistryName() { return data.recipe(); }
        @Override public void getIngredients(@Nonnull IIngredients ingredients) {
            ingredients.setInputs(VanillaTypes.ITEM, data.inputs());
            ingredients.setOutput(VanillaTypes.ITEM, data.output());
        }
    }

    private static final class Upgrade extends Example implements IShapedCraftingRecipeWrapper {
        Upgrade(SupplyExamples.Example data) { super(data); }
        @Override public int getWidth() { return 3; }
        @Override public int getHeight() { return 3; }
    }
}
