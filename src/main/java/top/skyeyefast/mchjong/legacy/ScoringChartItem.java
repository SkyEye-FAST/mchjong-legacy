package top.skyeyefast.mchjong.legacy;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.NonNullList;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Wall-hanging scoring chart item supporting size cycling while sneaking and close-up reading in air. */
final class ScoringChartItem extends Item {
    static final String SIZE_TAG = "MchjongChartSize";

    ScoringChartItem() {
        setRegistryName(MchjongLegacy.ID, "scoring_chart");
        setTranslationKey("mchjong.scoring_chart");
        setCreativeTab(MchjongLegacy.TAB);
        setMaxStackSize(64);
    }

    @Override public void getSubItems(CreativeTabs tab, NonNullList<ItemStack> items) {
        if (!isInCreativeTab(tab)) return;
        for (var chartSize : ScoringChartSize.values()) {
            var stack = new ItemStack(this);
            setSize(stack, chartSize);
            items.add(stack);
        }
    }

    static ScoringChartSize size(ItemStack stack) {
        var tag = stack.getTagCompound();
        return tag != null && tag.hasKey(SIZE_TAG, 8)
            ? ScoringChartSize.byName(tag.getString(SIZE_TAG))
            : ScoringChartSize.STANDARD;
    }

    static void setSize(ItemStack stack, ScoringChartSize size) {
        Equipment.tag(stack).setString(SIZE_TAG, size.serializedName());
    }

    @Override public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                                EnumFacing facing, float hitX, float hitY, float hitZ) {
        if (!facing.getAxis().isHorizontal()) return EnumActionResult.FAIL;
        var placePos = pos.offset(facing);
        var stack = player.getHeldItem(hand);
        if (!player.canPlayerEdit(placePos, facing, stack)) return EnumActionResult.FAIL;
        var chartSize = size(stack);
        var entity = new ScoringChartEntity(world, placePos, facing, chartSize);
        if (entity.onValidSurface()) {
            if (!world.isRemote) {
                entity.playPlaceSound();
                world.spawnEntity(entity);
            }
            if (!player.capabilities.isCreativeMode) stack.shrink(1);
            return EnumActionResult.SUCCESS;
        }
        if (!world.isRemote) {
            player.sendStatusMessage(
                new TextComponentTranslation("message.mchjong.chart_space", chartSize.width(), chartSize.height()),
                true);
        }
        return EnumActionResult.FAIL;
    }

    @Override public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        var stack = player.getHeldItem(hand);
        if (player.isSneaking()) {
            if (!world.isRemote) {
                var next = size(stack).next();
                setSize(stack, next);
                player.sendStatusMessage(
                    new TextComponentTranslation("message.mchjong.chart_size", next.width(), next.height()), true);
                world.playSound(null, player.posX, player.posY, player.posZ,
                    SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.PLAYERS, 0.4F, 1.2F);
            }
            return new ActionResult<>(EnumActionResult.SUCCESS, stack);
        }
        if (world.isRemote) ScoringChartEntity.openClientScreen();
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    @Override @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, @Nullable World world, List<String> lines, ITooltipFlag flags) {
        var chartSize = size(stack);
        lines.add(TextFormatting.GRAY + new TextComponentTranslation(
            "item.mchjong.scoring_chart.size", chartSize.width(), chartSize.height()).getUnformattedText());
        lines.add(TextFormatting.GRAY + new TextComponentTranslation(
            "item.mchjong.scoring_chart.description").getUnformattedText());
    }
}
