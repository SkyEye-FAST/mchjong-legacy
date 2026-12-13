package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.tileentity.TileEntityItemStackRenderer;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.client.registry.RenderingRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;

@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class StoolRenderer extends TileEntitySpecialRenderer<StoolBlock.Furniture> {
    private final FurnitureShape shape = new StoolShape();
    private static int lastMount = -1;
    private static boolean lastPreference;

    @SubscribeEvent public static void preferences(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getMinecraft();
        if (mc.player == null || !(mc.player.getRidingEntity() instanceof SeatEntity mount)) {
            lastMount = -1;
            return;
        }
        boolean fresh = lastMount != mount.getEntityId();
        boolean automatic = mc.currentScreen instanceof TableScreen screen ? screen.renderer.controller.settings.autoSeat
            : fresh ? new TableSettings().autoSeat : lastPreference;
        if (fresh || automatic != lastPreference) {
            TableSeats.preference(mount, automatic);
            lastMount = mount.getEntityId();
            lastPreference = automatic;
        }
    }

    @SubscribeEvent public static void register(ModelRegistryEvent event) {
        var renderer = new StoolRenderer();
        ClientRegistry.bindTileEntitySpecialRenderer(StoolBlock.Furniture.class, renderer);
        ModelLoader.setCustomModelResourceLocation(StoolBlock.ITEM, 0,
            new ModelResourceLocation(StoolBlock.ITEM.getRegistryName(), "inventory"));
        StoolBlock.ITEM.setTileEntityItemStackRenderer(new TileEntityItemStackRenderer() {
            @Override public void renderByItem(ItemStack stack, float partialTicks) {
                GlStateManager.pushMatrix();
                GlStateManager.translate(.5, .5 - StoolBlock.HEIGHT / 2, .5);
                MahjongTableRenderer.draw(renderer.shape, Equipment.wood(stack), StoolBlock.color(stack));
                GlStateManager.popMatrix();
            }
        });
        RenderingRegistry.registerEntityRenderingHandler(SeatEntity.class, manager -> new Render<SeatEntity>(manager) {
            @Override protected ResourceLocation getEntityTexture(SeatEntity seat) { return null; }
            @Override public void doRender(SeatEntity seat, double x, double y, double z, float yaw, float partial) {}
        });
    }

    @Override public void render(StoolBlock.Furniture stool, double x, double y, double z, float partial, int stage, float alpha) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x + .5, y, z + .5);
        MahjongTableRenderer.draw(shape, stool.wood, stool.color);
        GlStateManager.popMatrix();
    }

    private static final class StoolShape extends FurnitureShape {
        StoolShape() {
            bevel("wood_oak", -.390625f, .40625f, -.390625f, .390625f, .515625f, .390625f, .0234375f, -1);
            for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1})
                tapered("wood_oak", x * .265625f - .078125f, 0, z * .265625f - .078125f,
                    x * .265625f + .078125f, .4375f, z * .265625f + .078125f, .0234375f, -1);
            for (side = 0; side < 4; side++) {
                box("wood_oak", -.265625f, .14f, .24f, .265625f, .1875f, .29f, 0xffb7aca0);
                box("wood_oak", -.28f, .34375f, .265625f, .28f, .421875f, .328125f, 0xffb7aca0);
            }
            side = 0;
            float top = (float) StoolBlock.HEIGHT;
            bevel("felt", -.375f, .5f, -.375f, .375f, .54375f, .375f, .0125f, 0xffadadad);
            bevel("felt", -.359375f, .52f, -.359375f, .359375f, top - .001f, .359375f, .04f, -1);
            for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1})
                box("felt", x * .15625f - .03125f, top - .002f, z * .15625f - .03125f,
                    x * .15625f + .03125f, top, z * .15625f + .03125f, 0xffcccccc);
        }
    }
}
