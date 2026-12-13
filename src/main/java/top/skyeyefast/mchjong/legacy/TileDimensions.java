package top.skyeyefast.mchjong.legacy;

import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantApi;

/** Physical envelope in blocks on the 2.625-block felt. */
@VariantApi
public record TileDimensions(float width, float height, float depth) {
    /** Reference geometry used by {@link TileMesh} before per-variant scaling. */
    static final TileDimensions CANONICAL = new TileDimensions(.104f, .160f, .0726f);
    /** AMOS 28 mm tile (20.5 x 28 x 16.5 mm) on a 700 mm felt, scaled 1.12x for readability. */
    public static final TileDimensions SMALL = new TileDimensions(20.5f * 2.625f / 700 * 1.12f, 28.0f * 2.625f / 700 * 1.12f, 16.5f * 2.625f / 700 * 1.12f);
    /** Taiwanese 36 mm tile (26 x 36 x 19 mm) on an 815 mm felt, scaled 1.05x for readability. */
    public static final TileDimensions TAIWAN = new TileDimensions(26.0f * 2.625f / 815 * 1.05f, 36.0f * 2.625f / 815 * 1.05f, 19.0f * 2.625f / 815 * 1.05f);
    /** Chinese 42 mm tile (32 x 42 x 22 mm) on an 875 mm 40-size felt. */
    public static final TileDimensions LARGE = new TileDimensions(32.0f * 2.625f / 875, 42.0f * 2.625f / 875, 22.0f * 2.625f / 875);

    public static TileDimensions of(MahjongVariant variant) {
        return ClientVariantDefinitions.get(variant).tileDimensions();
    }

    public float ratio() { return height / width; }
}
