package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.tileentity.TileEntityItemStackRenderer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

/** The 1.12 item renderer applies the JSON display transform before calling the built-in model. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class MahjongItemRenderer extends TileEntityItemStackRenderer {
    private final FurnitureMesh manual = new FurnitureMesh(false, true, false);
    private final FurnitureMesh automatic = new FurnitureMesh(true, false, false);
    private final MahjongBoxMesh box = new MahjongBoxMesh();

    @SubscribeEvent
    public static void registerModels(ModelRegistryEvent event) {
        ClientRegistry.bindTileEntitySpecialRenderer(TableEntity.class, new MahjongTableRenderer());
        var renderer = new MahjongItemRenderer();
        for (var item : new Item[]{MchjongLegacy.BOX, Item.getItemFromBlock(MchjongLegacy.MANUAL),
                Item.getItemFromBlock(MchjongLegacy.AUTOMATIC), MchjongLegacy.DICE, MchjongLegacy.CALCULATOR}) {
            ModelLoader.setCustomModelResourceLocation(item, 0, new ModelResourceLocation(item.getRegistryName(), "inventory"));
            if (item != MchjongLegacy.DICE && item != MchjongLegacy.CALCULATOR) item.setTileEntityItemStackRenderer(renderer);
        }
    }

    @Override public void renderByItem(ItemStack stack, float partialTicks) {
        GlStateManager.pushMatrix();
        if (stack.getItem() == MchjongLegacy.BOX) {
            GlStateManager.translate(.5, .3, .5);
            MahjongTableRenderer.draw(box);
        } else {
            GlStateManager.translate(.5, .5, .5);
            double scale = .9 / (2 * TableGeometry.OUTER_HALF_WIDTH);
            GlStateManager.scale(scale, scale, scale);
            GlStateManager.translate(0, -.5, 0);
            MahjongTableRenderer.draw(stack.getItem() == Item.getItemFromBlock(MchjongLegacy.AUTOMATIC) ? automatic : manual);
        }
        GlStateManager.popMatrix();
    }
}
