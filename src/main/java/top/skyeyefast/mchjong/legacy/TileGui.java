package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.gui.Gui.drawModalRectWithCustomSizedTexture;
import static net.minecraft.client.gui.Gui.drawRect;

import java.util.Comparator;
import java.util.function.IntPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;

/** Flat tiles in the look of one table: its faces, its opaque set and, for Washizu mahjong, its glass set. */
record TileGui(TableAppearance appearance, TileFaces faces, IntPredicate glass) {
    private static final ResourceLocation BACK = new ResourceLocation("mchjong:textures/tile/back.png");

    /** {@code depth} rows of the tile's body and back show below the face, as if it stood on the felt. */
    void tile(int id, int x, int y, int width, int depth, boolean marked, TileDimensions size) {
        tile(id, x, y, width, depth, false, false, marked, size);
    }

    private void tile(int id, int x, int y, int width, int depth, boolean back, boolean sideways, boolean marked,
                      TileDimensions size) {
        var style = id >= 0 && glass.test(id) ? appearance.forGlass() : appearance;
        int height = Math.round(width * size.ratio()), across = sideways ? height : width, along = sideways ? width : height;
        if (depth > 0) {
            int backDepth = Math.max(1, depth / 3);
            drawRect(x, y + along, x + across, y + along + depth - backDepth, style.bodyTint());
            drawRect(x, y + along + depth - backDepth, x + across, y + along + depth, style.backTint());
        }
        GlStateManager.pushMatrix();
        GlStateManager.translate(sideways ? x + height : x, y, 0);
        if (sideways) GlStateManager.rotate(90, 0, 0, 1);
        if (back || id < 0) {
            drawRect(1, 1, width - 1, height - 1, style.backTint());
            GlStateManager.color(1, 1, 1, 1);
            Minecraft.getMinecraft().getTextureManager().bindTexture(ClientPresets.back(style.backPreset(), BACK));
            GlStateManager.enableBlend();
            drawModalRectWithCustomSizedTexture(1, 1, 0, 0, width - 2, height - 2, width - 2, height - 2);
            GlStateManager.disableBlend();
        } else {
            faces.draw(id, 1, 1, width - 2, height - 2);
        }
        if (depth > 0) {
            drawRect(1, 1, width - 1, 2, 0x55ffffff);
            drawRect(1, 2, 2, height - 1, 0x33ffffff);
            drawRect(width - 2, 2, width - 1, height - 1, 0x33000000);
            drawRect(2, height - 2, width - 1, height - 1, 0x44000000);
        }
        MahjongUi.outline(0, 0, width, height, marked ? 0xffffbd51 : 0xffa99c80);
        GlStateManager.popMatrix();
    }

    void meld(MeldLayout layout, int x, int y, int tileWidth, int depth) {
        double scale = tileWidth / (double) layout.dimensions().width();
        // Paint the rear added-kan tile first so its body and shadow stay behind the called tile.
        for (var part : layout.parts().stream()
                .sorted(Comparator.comparingDouble(MeldLayout.Part::z).thenComparingDouble(MeldLayout.Part::x)).toList()) {
            double span = part.sideways() ? layout.dimensions().height() : layout.dimensions().width();
            double along = part.sideways() ? layout.dimensions().width() : layout.dimensions().height();
            tile(part.tile(), x + (int) Math.round((part.x() - span / 2) * scale),
                y + (int) Math.round((part.z() + layout.dimensions().height() / 2.0 - along / 2) * scale),
                tileWidth, depth, part.back(), part.sideways(), part.sideways(), layout.dimensions());
        }
    }

    static int meldWidth(MeldLayout layout, int tileWidth) {
        return (int) Math.ceil(layout.width() * tileWidth / layout.dimensions().width());
    }

    /** How far a meld reaches above its row, which only an added kan does. */
    static int meldRaise(MeldLayout layout, int tileWidth) {
        double scale = tileWidth / (double) layout.dimensions().width();
        int raise = 0;
        for (var part : layout.parts()) {
            double along = part.sideways() ? layout.dimensions().width() : layout.dimensions().height();
            raise = Math.max(raise, (int) -Math.round((part.z() + layout.dimensions().height() / 2.0 - along / 2) * scale));
        }
        return raise;
    }
}
