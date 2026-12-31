package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.EnumRarity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.stats.StatList;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.NonNullList;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import top.skyeyefast.mchjong.config.BuiltinPresets;
import top.skyeyefast.mchjong.engine.RedFives;
import top.skyeyefast.mchjong.engine.Tile;

/** Item components stored as flat, namespaced 1.12 tags. No item damage values are repurposed. */
final class Equipment {
    static final int BOX_GUI = 8;
    static final String DEFAULT_FACE_PRESET = "mchjong:kansai";
    static final List<String> PRESETS = List.of("kansai", "kanto", "hong_kong", "sichuan", "taiwan", "fujian");
    static final List<String> BACK_PRESETS = buildBackPresets();

    private static List<String> buildBackPresets() {
        var list = new java.util.ArrayList<String>(1 + BuiltinPresets.BACKS.size());
        list.add(VoicePresets.DEFAULT);
        for (var id : BuiltinPresets.BACKS) list.add(id.toString());
        return List.copyOf(list);
    }
    static final List<Integer> STICKS = List.of(-10000, 0, 100, 1000, 5000, 10000);
    static final List<Integer> CARDS = List.of(-500, 0, 1, 8, 10, 50, 100);
    static final Item TILE = new TileItem(), CLOTH = new Supply("table_cloth");
    static final Item STICK = new Supply("point_stick"), CARD = new Supply("scoring_card");
    static final Item DYE = new Supply("mahjong_dye"), CREATIVE_DYE = new Supply("creative_mahjong_dye").setMaxStackSize(1);
    static final Item RED_DYE = new Supply("red_dora_dye"), UNDO = new Supply("undo_dye");
    static final Item SHUFFLER = new Supply("shuffling_mechanism"), ELEVATOR = new Supply("tile_elevator");
    static final Item SCORER = new Supply("electronic_scorer"), MAGAZINE = new Supply("box_magazine");
    static final Item TILE_BAG = new Supply("tile_bag");
    static final Item[] ITEMS = {TILE, CLOTH, STICK, CARD, DYE, CREATIVE_DYE, RED_DYE, UNDO, SHUFFLER, ELEVATOR, SCORER, MAGAZINE, TILE_BAG};

    enum Material {
        OAK(0xffb38b59), SPRUCE(0xff735037), BIRCH(0xffd7c59a), JUNGLE(0xffae7d60), ACACIA(0xffb66543),
        DARK_OAK(0xff50392d), MANGROVE(0xff884744), CHERRY(0xffdca7a5), BAMBOO(0xffc2ac63),
        CRIMSON(0xff85435f), WARPED(0xff43857f), BONE(0xffe7dfca), QUARTZ(0xffeeeae5), CALCITE(0xffcfcfca),
        GLASS(0x509cd4db), AMETHYST(0xffaa80cf);

        final int tint;
        final String key;
        Material(int tint) {
            this.tint = tint;
            key = name().toLowerCase(Locale.ROOT);
        }
        boolean wood() { return ordinal() < BONE.ordinal(); }
        String texture() { return wood() ? "wood" : key; }
        static Material find(String name, Material fallback) {
            for (var material : values()) if (material.key.equals(name)) return material;
            return fallback;
        }
    }

    private Equipment() {}

    static NBTTagCompound tag(ItemStack stack) {
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        return stack.getTagCompound();
    }

    static ItemStack one(ItemStack stack) {
        var copy = stack.copy();
        copy.setCount(1);
        return copy;
    }

    static Material wood(ItemStack stack) {
        var tag = stack.getTagCompound();
        var wood = tag != null ? Material.find(tag.getString("MchjongWood"), Material.OAK) : Material.OAK;
        return wood.wood() ? wood : Material.OAK;
    }

    static ItemStack table(TableBlock block, Material wood) {
        var stack = new ItemStack(block);
        tag(stack).setString("MchjongWood", wood.key);
        return stack;
    }

    static int color(ItemStack stack) {
        var tag = stack.getTagCompound();
        if (tag == null || !tag.hasKey("MchjongColor", 99)) return -1;
        int value = tag.getInteger("MchjongColor");
        return value >= 0 && value < 16 ? value : -1;
    }

    static int cloth(ItemStack stack) {
        int dye = color(stack);
        return dye < 0 ? EnumDyeColor.CYAN.getMetadata() : dye;
    }

    static int tint(int color) { return 0xff000000 | EnumDyeColor.byMetadata(color).getColorValue(); }

    static ItemStack dyed(ItemStack stack, int color) {
        var result = stack.copy();
        if (color >= 0) tag(result).setInteger("MchjongColor", color);
        else {
            var tag = result.getTagCompound();
            if (tag != null) {
                // 1.12 removeSubCompound ignores primitive values such as our integer dye.
                tag.removeTag("MchjongColor");
                if (tag.isEmpty()) result.setTagCompound(null);
            }
        }
        return result;
    }

    static ItemStack money(Item item, int points, int count) {
        var stack = new ItemStack(item, count);
        tag(stack).setInteger("MchjongPoints", points);
        return stack;
    }

    static int points(ItemStack stack) {
        var tag = stack.getTagCompound();
        return tag != null ? tag.getInteger("MchjongPoints") : 0;
    }

    static boolean validPresetId(@Nullable String id) {
        if (id == null || id.isEmpty() || id.length() > 128) return false;
        int colon = id.indexOf(':');
        if (colon <= 0 || colon == id.length() - 1 || id.indexOf(':', colon + 1) >= 0) return false;
        for (int i = 0; i < colon; i++) {
            char c = id.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '.' || c == '-')) return false;
        }
        for (int i = colon + 1; i < id.length(); i++) {
            char c = id.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '.' || c == '-' || c == '/')) return false;
        }
        return true;
    }

    @Nullable static String parsePresetId(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) return null;
        String id = raw.indexOf(':') < 0 ? MchjongLegacy.ID + ":" + raw : raw;
        return validPresetId(id) ? id : null;
    }

    static String storedFacePreset(String id) {
        String canonical = parsePresetId(id);
        if (canonical == null) return "kansai";
        if (canonical.startsWith(MchjongLegacy.ID + ":")) {
            String path = canonical.substring(MchjongLegacy.ID.length() + 1);
            if (PRESETS.contains(path)) return path;
        }
        return canonical;
    }

    static String preset(ItemStack stack) {
        var tag = stack.getTagCompound();
        String key = tag != null ? tag.getString("MchjongPreset") : "";
        String parsed = parsePresetId(key);
        return parsed != null ? parsed : DEFAULT_FACE_PRESET;
    }

    static String backPreset(ItemStack stack) {
        var tag = stack.getTagCompound();
        String key = tag != null ? tag.getString("MchjongBackPreset") : "";
        String parsed = parsePresetId(key);
        return parsed != null ? parsed : VoicePresets.DEFAULT;
    }

    static Material material(ItemStack stack) {
        var tag = stack.getTagCompound();
        return tag != null ? Material.find(tag.getString("MchjongMaterial"), Material.BONE) : Material.BONE;
    }

    static int face(ItemStack stack) {
        var tag = stack.getTagCompound();
        return tag != null && tag.hasKey("MchjongFace", 99) ? tag.getInteger("MchjongFace") : -1;
    }

    static boolean red(ItemStack stack) {
        var tag = stack.getTagCompound();
        return tag != null && tag.getBoolean("MchjongRed");
    }

    static boolean five(int face) { return face == 4 || face == 13 || face == 22; }

    static boolean validTile(ItemStack stack) {
        int face = face(stack);
        return stack.getItem() == TILE && face >= -1 && face <= 41 && (!red(stack) || five(face));
    }

    static int tileId(ItemStack stack) {
        int face = face(stack);
        if (!validTile(stack) || face < 0) return Tile.ABSENT;
        return face >= 34 ? 136 + face - 34 : Tile.id(face, 0, red(stack));
    }

    static ItemStack blank(Material material, int count) {
        var stack = new ItemStack(TILE, count);
        tag(stack).setString("MchjongMaterial", material.key);
        tag(stack).setInteger("MchjongFace", -1);
        return stack;
    }

    static ItemStack print(ItemStack template, int face, boolean red, int count, String preset) {
        return print(template, face, red, count, preset, backPreset(template));
    }

    static ItemStack print(ItemStack template, int face, boolean red, int count, String preset, String backPreset) {
        var result = template.copy();
        result.setCount(count);
        var root = tag(result);
        root.setInteger("MchjongFace", face);
        root.setBoolean("MchjongRed", red);
        root.setString("MchjongPreset", storedFacePreset(preset));
        String back = parsePresetId(backPreset);
        if (back != null && !VoicePresets.DEFAULT.equals(back)) {
            root.setString("MchjongBackPreset", back);
        } else {
            root.removeTag("MchjongBackPreset");
        }
        return result;
    }

    private static String text(String key, Object... args) {
        return new TextComponentTranslation(key, args).getUnformattedText();
    }

    static final class TableItem extends ItemBlock {
        TableItem(TableBlock block) {
            super(block);
            setRegistryName(block.getRegistryName());
        }

        @Override public void getSubItems(CreativeTabs tab, NonNullList<ItemStack> items) {
            if (!isInCreativeTab(tab)) return;
            for (var wood : Material.values()) if (wood.wood()) items.add(table((TableBlock) getBlock(), wood));
        }

        @Override public String getItemStackDisplayName(ItemStack stack) {
            var name = getRegistryName();
            return name == null ? super.getItemStackDisplayName(stack)
                : text("block.mchjong." + name.getPath() + "." + wood(stack).key);
        }

        @Override public int getItemBurnTime(ItemStack stack) { return 0; }

        @Override public EnumActionResult onItemUse(EntityPlayer player, World world, net.minecraft.util.math.BlockPos pos,
                                                    EnumHand hand, net.minecraft.util.EnumFacing facing, float hitX, float hitY, float hitZ) {
            var target = world.getBlockState(pos).getBlock().isReplaceable(world, pos) ? pos : pos.offset(facing);
            if (!TableSpace.canReserve(world, target)) {
                if (!world.isRemote) player.sendStatusMessage(new TextComponentTranslation("message.mchjong.space"), true);
                return EnumActionResult.FAIL;
            }
            return super.onItemUse(player, world, pos, hand, facing, hitX, hitY, hitZ);
        }
    }

    static final class TileItem extends Supply {
        TileItem() {
            super("mahjong_tile");
        }

        @Override public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
            var stack = player.getHeldItem(hand);
            if (!world.isRemote) {
                var thrown = new ThrownMahjongTile(world, player, one(stack));
                thrown.shoot(player, player.rotationPitch, player.rotationYaw, 0.0F, 1.5F, 1.0F);
                if (world.spawnEntity(thrown)) {
                    world.playSound(null, player.posX, player.posY, player.posZ,
                        MahjongSounds.TILE_THROW, SoundCategory.NEUTRAL, 0.5F,
                        0.4F / (world.rand.nextFloat() * 0.4F + 0.8F));
                    if (!player.capabilities.isCreativeMode) stack.shrink(1);
                }
            }
            player.addStat(StatList.getObjectUseStats(this));
            return new ActionResult<>(EnumActionResult.SUCCESS, stack);
        }
    }

    static final class BoxItem extends Supply {
        BoxItem() {
            super("mahjong_box");
            setMaxStackSize(1);
        }

        @Override public void getSubItems(CreativeTabs tab, NonNullList<ItemStack> items) {
            if (!isInCreativeTab(tab)) return;
            var empty = new ItemStack(this);
            tag(empty).setBoolean(BoxInventory.CASE, true);
            items.add(empty);
            for (var reds : RedFives.values()) items.add(BoxInventory.stocked(reds));
        }

        @Override public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
            var stack = player.getHeldItem(hand);
            if (player.isSpectator() || !BoxInventory.valid(stack)) return new ActionResult<>(EnumActionResult.FAIL, stack);
            if (!world.isRemote) {
                int slot = hand == EnumHand.OFF_HAND ? 40 : player.inventory.currentItem;
                player.openGui(MchjongLegacy.INSTANCE, BOX_GUI, world, slot, 0, 0);
            }
            return new ActionResult<>(EnumActionResult.SUCCESS, stack);
        }
    }

    private static class Supply extends Item {
        Supply(String name) {
            setRegistryName(MchjongLegacy.ID, name);
            setTranslationKey("mchjong." + name);
            setCreativeTab(MchjongLegacy.TAB);
        }

        @Override public net.minecraftforge.common.IRarity getForgeRarity(ItemStack stack) {
            return this == CREATIVE_DYE ? EnumRarity.EPIC : super.getForgeRarity(stack);
        }

        @Override public void getSubItems(CreativeTabs tab, NonNullList<ItemStack> items) {
            if (!isInCreativeTab(tab)) return;
            if (this == TILE) {
                for (var material : Material.values()) items.add(blank(material, 1));
            } else if (this == CLOTH) {
                for (int dye = 0; dye < 16; dye++) items.add(dyed(new ItemStack(this), dye));
            } else if (this == STICK || this == CARD) {
                for (int points : this == STICK ? STICKS : CARDS) items.add(money(this, points, 1));
            } else super.getSubItems(tab, items);
        }

        @Override public String getItemStackDisplayName(ItemStack stack) {
            if (this == CLOTH) {
                String name = EnumDyeColor.byMetadata(cloth(stack)).getName();
                return text("item.mchjong.table_cloth." + (name.equals("silver") ? "light_gray" : name));
            }
            if (this == STICK || this == CARD) {
                int points = points(stack);
                if (points < 0) return text("item.mchjong." + (this == STICK ? "bust_stick" : "debt_card"));
                if (points > 0) return text("item.mchjong." + (this == STICK ? "point_stick_value" : "scoring_card_value"), points);
            }
            return super.getItemStackDisplayName(stack);
        }

        @Override @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack stack, @Nullable World world, List<String> lines, ITooltipFlag flags) {
            if (this == TILE) {
                lines.add(text("legacy.mchjong.material." + material(stack).key));
                int id = tileId(stack);
                String facePreset = preset(stack);
                if (id == Tile.ABSENT) lines.add(text("item.mchjong.blank"));
                else lines.add(TileFaces.tileLabel(id, TableSettings.notationPreference(), facePreset));
                if (id >= 0) lines.add(ClientPresets.label(top.skyeyefast.mchjong.config.PresetArchives.Kind.FACE, facePreset));
                int dye = color(stack);
                if (dye >= 0) lines.add(text("item.fireworksCharge." + EnumDyeColor.byMetadata(dye).getTranslationKey()));
            } else if (this == MchjongLegacy.BOX && BoxInventory.valid(stack)) {
                var box = new BoxInventory(stack);
                lines.add(text("item.mchjong.box_count", box.tileCount()));
                var set = box.detectedSet();
                if (set != null) {
                    lines.add(text("item.mchjong.box_red_fives", text(set.redFives().translationKey())));
                    lines.add(TextFormatting.GREEN + text("item.mchjong.box_ready"));
                } else {
                    lines.add(TextFormatting.GRAY + text("item.mchjong.box_incomplete"));
                }
            } else if (this == STICK || this == CARD) {
                int pts = points(stack);
                if (pts == 0) lines.add(text("item.mchjong." + (this == STICK ? "unmarked" : "card_unmarked")));
                else {
                    String base = this == STICK ? "item.mchjong.denomination" : "item.mchjong.card_denomination";
                    lines.add(text(Math.abs(pts) == 1 ? base + ".one" : base + ".other", pts));
                }
            } else if (this == SHUFFLER || this == ELEVATOR || this == SCORER || this == MAGAZINE || this == TILE_BAG)
                lines.add(TextFormatting.GRAY + text(getTranslationKey() + ".description"));
        }
    }
}
