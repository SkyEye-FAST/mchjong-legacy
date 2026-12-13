package top.skyeyefast.mchjong.legacy;

import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;

record ClientVariantDefinitions(MahjongVariant variant) {
    static ClientVariantDefinitions get(MahjongVariant variant) { return new ClientVariantDefinitions(variant); }
    boolean usesChinesePublicArea() { return variant != MahjongVariant.RIICHI; }
    int concealedHandSize() { return variant == MahjongVariant.TAIWAN ? 16 : 13; }
    TileDimensions tileDimensions() {
        return variant == MahjongVariant.RIICHI ? TileDimensions.SMALL
            : variant == MahjongVariant.TAIWAN ? TileDimensions.TAIWAN : TileDimensions.LARGE;
    }
    MeldLayout meldLayout(Meld meld, int owner, boolean reveal) {
        return variant == MahjongVariant.RIICHI || variant == MahjongVariant.SICHUAN
            ? MeldLayout.nativeMeld(meld, owner, tileDimensions(), reveal)
            : MeldLayout.chinese(meld, owner, reveal, tileDimensions());
    }
}
