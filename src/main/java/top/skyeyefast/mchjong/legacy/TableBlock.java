package top.skyeyefast.mchjong.legacy;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.inventory.InventoryHelper;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import top.skyeyefast.mchjong.engine.LegacyDebug;

public final class TableBlock extends Block {
    private static final AxisAlignedBB TOP = new AxisAlignedBB(0, 12 / 16.0, 0, 1, 1, 1);
    private static final AxisAlignedBB PEDESTAL = new AxisAlignedBB(2 / 16.0, 0, 2 / 16.0, 14 / 16.0, 12 / 16.0, 14 / 16.0);

    TableBlock(String name) {
        super(Material.WOOD);
        boolean auto = name.equals("automatic_mahjong_table");
        setRegistryName(MchjongLegacy.ID, name);
        setTranslationKey("mchjong." + name);
        setCreativeTab(MchjongLegacy.TAB);
        setHardness(2.5F);
        setSoundType(auto ? SoundType.METAL : SoundType.WOOD);
        setHarvestLevel(auto ? "pickaxe" : "axe", 0);
    }

    @Override public boolean canPlaceBlockAt(World world, BlockPos pos) {
        return super.canPlaceBlockAt(world, pos) && TableSpace.canReserve(world, pos);
    }

    @Override public boolean hasTileEntity(IBlockState state) { return true; }
    @Override public TileEntity createTileEntity(World world, IBlockState state) { return new TableEntity(); }
    @Override public boolean isOpaqueCube(IBlockState state) { return false; }
    @Override public boolean isFullCube(IBlockState state) { return false; }
    @Override public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        return this == MchjongLegacy.AUTOMATIC ? FULL_BLOCK_AABB : TOP;
    }
    @Override public void addCollisionBoxToList(IBlockState state, World world, BlockPos pos, AxisAlignedBB entityBox,
                                              List<AxisAlignedBB> collidingBoxes, @Nullable Entity entity, boolean isActualState) {
        addCollisionBoxToList(pos, entityBox, collidingBoxes, TOP);
        if (this == MchjongLegacy.AUTOMATIC) addCollisionBoxToList(pos, entityBox, collidingBoxes, PEDESTAL);
    }
    @Override public net.minecraft.util.EnumBlockRenderType getRenderType(IBlockState state) {
        return net.minecraft.util.EnumBlockRenderType.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing side, float x, float y, float z) {
        if (world.isRemote || !(world.getTileEntity(pos) instanceof TableEntity table)) return true;
        if (table.session() != null && !table.session().lobby()
                && (player.isSpectator() || table.session().seatOf(player.getUniqueID()) < 0)) {
            player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation("message.mchjong.watch_in_world"), true);
            return true;
        }
        if (player.isSpectator()) return true;
        var held = player.getHeldItem(hand);
        if (table.manualPayments()) {
            int drawerSide = TableGeometry.drawerSide(new net.minecraft.util.math.Vec3d(x - 0.5, y, z - 0.5));
            if (drawerSide >= 0) {
                table.openSticks(player, drawerSide);
                return true;
            }
        }
        if (held.getItem() == Equipment.CLOTH) return table.useCloth(player, held);
        if (held.getItem() == MchjongLegacy.BOX) {
            table.openStorage(player);
            return true;
        }
        if (table.removeCloth(player, side)) return true;
        if (player.isSneaking() && (table.session() == null || table.session().lobby())
            && (table.session() == null || table.session().seatOf(player.getUniqueID()) < 0)) {
            TableSeats.viewLobby(player, table);
        } else if (player.isSneaking() || !table.canEquip()) TableSeats.open(player, table);
        else table.openStorage(player);
        return true;
    }

    @Override public void onBlockPlacedBy(World world, BlockPos pos, IBlockState state, EntityLivingBase placer, ItemStack stack) {
        if (!world.isRemote && world.getTileEntity(pos) instanceof TableEntity table) {
            table.equipment.placed(stack);
            TableSpace.reserve(world, pos);
        }
    }

    private ItemStack furniture(IBlockAccess world, BlockPos pos) {
        return Equipment.table(this, world.getTileEntity(pos) instanceof TableEntity table
            ? table.appearance().wood() : Equipment.Material.OAK);
    }

    @Override public ItemStack getPickBlock(IBlockState state, RayTraceResult target, World world, BlockPos pos, EntityPlayer player) {
        return furniture(world, pos);
    }

    @Override public void getDrops(NonNullList<ItemStack> drops, IBlockAccess world, BlockPos pos, IBlockState state, int fortune) {
        drops.add(furniture(world, pos));
    }

    // Retain the block entity until getDrops reads the wood. Contents still drop separately in breakBlock.
    @Override public boolean removedByPlayer(IBlockState state, World world, BlockPos pos, EntityPlayer player, boolean harvest) {
        return harvest || super.removedByPlayer(state, world, pos, player, false);
    }

    @Override public void harvestBlock(World world, EntityPlayer player, BlockPos pos, IBlockState state,
                                       @Nullable TileEntity table, ItemStack tool) {
        super.harvestBlock(world, player, pos, state, table, tool);
        world.setBlockToAir(pos);
    }

    @Override public void breakBlock(World world, BlockPos pos, IBlockState state) {
        if (!world.isRemote && world.getTileEntity(pos) instanceof TableEntity table) {
            table.flushReplays();
            if (table.session() != null && !LegacyDebug.tainted(table.session()) && MchjongLegacy.replays != null)
                MchjongLegacy.replays.retainOnRemoval(table.session());
            table.closeDrawerScreens();
            for (int slot = 0; slot < table.equipment.getSlots(); slot++) {
                var stack = table.equipment.extractItem(slot, 1, false);
                if (!stack.isEmpty()) InventoryHelper.spawnItemStack(world, pos.getX(), pos.getY(), pos.getZ(), stack);
            }
            for (var stack : table.equipment.drainDrawersAndPot()) {
                if (!stack.isEmpty()) InventoryHelper.spawnItemStack(world, pos.getX(), pos.getY(), pos.getZ(), stack);
            }
        }
        if (!world.isRemote) TableSpace.clearEdges(world, pos);
        super.breakBlock(world, pos, state);
    }
}
