package top.skyeyefast.mchjong.legacy.compat;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.IModRegistry;
import mezz.jei.api.JEIPlugin;
import mezz.jei.api.ingredients.VanillaTypes;
import net.minecraft.item.ItemStack;
import top.skyeyefast.mchjong.legacy.MchjongLegacy;

@JEIPlugin
public final class JeiPlugin implements IModPlugin {
    @Override public void register(IModRegistry registry) {
        registry.addIngredientInfo(new ItemStack(MchjongLegacy.AUTOMATIC), VanillaTypes.ITEM, "legacy.mchjong.guide.play");
        registry.addIngredientInfo(new ItemStack(MchjongLegacy.MANUAL), VanillaTypes.ITEM,
            "legacy.mchjong.guide.equipment", "legacy.mchjong.guide.manual");
        registry.addIngredientInfo(new ItemStack(MchjongLegacy.BOX), VanillaTypes.ITEM, "legacy.mchjong.guide.equipment");
        registry.addIngredientInfo(new ItemStack(MchjongLegacy.DICE), VanillaTypes.ITEM, "legacy.mchjong.guide.equipment");
    }
}
