package top.skyeyefast.mchjong.legacy;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Tile;

/** The main mod's engraving sizes and regional defaults, loaded one cell at a time on 1.12. */
enum TileFaces {
    KANTO("tiles"), KANSAI("tile_faces/kansai/tiles"), HONG_KONG("tile_faces/hong_kong/tiles"),
    SICHUAN("tile_faces/sichuan/tiles"), TAIWAN("tile_faces/taiwan/tiles");

    private static final int WIDTH = 256, HEIGHT = 384;
    private final String directory;
    private final ResourceLocation[] cells = new ResourceLocation[45];

    TileFaces(String directory) { this.directory = directory; }

    static TileFaces of(MahjongVariant variant) {
        if (variant == null) return KANTO;
        return switch (variant.key()) {
            case "mcr", "hong_kong", "zung_jung" -> HONG_KONG;
            case "sichuan" -> SICHUAN;
            case "taiwan" -> TAIWAN;
            default -> KANSAI;
        };
    }

    private static int index(int id) {
        if (Tile.isFlower(id)) return 37 + id - 136;
        int kind = Tile.kind(id);
        return Tile.red(id) ? 34 + kind / 9 : kind;
    }

    ResourceLocation texture(int id) {
        int cell = index(id);
        if (cells[cell] == null) {
            String key = cell < 34 ? Tile.notation(cell) : cell < 37 ? "0" + "mps".charAt(cell - 34) : (cell - 36) + "q";
            var source = new ResourceLocation("mchjong:textures/" + directory + "/" + key + ".png");
            var location = new ResourceLocation("mchjong:dynamic/" + directory + "/" + key);
            boolean blank = cell == Tile.WHITE && (this == KANSAI || this == KANTO);
            Minecraft.getMinecraft().getTextureManager().loadTexture(location, new Engraving(source, blank));
            cells[cell] = location;
        }
        return cells[cell];
    }

    record Crop(float u, float v) {}

    static Crop crop(double aspect) {
        double width = Math.min(WIDTH, HEIGHT / aspect), height = width * aspect;
        if (width < 240 || height < 320) return new Crop(0, 0);
        return new Crop((float) ((1 - width / WIDTH) / 2), (float) ((1 - height / HEIGHT) / 2));
    }

    void draw(int tile, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) return;
        var crop = crop((double) height / width);
        GlStateManager.color(1, 1, 1, 1);
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture(tile));
        Gui.drawScaledCustomSizeModalRect(x, y, crop.u() * WIDTH, crop.v() * HEIGHT,
            Math.round((1 - 2 * crop.u()) * WIDTH), Math.round((1 - 2 * crop.v()) * HEIGHT),
            width, height, WIDTH, HEIGHT);
    }

    private static final class Engraving extends AbstractTexture {
        private final ResourceLocation source;
        private final boolean blank;

        Engraving(ResourceLocation source, boolean blank) {
            this.source = source;
            this.blank = blank;
        }

        @Override public void loadTexture(IResourceManager resources) throws IOException {
            var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
            var graphics = image.createGraphics();
            try {
                graphics.setColor(new Color(0xcbd0d4));
                graphics.fillRect(0, 0, WIDTH, HEIGHT);
                graphics.setColor(Color.WHITE);
                graphics.fillRect(4, 4, WIDTH - 8, HEIGHT - 8);
                if (!blank) {
                    try (var resource = resources.getResource(source)) {
                        var ink = TextureUtil.readBufferedImage(resource.getInputStream());
                        if (ink == null) throw new IOException("Invalid engraving: " + source);
                        double scale = Math.min(240.0 / ink.getWidth(), 320.0 / ink.getHeight());
                        int w = Math.max(1, (int) Math.round(ink.getWidth() * scale));
                        int h = Math.max(1, (int) Math.round(ink.getHeight() * scale));
                        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        graphics.drawImage(ink, (WIDTH - w) / 2, (HEIGHT - h) / 2, w, h, null);
                    }
                }
            } finally {
                graphics.dispose();
            }
            TextureUtil.uploadTextureImageAllocate(getGlTextureId(), image, true, true);
        }
    }
}
