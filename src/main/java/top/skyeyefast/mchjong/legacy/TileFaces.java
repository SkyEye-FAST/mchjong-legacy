package top.skyeyefast.mchjong.legacy;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import top.skyeyefast.mchjong.config.PresetArchives;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Tile;

/** The main mod's engraving sizes and regional defaults, loaded one cell at a time on 1.12. */
final class TileFaces {
    static final TileFaces KANTO = new TileFaces("kanto"), KANSAI = new TileFaces("kansai"),
        HONG_KONG = new TileFaces("hong_kong"), SICHUAN = new TileFaces("sichuan"),
        TAIWAN = new TileFaces("taiwan"), FUJIAN = new TileFaces("fujian");
    static final List<TileFaces> BUILTINS = List.of(KANTO, KANSAI, HONG_KONG, SICHUAN, TAIWAN, FUJIAN);

    private static final int WIDTH = 256, HEIGHT = 384;
    private final String id, directory;
    private final PresetArchives.Images custom;
    private final ResourceLocation[] guiCells = new ResourceLocation[45];
    private final ResourceLocation[] worldCells = new ResourceLocation[45];

    private TileFaces(String key) {
        this.id = "mchjong:" + key;
        this.directory = key.equals("kanto") ? "tiles" : "tile_faces/" + key + "/tiles";
        custom = null;
    }

    TileFaces(String id, PresetArchives.Images custom) {
        this.id = id;
        this.custom = custom;
        directory = "presets/" + id.replace(':', '/');
    }

    String id() { return id; }

    String label() {
        return custom != null ? custom.name() : I18n.format("preset.mchjong." + id.substring(id.indexOf(':') + 1));
    }

    static String tileLabel(int id, boolean notation, String facePresetId) {
        if (Tile.isFlower(id)) {
            int index = id - 136;
            if (notation) return (index + 1) + "q";
            String flower = index < 4 ? List.of("spring", "summer", "autumn", "winter").get(index) : switch (facePresetId) {
                case "mchjong:kanto" -> List.of("fortune", "prosperity", "longevity", "nobility").get(index - 4);
                case "mchjong:hong_kong", "mchjong:sichuan", "mchjong:taiwan", "mchjong:fujian" ->
                    List.of("plum", "orchid", "chrysanthemum", "bamboo").get(index - 4);
                default -> List.of("plum", "orchid", "bamboo", "chrysanthemum").get(index - 4);
            };
            return I18n.format("flower.mchjong." + flower);
        }
        int kind = Tile.kind(id);
        if (notation) return Tile.red(id) ? "0" + "mps".charAt(kind / 9) : Tile.notation(kind);
        String label = I18n.format("tile.mchjong." + Tile.notation(kind));
        return Tile.red(id) ? I18n.format("tile.mchjong.red", label) : label;
    }

    static TileFaces valueOf(String name) {
        String key = name.toLowerCase(Locale.ROOT);
        String id = key.indexOf(':') < 0 ? "mchjong:" + key : key;
        for (var builtin : BUILTINS) if (builtin.id.equals(id)) return builtin;
        throw new IllegalArgumentException("Unknown built-in face preset: " + name);
    }

    void release() {
        release(guiCells);
        release(worldCells);
    }

    private static void release(ResourceLocation[] cells) {
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] != null) Minecraft.getMinecraft().getTextureManager().deleteTexture(cells[i]);
            cells[i] = null;
        }
    }

    static TileFaces of(MahjongVariant variant, TableAppearance appearance) {
        if (appearance.preset().isEmpty()) return of(variant);
        String id = Equipment.parsePresetId(appearance.preset());
        TileFaces base = id == null ? KANSAI : ClientPresets.face(id, KANSAI);
        return ClientPresets.selectedFace(base);
    }

    static TileFaces of(MahjongVariant variant) {
        if (variant == null) return ClientPresets.selectedFace(KANTO);
        return ClientPresets.selectedFace(switch (variant.key()) {
            case "mcr", "hong_kong", "zung_jung" -> HONG_KONG;
            case "sichuan" -> SICHUAN;
            case "taiwan" -> TAIWAN;
            default -> KANSAI;
        });
    }

    private static int index(int id) {
        if (Tile.isFlower(id)) return 37 + id - 136;
        int kind = Tile.kind(id);
        return Tile.red(id) ? 34 + kind / 9 : kind;
    }

    ResourceLocation texture(int id) { return texture(id, false); }

    ResourceLocation texture(int id, boolean world) {
        var cells = world ? worldCells : guiCells;
        int cell = index(id);
        if (cells[cell] == null) {
            String key = cell < 34 ? Tile.notation(cell) : cell < 37 ? "0" + "mps".charAt(cell - 34) : (cell - 36) + "q";
            var source = new ResourceLocation("mchjong:textures/" + directory + "/" + key + ".png");
            var location = new ResourceLocation("mchjong:dynamic/" + (world ? "world/" : "") + directory + "/" + key);
            boolean blank = cell == Tile.WHITE && (this == KANSAI || this == KANTO);
            byte[] png = custom == null ? null : custom.tiles().get(key);
            Minecraft.getMinecraft().getTextureManager().loadTexture(location, new Engraving(source, blank, png, world));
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
        private static final int MIP_LEVELS = 5;
        private final boolean blank, world;
        private final byte[] png;

        Engraving(ResourceLocation source, boolean blank, byte[] png, boolean world) {
            this.world = world;
            this.source = source;
            this.blank = blank;
            this.png = png;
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
                    BufferedImage ink;
                    if (png != null) {
                        ink = TextureUtil.readBufferedImage(new ByteArrayInputStream(png));
                    } else {
                        try (var resource = resources.getResource(source)) {
                            ink = TextureUtil.readBufferedImage(resource.getInputStream());
                        }
                    }
                    if (ink == null) throw new IOException("Invalid engraving: " + source);
                    double scale = Math.min(240.0 / ink.getWidth(), 320.0 / ink.getHeight());
                    int w = Math.max(1, (int) Math.round(ink.getWidth() * scale));
                    int h = Math.max(1, (int) Math.round(ink.getHeight() * scale));
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    graphics.drawImage(ink, (WIDTH - w) / 2, (HEIGHT - h) / 2, w, h, null);
                }
            } finally {
                graphics.dispose();
            }
            if (!world) {
                TextureUtil.uploadTextureImageAllocate(getGlTextureId(), image, true, true);
                return;
            }
            // Downsample the opaque composition, not the transparent ink alone. The world-facing
            // plate has its own GL texture so the HUD and item renderer retain their crisp filter.
            int[][] levels = new int[MIP_LEVELS + 1][];
            levels[0] = image.getRGB(0, 0, WIDTH, HEIGHT, null, 0, WIDTH);
            levels = TextureUtil.generateMipmapData(MIP_LEVELS, WIDTH, levels);
            TextureUtil.allocateTextureImpl(getGlTextureId(), MIP_LEVELS, WIDTH, HEIGHT);
            TextureUtil.uploadTextureMipmap(levels, WIDTH, HEIGHT, 0, 0, true, true);
        }
    }
}
