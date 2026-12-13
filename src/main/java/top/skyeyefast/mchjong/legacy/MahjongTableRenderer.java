package top.skyeyefast.mchjong.legacy;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.Tile;

/** The same furniture remains visible in the world before, during and after a match. */
final class MahjongTableRenderer extends TileEntitySpecialRenderer<TableEntity> {
    private final Map<Integer, FurnitureMesh> models = new HashMap<>();
    private static final Map<String, ResourceLocation> MATERIALS = new HashMap<>();
    private final ImmersiveTable standby = new ImmersiveTable(TileDimensions.SMALL, TileFaces.KANSAI);

    MahjongTableRenderer() { TableIndicator.housing(standby, 4, -1); }

    @Override public void render(TableEntity table, double x, double y, double z, float partial, int destroyStage, float alpha) {
        boolean automatic = table.getBlockType() == MchjongLegacy.AUTOMATIC;
        boolean drawers = Minecraft.getMinecraft().currentScreen instanceof TableScreen screen
            && screen.renderer.hasDrawers(table.getPos());
        var model = models.computeIfAbsent((automatic ? 1 : 0) + (drawers ? 2 : 0),
            key -> new FurnitureMesh(automatic, drawers));
        var textures = Minecraft.getMinecraft().getTextureManager();
        if (textures.getTexture(ClothTexture.ID) == null) textures.loadTexture(ClothTexture.ID, new ClothTexture());
        GlStateManager.pushMatrix();
        GlStateManager.translate(x + .5, y, z + .5);
        draw(model);
        if (automatic && !(Minecraft.getMinecraft().currentScreen instanceof TableScreen screen
                && screen.renderer.live() && screen.renderer.controller.pos.equals(table.getPos()))) {
            GlStateManager.translate(0, TableGeometry.FELT_Y, 0);
            GlStateManager.scale(1.0 / 320, 1.0 / 320, 1.0 / 320);
            standby.draw(null, true);
            GlStateManager.enableLighting();
        }
        GlStateManager.popMatrix();
    }

    static void draw(FurnitureShape model) {
        var tess = Tessellator.getInstance();
        var out = tess.getBuffer();
        GlStateManager.disableLighting();
        GlStateManager.color(1, 1, 1, 1);
        for (var entry : model.surfaces.entrySet()) {
            var texture = MATERIALS.computeIfAbsent(entry.getKey(), key -> switch (key) {
                case "cloth" -> ClothTexture.ID;
                case "plate" -> new ResourceLocation("mchjong:textures/tile/plain.png");
                case "green_dragon" -> TileFaces.KANSAI.texture(Tile.id(Tile.GREEN, 0, false));
                default -> new ResourceLocation("mchjong:textures/furniture/" + key + ".png");
            });
            Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
            out.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
            for (var v : entry.getValue()) {
                var p = v.pos();
                int c = v.color();
                out.pos(p.x, p.y, p.z).tex(v.u(), v.v()).color(c >> 16 & 255, c >> 8 & 255, c & 255, 255).endVertex();
            }
            tess.draw();
        }
        GlStateManager.enableLighting();
    }
}
