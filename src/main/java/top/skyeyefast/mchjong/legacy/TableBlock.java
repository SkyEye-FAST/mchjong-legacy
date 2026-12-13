package top.skyeyefast.mchjong.legacy;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.InventoryHelper;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class TableBlock extends Block {
    TableBlock(String name) {
        super(Material.WOOD);
        setRegistryName(MchjongLegacy.ID, name);
        setTranslationKey("mchjong." + name);
        setCreativeTab(CreativeTabs.DECORATIONS);
        setHardness(2.5F);
    }

    @Override public boolean hasTileEntity(IBlockState state) { return true; }
    @Override public TileEntity createTileEntity(World world, IBlockState state) { return new TableEntity(); }
    @Override public boolean isOpaqueCube(IBlockState state) { return false; }
    @Override public boolean isFullCube(IBlockState state) { return false; }
    @Override public net.minecraft.util.EnumBlockRenderType getRenderType(IBlockState state) {
        return net.minecraft.util.EnumBlockRenderType.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing side, float x, float y, float z) {
        if (world.isRemote || player.isSpectator() || !(world.getTileEntity(pos) instanceof TableEntity table)) return true;
        if (table.canEquip() && (player.isSneaking() || !table.hasSupplies(2))) {
            player.openGui(MchjongLegacy.INSTANCE, TableNetwork.EQUIPMENT, world, pos.getX(), pos.getY(), pos.getZ());
        } else if (table.join(player)) {
            player.openGui(MchjongLegacy.INSTANCE, TableNetwork.PLAY_TABLE, world, pos.getX(), pos.getY(), pos.getZ());
        }
        return true;
    }

    @Override public void breakBlock(World world, BlockPos pos, IBlockState state) {
        if (!world.isRemote && world.getTileEntity(pos) instanceof TableEntity table) {
            table.flushReplays();
            for (int slot = 0; slot < table.equipment.getSlots(); slot++) {
                var stack = table.equipment.extractItem(slot, 1, false);
                if (!stack.isEmpty()) InventoryHelper.spawnItemStack(world, pos.getX(), pos.getY(), pos.getZ(), stack);
            }
        }
        super.breakBlock(world, pos, state);
    }
}
