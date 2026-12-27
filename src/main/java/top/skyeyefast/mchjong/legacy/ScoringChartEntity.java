package top.skyeyefast.mchjong.legacy;

import io.netty.buffer.ByteBuf;
import javax.annotation.Nullable;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityHanging;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.registry.IEntityAdditionalSpawnData;

/** Wall-mounted Riichi mahjong scoring chart hanging entity with a single frame and selectable sizes. */
public final class ScoringChartEntity extends EntityHanging implements IEntityAdditionalSpawnData {
    private static final DataParameter<Integer> DATA_SIZE =
        EntityDataManager.createKey(ScoringChartEntity.class, DataSerializers.VARINT);
    private static Runnable clientOpener;

    static void setClientOpener(Runnable opener) {
        clientOpener = opener;
    }

    static void openClientScreen() {
        if (clientOpener != null) clientOpener.run();
    }

    public ScoringChartEntity(World world) {
        super(world);
    }

    public ScoringChartEntity(World world, BlockPos pos, EnumFacing facing, ScoringChartSize size) {
        super(world, pos);
        // Set size before facing so updateFacingWithBoundingBox computes the final bounds.
        setChartSize(size);
        updateFacingWithBoundingBox(facing);
    }

    @Override protected void entityInit() {
        super.entityInit();
        dataManager.register(DATA_SIZE, ScoringChartSize.STANDARD.ordinal());
    }

    @Override public void notifyDataManagerChange(DataParameter<?> key) {
        super.notifyDataManagerChange(key);
        if (DATA_SIZE.equals(key) && facingDirection != null) {
            updateBoundingBox();
        }
    }

    ScoringChartSize chartSize() {
        return ScoringChartSize.byOrdinal(dataManager.get(DATA_SIZE));
    }

    void setChartSize(ScoringChartSize size) {
        dataManager.set(DATA_SIZE, size.ordinal());
        if (facingDirection != null) updateBoundingBox();
    }

    @Override public int getWidthPixels() { return chartSize().width() * 16; }
    @Override public int getHeightPixels() { return chartSize().height() * 16; }

    @Override public void writeEntityToNBT(NBTTagCompound tag) {
        super.writeEntityToNBT(tag);
        tag.setString("size", chartSize().serializedName());
    }

    @Override public void readEntityFromNBT(NBTTagCompound tag) {
        // Read size BEFORE super.readEntityFromNBT so EntityHanging's bounding box uses the real size.
        dataManager.set(DATA_SIZE, ScoringChartSize.byName(tag.getString("size")).ordinal());
        super.readEntityFromNBT(tag);
    }

    @Override public void writeSpawnData(ByteBuf buffer) {
        buffer.writeByte(facingDirection == null ? EnumFacing.SOUTH.getHorizontalIndex() : facingDirection.getHorizontalIndex());
        buffer.writeByte(chartSize().ordinal());
        buffer.writeLong(hangingPosition.toLong());
    }

    @Override public void readSpawnData(ByteBuf buffer) {
        var facing = EnumFacing.byHorizontalIndex(buffer.readByte());
        var size = ScoringChartSize.byOrdinal(buffer.readByte());
        hangingPosition = BlockPos.fromLong(buffer.readLong());
        dataManager.set(DATA_SIZE, size.ordinal());
        updateFacingWithBoundingBox(facing);
    }

    @Override public void onBroken(@Nullable Entity breaker) {
        if (!world.getGameRules().getBoolean("doEntityDrops")) return;
        playSound(SoundEvents.ENTITY_PAINTING_BREAK, 1.0F, 1.0F);
        if (breaker instanceof EntityPlayer player && player.capabilities.isCreativeMode) return;
        entityDropItem(itemStack(), 0.0F);
    }

    @Override public void playPlaceSound() {
        playSound(SoundEvents.ENTITY_PAINTING_PLACE, 1.0F, 1.0F);
    }

    @Override public ItemStack getPickedResult(RayTraceResult target) {
        return itemStack();
    }

    @Override public boolean processInitialInteract(EntityPlayer player, EnumHand hand) {
        if (world.isRemote) openClientScreen();
        return true;
    }

    private ItemStack itemStack() {
        var stack = new ItemStack(MchjongLegacy.SCORING_CHART);
        ScoringChartItem.setSize(stack, chartSize());
        return stack;
    }
}
