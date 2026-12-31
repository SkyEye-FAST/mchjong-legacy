package top.skyeyefast.mchjong.legacy;

import java.awt.image.BufferedImage;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

/** One cached texture per dye color, composed in ARGB from the active pack's felt and artwork. */
final class ClothTexture extends AbstractTexture {
    private static final ResourceLocation[] TABLE_IDS = new ResourceLocation[16];
    private static final ResourceLocation[] FOLDED_IDS = new ResourceLocation[16];
    private final int rgb;
    private final boolean folded;

    private ClothTexture(int dye, boolean folded) {
        rgb = Equipment.tint(dye);
        this.folded = folded;
    }

    static ResourceLocation get(int dye) { return get(dye, false); }

    static ResourceLocation get(int dye, boolean folded) {
        var textures = Minecraft.getMinecraft().getTextureManager();
        var ids = folded ? FOLDED_IDS : TABLE_IDS;
        if (ids[dye] == null) ids[dye] = new ResourceLocation("mchjong:dynamic/" + (folded ? "cloth_folded_" : "cloth_") + dye);
        if (textures.getTexture(ids[dye]) == null) textures.loadTexture(ids[dye], new ClothTexture(dye, folded));
        return ids[dye];
    }

    @Override public void loadTexture(IResourceManager resources) throws IOException {
        var pattern = read(resources, "cloth_pattern");
        var felt = read(resources, "felt");
        int width = Math.max(256, pattern.getWidth()), height = Math.max(256, pattern.getHeight());
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        float spanX = folded ? .56875f : 2.625f, spanZ = folded ? .53125f : 2.625f;
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int fx = Math.floorMod((int) Math.floor((x / (float) width - .5f) * spanX * felt.getWidth()), felt.getWidth());
            int fy = Math.floorMod((int) Math.floor((y / (float) height - .5f) * spanZ * felt.getHeight()), felt.getHeight());
            float edge = Math.min(Math.min(x, width - 1 - x) / (float) width,
                Math.min(y, height - 1 - y) / (float) height);
            float shade = !folded && edge >= .012f && edge < .024f ? .82f : 1;
            int base = felt.getRGB(fx, fy), tinted = 0xff000000;
            for (int channel = 0; channel < 3; channel++)
                tinted |= Math.round((base >>> (channel * 8) & 255) * (rgb >>> (channel * 8) & 255) / 255f * shade) << (channel * 8);
            int ink = pattern.getRGB(x * pattern.getWidth() / width, y * pattern.getHeight() / height);
            image.setRGB(x, y, over(tinted, ink));
        }

        TextureUtil.uploadTextureImageAllocate(getGlTextureId(), image, false, true);
    }

    private static BufferedImage read(IResourceManager resources, String name) throws IOException {
        try (var data = resources.getResource(new ResourceLocation("mchjong:textures/furniture/" + name + ".png"))) {
            return TextureUtil.readBufferedImage(data.getInputStream());
        }
    }

    static int over(int base, int ink) {
        int alpha = ink >>> 24, result = 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8)
            result |= (((ink >>> shift & 255) * alpha + (base >>> shift & 255) * (255 - alpha) + 127) / 255) << shift;
        return result;
    }
}
