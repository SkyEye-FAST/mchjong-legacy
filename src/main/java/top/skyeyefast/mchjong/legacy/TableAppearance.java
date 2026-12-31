package top.skyeyefast.mchjong.legacy;

import net.minecraft.nbt.NBTTagCompound;

/** Strictly public presentation. Chunk watchers never receive stacks, hand identities or private session data. */
record TableAppearance(Equipment.Material wood, int cloth, boolean scorer, Equipment.Material material, int back,
                       String preset, int glassBack, boolean drawers, String backPreset) {
    static final TableAppearance EMPTY = new TableAppearance(Equipment.Material.OAK, -1, false,
        Equipment.Material.BONE, -1, "", -1, false, "");

    TableAppearance(Equipment.Material wood, int cloth, boolean scorer, Equipment.Material material, int back,
                    String preset) {
        this(wood, cloth, scorer, material, back, preset, -1, false, "");
    }

    TableAppearance(Equipment.Material wood, int cloth, boolean scorer, Equipment.Material material, int back,
                    String preset, int glassBack) {
        this(wood, cloth, scorer, material, back, preset, glassBack, false, "");
    }

    TableAppearance(Equipment.Material wood, int cloth, boolean scorer, Equipment.Material material, int back,
                    String preset, int glassBack, boolean drawers) {
        this(wood, cloth, scorer, material, back, preset, glassBack, drawers, "");
    }

    TableAppearance {
        if (backPreset == null) backPreset = "";
    }

    NBTTagCompound write() {
        var tag = new NBTTagCompound();
        tag.setString("Wood", wood.key);
        tag.setInteger("Cloth", cloth);
        tag.setBoolean("Scorer", scorer);
        tag.setString("Material", material.key);
        tag.setInteger("Back", back);
        tag.setString("Preset", preset);
        tag.setInteger("GlassBack", glassBack);
        tag.setBoolean("Drawers", drawers);
        if (!backPreset.isEmpty()) tag.setString("BackPreset", backPreset);
        return tag;
    }

    static TableAppearance read(NBTTagCompound tag) {
        var wood = Equipment.Material.find(tag.getString("Wood"), Equipment.Material.OAK);
        var material = Equipment.Material.find(tag.getString("Material"), Equipment.Material.BONE);
        String parsedPreset = Equipment.parsePresetId(tag.getString("Preset"));
        String backPreset = Equipment.parsePresetId(tag.getString("BackPreset"));
        return new TableAppearance(wood.wood() ? wood : Equipment.Material.OAK, color(tag, "Cloth"),
            tag.getBoolean("Scorer"), material, color(tag, "Back"),
            parsedPreset != null ? Equipment.storedFacePreset(parsedPreset) : "",
            color(tag, "GlassBack"), tag.getBoolean("Drawers"),
            backPreset != null ? backPreset : "");
    }

    TableAppearance forGlass() {
        return material == Equipment.Material.GLASS ? this
            : new TableAppearance(wood, cloth, scorer, Equipment.Material.GLASS, glassBack, preset, glassBack, drawers, backPreset);
    }

    private static int color(NBTTagCompound tag, String key) {
        int color = tag.hasKey(key, 99) ? tag.getInteger(key) : -1;
        return color >= 0 && color < 16 ? color : -1;
    }

    int bodyTint() {
        return material == Equipment.Material.GLASS && back >= 0
            ? material.tint & 0xff000000 | Equipment.tint(back) & 0x00ffffff : material.tint;
    }

    int backTint() { return back < 0 || material == Equipment.Material.GLASS ? bodyTint() : Equipment.tint(back); }
}
