package top.skyeyefast.mchjong.legacy;

import javax.annotation.Nullable;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.NonNullList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.EntityEntry;
import net.minecraftforge.fml.common.registry.EntityEntryBuilder;
import net.minecraftforge.fml.common.registry.GameRegistry;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.registries.IForgeRegistry;

@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class StoolBlock extends Block {
    static final double HEIGHT = 10 / 16.0;
    private static final AxisAlignedBB SHAPE = new AxisAlignedBB(.125, 0, .125, .875, HEIGHT, .875);
    static final StoolBlock BLOCK = new StoolBlock();
    static final Item ITEM = new StoolItem(BLOCK);

    private StoolBlock() {
        super(Material.WOOD);
        setRegistryName(MchjongLegacy.ID, "mahjong_stool");
        setTranslationKey("mchjong.mahjong_stool");
        setCreativeTab(MchjongLegacy.TAB);
        setHardness(2.5F);
        setSoundType(SoundType.WOOD);
        setHarvestLevel("axe", 0);
    }

    @SubscribeEvent public static void blocks(RegistryEvent.Register<Block> event) {
        event.getRegistry().register(BLOCK);
        GameRegistry.registerTileEntity(Furniture.class, BLOCK.getRegistryName());
    }

    @SubscribeEvent public static void items(RegistryEvent.Register<Item> event) { event.getRegistry().register(ITEM); }

    @SubscribeEvent public static void entities(RegistryEvent.Register<EntityEntry> event) {
        event.getRegistry().register(EntityEntryBuilder.<SeatEntity>create()
            .entity(SeatEntity.class).factory(SeatEntity::new)
            .id(new ResourceLocation(MchjongLegacy.ID, "seat"), 0).name("mchjong.seat").tracker(64, 2, false).build());
        event.getRegistry().register(EntityEntryBuilder.<ThrownMahjongTile>create()
            .entity(ThrownMahjongTile.class).factory(ThrownMahjongTile::new)
            .id(new ResourceLocation(MchjongLegacy.ID, "mahjong_tile"), 1).name("mchjong.mahjong_tile")
            .tracker(64, 10, true).build());
        event.getRegistry().register(EntityEntryBuilder.<ScoringChartEntity>create()
            .entity(ScoringChartEntity.class).factory(ScoringChartEntity::new)
            .id(new ResourceLocation(MchjongLegacy.ID, "scoring_chart"), 2).name("mchjong.scoring_chart")
            .tracker(160, Integer.MAX_VALUE, false).build());
    }

    static void recipes(IForgeRegistry<IRecipe> registry, int slab, Equipment.Material wood, Block fence) {
        for (var color : EnumDyeColor.values()) {
            var result = stack(wood, color.getMetadata());
            result.setCount(2);
            registry.register(new ShapedOreRecipe(BLOCK.getRegistryName(), result, "CC", "SS", "FF",
                'C', new ItemStack(Blocks.CARPET, 1, color.getMetadata()), 'S', new ItemStack(Blocks.WOODEN_SLAB, 1, slab),
                'F', fence).setRegistryName(MchjongLegacy.ID, "mahjong_stool_" + wood.key + "_" + name(color)));
        }
    }

    private static String name(EnumDyeColor color) {
        return color == EnumDyeColor.SILVER ? "light_gray" : color.getName();
    }

    static int color(ItemStack stack) { return Math.max(0, Equipment.color(stack)); }

    static ItemStack stack(Equipment.Material wood, int color) {
        var stack = new ItemStack(ITEM);
        Equipment.tag(stack).setString("MchjongWood", wood.key);
        Equipment.tag(stack).setInteger("MchjongColor", color);
        return stack;
    }

    @Override public boolean hasTileEntity(IBlockState state) { return true; }
    @Override public TileEntity createTileEntity(World world, IBlockState state) { return new Furniture(); }
    @Override public boolean isOpaqueCube(IBlockState state) { return false; }
    @Override public boolean isFullCube(IBlockState state) { return false; }
    @Override public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) { return SHAPE; }
    @Override public EnumBlockRenderType getRenderType(IBlockState state) { return EnumBlockRenderType.ENTITYBLOCK_ANIMATED; }

    @Override public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                               EnumHand hand, EnumFacing side, float x, float y, float z) {
        if (player.isSneaking()) return false;
        if (world.isRemote || player.isSpectator()) return true;
        for (int seat = 0; seat < 4; seat++) {
            var center = TableSeats.center(pos, seat);
            if (world.isBlockLoaded(center) && world.getTileEntity(center) instanceof TableEntity table) {
                TableSeats.sit(player, table, seat);
                return true;
            }
        }
        player.sendStatusMessage(new TextComponentTranslation("message.mchjong.no_table"), true);
        return true;
    }

    @Override public void onBlockPlacedBy(World world, BlockPos pos, IBlockState state, EntityLivingBase placer, ItemStack stack) {
        if (!world.isRemote && world.getTileEntity(pos) instanceof Furniture furniture) {
            furniture.wood = Equipment.wood(stack);
            furniture.color = color(stack);
            furniture.markDirty();
            world.notifyBlockUpdate(pos, state, state, 3);
        }
    }

    private ItemStack drop(IBlockAccess world, BlockPos pos) {
        return world.getTileEntity(pos) instanceof Furniture f ? stack(f.wood, f.color) : stack(Equipment.Material.OAK, 0);
    }

    @Override public ItemStack getPickBlock(IBlockState state, RayTraceResult hit, World world, BlockPos pos, EntityPlayer player) {
        return drop(world, pos);
    }

    @Override public void getDrops(NonNullList<ItemStack> drops, IBlockAccess world, BlockPos pos, IBlockState state, int fortune) {
        drops.add(drop(world, pos));
    }

    // Keep the wood and color available to getDrops until harvesting is complete.
    @Override public boolean removedByPlayer(IBlockState state, World world, BlockPos pos, EntityPlayer player, boolean harvest) {
        return harvest || super.removedByPlayer(state, world, pos, player, false);
    }

    @Override public void harvestBlock(World world, EntityPlayer player, BlockPos pos, IBlockState state, @Nullable TileEntity tile, ItemStack tool) {
        super.harvestBlock(world, player, pos, state, tile, tool);
        world.setBlockToAir(pos);
    }

    public static final class Furniture extends TileEntity {
        Equipment.Material wood = Equipment.Material.OAK;
        int color;

        @Override public NBTTagCompound writeToNBT(NBTTagCompound tag) {
            super.writeToNBT(tag);
            tag.setString("MchjongWood", wood.key);
            tag.setInteger("MchjongColor", color);
            return tag;
        }

        @Override public void readFromNBT(NBTTagCompound tag) {
            super.readFromNBT(tag);
            wood = Equipment.Material.find(tag.getString("MchjongWood"), Equipment.Material.OAK);
            if (!wood.wood()) wood = Equipment.Material.OAK;
            color = Math.clamp(tag.getInteger("MchjongColor"), 0, 15);
        }

        @Override public NBTTagCompound getUpdateTag() { return writeToNBT(new NBTTagCompound()); }

        @Override public SPacketUpdateTileEntity getUpdatePacket() {
            return new SPacketUpdateTileEntity(pos, 0, getUpdateTag());
        }

        @Override public void onDataPacket(NetworkManager manager, SPacketUpdateTileEntity packet) {
            readFromNBT(packet.getNbtCompound());
        }
    }

    private static final class StoolItem extends ItemBlock {
        StoolItem(Block block) {
            super(block);
            setRegistryName(block.getRegistryName());
        }

        @Override public void getSubItems(CreativeTabs tab, NonNullList<ItemStack> items) {
            if (!isInCreativeTab(tab)) return;
            for (int color = 0; color < 16; color++) items.add(stack(Equipment.Material.OAK, color));
        }

        @Override public String getItemStackDisplayName(ItemStack stack) {
            String key = name(EnumDyeColor.byMetadata(color(stack)));
            return new TextComponentTranslation("block.mchjong.mahjong_stool." + key).getUnformattedText();
        }

        @Override public int getItemBurnTime(ItemStack stack) { return 0; }
    }
}
