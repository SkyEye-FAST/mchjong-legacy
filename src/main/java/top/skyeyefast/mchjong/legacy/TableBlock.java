package top.skyeyefast.mchjong.legacy;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class TableBlock extends Block {
    TableBlock() {
        super(Material.WOOD);
        setRegistryName(MchjongLegacy.TABLE);
        setTranslationKey("mchjong.automatic_mahjong_table");
        setCreativeTab(CreativeTabs.DECORATIONS);
        setHardness(2.5F);
    }

    @Override public boolean hasTileEntity(IBlockState state) { return true; }
    @Override public TileEntity createTileEntity(World world, IBlockState state) { return new TableEntity(); }
    @Override public boolean isOpaqueCube(IBlockState state) { return false; }
    @Override public boolean isFullCube(IBlockState state) { return false; }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing side, float x, float y, float z) {
        if (!world.isRemote && !player.isSpectator() && world.getTileEntity(pos) instanceof TableEntity table
                && table.join(player)) {
            player.openGui(MchjongLegacy.INSTANCE, 0, world, pos.getX(), pos.getY(), pos.getZ());
        }
        return true;
    }
}
