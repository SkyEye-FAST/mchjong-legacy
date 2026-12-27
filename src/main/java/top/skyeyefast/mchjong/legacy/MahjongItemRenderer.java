package top.skyeyefast.mchjong.legacy;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.tileentity.TileEntityItemStackRenderer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.client.registry.RenderingRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

/** The 1.12 item renderer applies the JSON display transform before calling the built-in model. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class MahjongItemRenderer extends TileEntityItemStackRenderer {
    private final FurnitureMesh manual = new FurnitureMesh(false, true, false);
    private final FurnitureMesh automatic = new FurnitureMesh(true, false, false);
    private final MahjongBoxMesh box = new MahjongBoxMesh();
    private final AccessoryMesh cloth = new AccessoryMesh();
    private final Map<Integer, AccessoryMesh> sticks = new HashMap<>(), cards = new HashMap<>();

    @SubscribeEvent
    public static void registerModels(ModelRegistryEvent event) {
        ClientRegistry.bindTileEntitySpecialRenderer(TableEntity.class, new MahjongTableRenderer());
        RenderingRegistry.registerEntityRenderingHandler(ThrownMahjongTile.class,
            manager -> new ThrownMahjongTile.Renderer(manager, Minecraft.getMinecraft().getRenderItem()));
        RenderingRegistry.registerEntityRenderingHandler(ScoringChartEntity.class, ScoringChartRenderer::new);
        ScoringChartEntity.setClientOpener(ScoringChartScreen::open);
        var renderer = new MahjongItemRenderer();
        for (var item : Equipment.ITEMS) {
            ModelLoader.setCustomModelResourceLocation(item, 0, new ModelResourceLocation(item.getRegistryName(), "inventory"));
            if (item == Equipment.TILE || item == Equipment.CLOTH || item == Equipment.CARD || item == Equipment.STICK)
                item.setTileEntityItemStackRenderer(renderer);
        }
        for (var item : new Item[]{MchjongLegacy.BOX, Item.getItemFromBlock(MchjongLegacy.MANUAL),
                Item.getItemFromBlock(MchjongLegacy.AUTOMATIC), MchjongLegacy.DICE, MchjongLegacy.SCORING_CHART,
                MchjongLegacy.CALCULATOR}) {
            ModelLoader.setCustomModelResourceLocation(item, 0, new ModelResourceLocation(item.getRegistryName(), "inventory"));
            if (item != MchjongLegacy.DICE && item != MchjongLegacy.SCORING_CHART && item != MchjongLegacy.CALCULATOR)
                item.setTileEntityItemStackRenderer(renderer);
        }
    }

    @Override public void renderByItem(ItemStack stack, float partialTicks) {
        GlStateManager.pushMatrix();
        if (stack.getItem() == MchjongLegacy.BOX) {
            GlStateManager.translate(.5, .3, .5);
            MahjongTableRenderer.draw(box, Equipment.Material.OAK, -1);
        } else if (stack.getItem() == Equipment.TILE) {
            GlStateManager.translate(.5, .5, .5);
            GlStateManager.scale(4.5f, 4.5f, 4.5f);
            TileMesh.item(stack);
        } else if (stack.getItem() == Equipment.CLOTH) {
            GlStateManager.translate(.5, .15, .5);
            MahjongTableRenderer.draw(cloth, Equipment.Material.OAK, Equipment.cloth(stack));
        } else if (stack.getItem() == Equipment.CARD || stack.getItem() == Equipment.STICK) {
            GlStateManager.translate(.5, .45, .5);
            boolean card = stack.getItem() == Equipment.CARD;
            int points = Equipment.points(stack);
            if (!(card ? Equipment.CARDS : Equipment.STICKS).contains(points)) points = 0;
            var mesh = (card ? cards : sticks).computeIfAbsent(points, value -> new AccessoryMesh(card, value));
            MahjongTableRenderer.draw(mesh, Equipment.Material.OAK, -1);
        } else {
            GlStateManager.translate(.5, .5, .5);
            double scale = .9 / (2 * TableGeometry.OUTER_HALF_WIDTH);
            GlStateManager.scale(scale, scale, scale);
            GlStateManager.translate(0, -.5, 0);
            MahjongTableRenderer.draw(stack.getItem() == Item.getItemFromBlock(MchjongLegacy.AUTOMATIC) ? automatic : manual,
                Equipment.wood(stack), -1);
        }
        GlStateManager.popMatrix();
    }
}
