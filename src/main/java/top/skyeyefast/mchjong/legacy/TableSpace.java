package top.skyeyefast.mchjong.legacy;

import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.EnumPushReaction;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyInteger;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** Eight saved edge cells reserve the visible tabletop around a newly placed table. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class TableSpace extends Block {
    private static final PropertyInteger EDGE = PropertyInteger.create("edge", 0, 7);
    private static final List<BlockPos> OFFSETS = List.of(
        new BlockPos(-1, 0, -1), new BlockPos(-1, 0, 0), new BlockPos(-1, 0, 1),
        new BlockPos(0, 0, -1), new BlockPos(0, 0, 1),
        new BlockPos(1, 0, -1), new BlockPos(1, 0, 0), new BlockPos(1, 0, 1));
    static final TableSpace BLOCK = new TableSpace();

    private TableSpace() {
        super(Material.WOOD);
        setRegistryName(MchjongLegacy.ID, "table_space");
        setHardness(2.5F);
        setSoundType(SoundType.WOOD);
        setHarvestLevel("axe", 0);
        setDefaultState(blockState.getBaseState().withProperty(EDGE, 0));
    }

    @SubscribeEvent public static void blocks(RegistryEvent.Register<Block> event) { event.getRegistry().register(BLOCK); }

    static boolean canReserve(World world, BlockPos center) {
        if (center.getY() < 1 || center.getY() + 1 >= world.getHeight()
                || !world.isBlockLoaded(center.down()) || !world.isSideSolid(center.down(), EnumFacing.UP)) return false;
        if (!clear(world, center) || !clear(world, center.up())) return false;
        for (BlockPos offset : OFFSETS) {
            BlockPos edge = center.add(offset);
            if (!clear(world, edge) || !clear(world, edge.up())) return false;
        }
        return true;
    }

    private static boolean clear(World world, BlockPos at) {
        if (!world.getWorldBorder().contains(at) || !world.isBlockLoaded(at)) return false;
        var state = world.getBlockState(at);
        return !state.getMaterial().isLiquid() && state.getBlock().isReplaceable(world, at);
    }

    static void reserve(World world, BlockPos center) {
        for (int i = 0; i < OFFSETS.size(); i++) {
            BlockPos pos = center.add(OFFSETS.get(i));
            if (!clear(world, pos) || !clear(world, pos.up())) return;
        }
        for (int i = 0; i < OFFSETS.size(); i++) {
            BlockPos pos = center.add(OFFSETS.get(i));
            world.setBlockState(pos, BLOCK.getDefaultState().withProperty(EDGE, i), 3);
        }
    }

    static void clearEdges(World world, BlockPos center) {
        for (BlockPos offset : OFFSETS) {
            BlockPos edge = center.add(offset);
            if (!world.isBlockLoaded(edge)) continue;
            IBlockState state = world.getBlockState(edge);
            if (state.getBlock() == BLOCK && center(edge, state).equals(center)) world.setBlockToAir(edge);
        }
    }

    static BlockPos center(BlockPos pos, IBlockState state) { return pos.subtract(OFFSETS.get(state.getValue(EDGE))); }

    /** The center of the table whose edge lies at this position, or the position itself. */
    public static BlockPos center(IBlockAccess world, BlockPos pos) {
        var state = world.getBlockState(pos);
        return state.getBlock() == BLOCK ? center(pos, state) : pos;
    }

    @Override protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, EDGE); }
    @Override public int getMetaFromState(IBlockState state) { return state.getValue(EDGE); }
    @Override public IBlockState getStateFromMeta(int metadata) { return getDefaultState().withProperty(EDGE, metadata & 7); }
    @Override public boolean isOpaqueCube(IBlockState state) { return false; }
    @Override public boolean isFullCube(IBlockState state) { return false; }
    @Override public EnumBlockRenderType getRenderType(IBlockState state) { return EnumBlockRenderType.INVISIBLE; }
    @Override public EnumPushReaction getPushReaction(IBlockState state) { return EnumPushReaction.BLOCK; }
    @Override public int quantityDropped(java.util.Random random) { return 0; }

    @Override public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        BlockPos offset = OFFSETS.get(state.getValue(EDGE));
        double x = offset.getX() - .5, z = offset.getZ() - .5, half = TableGeometry.OUTER_HALF_WIDTH;
        var box = new AxisAlignedBB(Math.max(0, -half - x), .75, Math.max(0, -half - z),
            Math.min(1, half - x), 1, Math.min(1, half - z));
        BlockPos center = center(pos, state);
        if (world.getTileEntity(center) instanceof TableEntity table && table.manualPayments()) {
            var cell = new AxisAlignedBB(pos);
            for (int side = 0; side < 4; side++) {
                var drawer = TableGeometry.drawerBounds(side).offset(center.getX() + .5, center.getY(), center.getZ() + .5);
                if (drawer.intersects(cell)) {
                    box = box.union(drawer.intersect(cell).offset(-pos.getX(), -pos.getY(), -pos.getZ()));
                }
            }
        }
        return box;
    }

    @Override public AxisAlignedBB getCollisionBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        return getBoundingBox(state, world, pos);
    }

    @Override public ItemStack getPickBlock(IBlockState state, RayTraceResult target, World world, BlockPos pos, EntityPlayer player) {
        BlockPos center = center(pos, state);
        if (!world.isBlockLoaded(center)) return ItemStack.EMPTY;
        IBlockState table = world.getBlockState(center);
        return table.getBlock() instanceof TableBlock block ? block.getPickBlock(table, target, world, center, player) : ItemStack.EMPTY;
    }

    @Override public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                               EnumHand hand, EnumFacing face, float x, float y, float z) {
        BlockPos center = center(pos, state);
        if (!world.isBlockLoaded(center)) return false;
        IBlockState table = world.getBlockState(center);
        return table.getBlock() instanceof TableBlock block && block.onBlockActivated(world, center, table, player,
            hand, face, x + pos.getX() - center.getX(), y, z + pos.getZ() - center.getZ());
    }

    @Override public boolean removedByPlayer(IBlockState state, World world, BlockPos pos, EntityPlayer player, boolean harvest) {
        if (!world.isRemote && player.isCreative()) {
            BlockPos center = center(pos, state);
            if (world.isBlockLoaded(center) && world.getBlockState(center).getBlock() instanceof TableBlock) {
                world.destroyBlock(center, false);
                return true;
            }
        }
        return super.removedByPlayer(state, world, pos, player, harvest);
    }

    @Override public void breakBlock(World world, BlockPos pos, IBlockState state) {
        BlockPos center = center(pos, state);
        if (!world.isRemote && world.isBlockLoaded(center) && world.getBlockState(center).getBlock() instanceof TableBlock)
            world.destroyBlock(center, true);
        super.breakBlock(world, pos, state);
    }
}
