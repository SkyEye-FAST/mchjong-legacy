package top.skyeyefast.mchjong.legacy;

import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.Tile;

record ClientVariantDefinitions(MahjongVariant variant) {
    static ClientVariantDefinitions get(MahjongVariant variant) { return new ClientVariantDefinitions(variant); }
    boolean usesChinesePublicArea() { return variant != MahjongVariant.RIICHI; }
    int concealedHandSize() { return variant == MahjongVariant.TAIWAN ? 16 : 13; }
    TileDimensions tileDimensions() {
        return variant == MahjongVariant.RIICHI ? TileDimensions.SMALL
            : variant == MahjongVariant.TAIWAN ? TileDimensions.TAIWAN : TileDimensions.LARGE;
    }
    MeldLayout meldLayout(Meld meld, int owner, boolean reveal) {
        if (variant == MahjongVariant.RIICHI) return MeldLayout.of(meld, owner);
        if (variant == MahjongVariant.SICHUAN) return MeldLayout.nativeMeld(meld, owner, tileDimensions(), reveal);
        if (variant.key().equals("hong_kong")) reveal = true;
        if (variant == MahjongVariant.TAIWAN) reveal = !meld.tiles().contains(Tile.HIDDEN);
        return MeldLayout.chinese(meld, owner, reveal, tileDimensions());
    }
}
