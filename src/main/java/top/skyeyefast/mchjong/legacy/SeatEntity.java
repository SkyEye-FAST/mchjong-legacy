package top.skyeyefast.mchjong.legacy;

import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** An invisible vehicle supplies the seated pose. Only the table position and physical side are public. */
public final class SeatEntity extends Entity {
    private static final DataParameter<BlockPos> TABLE = EntityDataManager.createKey(SeatEntity.class, DataSerializers.BLOCK_POS);
    private static final DataParameter<Integer> SEAT = EntityDataManager.createKey(SeatEntity.class, DataSerializers.VARINT);
    private UUID rider;
    boolean autoSeat = true;

    public SeatEntity(World world) {
        super(world);
        noClip = true;
        setSize(.01f, .01f);
        setNoGravity(true);
        setEntityInvulnerable(true);
    }

    @Override protected void entityInit() {
        dataManager.register(TABLE, BlockPos.ORIGIN);
        dataManager.register(SEAT, 0);
    }

    static SeatEntity mount(EntityLivingBase rider, TableEntity table, int seat) {
        SeatEntity mount = new SeatEntity(table.getWorld());
        mount.rider = rider.getUniqueID();
        mount.position(table.getPos(), seat, rider);
        if (!mount.world.spawnEntity(mount) || !rider.startRiding(mount, true)) {
            mount.setDead();
            return null;
        }
        mount.faceTable(rider);
        mount.updatePassenger(rider);
        return mount;
    }

    void position(BlockPos table, int index, EntityLivingBase passenger) {
        dataManager.set(TABLE, table.toImmutable());
        dataManager.set(SEAT, index);
        BlockPos stool = TableSeats.stool(table, index);
        setLocationAndAngles(stool.getX() + .5, stool.getY() + StoolBlock.HEIGHT, stool.getZ() + .5, TableSeats.yaw(index), 0);
        if (passenger.getRidingEntity() == this) {
            faceTable(passenger);
            updatePassenger(passenger);
        }
    }

    BlockPos tablePos() { return dataManager.get(TABLE); }
    int seat() { return dataManager.get(SEAT); }

    boolean hasRider(Entity passenger) {
        return passenger.getRidingEntity() == this && isPassenger(passenger)
            && passenger.getUniqueID().equals(rider) && passenger.isEntityAlive()
            && !(passenger instanceof EntityPlayer player && player.isSpectator());
    }

    @Override protected boolean canFitPassenger(Entity passenger) {
        return !isBeingRidden() && passenger.getUniqueID().equals(rider);
    }

    private void faceTable(EntityLivingBase passenger) {
        passenger.rotationYaw = passenger.rotationYawHead = passenger.renderYawOffset = TableSeats.yaw(seat());
        passenger.rotationPitch = passenger instanceof EntityPlayer ? 30 : 0;
    }

    @Override public void updatePassenger(Entity passenger) {
        if (!isPassenger(passenger)) return;
        passenger.setPosition(posX, posY - (passenger instanceof EntityPlayer ? .65 : .15), posZ);
        if (passenger instanceof EntityLivingBase companion && !(passenger instanceof EntityPlayer)) faceTable(companion);
    }

    @Override public void onUpdate() {
        super.onUpdate();
        if (world.isRemote || isDead) return;
        if (!world.isBlockLoaded(tablePos()) || !(world.getTileEntity(tablePos()) instanceof TableEntity table)
                || table.session() == null || rider == null || table.session().seatOf(rider) != seat()) {
            retire();
            return;
        }
        var stool = TableSeats.stool(tablePos(), seat());
        boolean placed = TableSeats.placed(table, seat());
        if (placed && isBeingRidden() && hasRider(getPassengers().getFirst())
                && getDistanceSqToCenter(stool) < .25) return;
        retire();
        var player = world.getPlayerEntityByUUID(rider);
        if (player != null && !TableSeats.mounted(player, table)) {
            boolean voluntary = placed && player.isEntityAlive() && !player.isSpectator();
            table.stoodUp(rider, voluntary);
            if (player.isEntityAlive() && !player.isRiding() && player.getDistanceSqToCenter(stool) < 4)
                dismountSafely(player, stool);
        }
    }

    // Prefer the outside of the stool, not the adjacent side hidden by the table mesh.
    private void dismountSafely(EntityPlayer player, BlockPos stool) {
        var side = TableSeats.side(seat());
        var outside = stool.offset(side);
        for (var target : new BlockPos[]{outside, outside.up(), outside.offset(side.rotateY()), outside.offset(side.rotateYCCW())}) {
            if (!world.isAreaLoaded(target, 1) || !world.getWorldBorder().contains(target)
                    || !world.getBlockState(target.down()).isSideSolid(world, target.down(), EnumFacing.UP)) continue;
            var box = player.getEntityBoundingBox().offset(target.getX() + .5 - player.posX,
                target.getY() - player.posY, target.getZ() + .5 - player.posZ);
            if (!world.getCollisionBoxes(player, box).isEmpty() || world.containsAnyLiquid(box)
                    || !world.checkNoEntityCollision(box, player)) continue;
            player.setPositionAndUpdate(target.getX() + .5, target.getY(), target.getZ() + .5);
            return;
        }
    }

    void retire() {
        removePassengers();
        setDead();
    }

    @Override protected void readEntityFromNBT(NBTTagCompound tag) {
        dataManager.set(TABLE, BlockPos.fromLong(tag.getLong("table")));
        dataManager.set(SEAT, Math.clamp(tag.getInteger("seat"), 0, 3));
        rider = tag.hasUniqueId("rider") ? tag.getUniqueId("rider") : null;
        autoSeat = !tag.hasKey("manualSeat") || !tag.getBoolean("manualSeat");
    }

    @Override protected void writeEntityToNBT(NBTTagCompound tag) {
        tag.setLong("table", tablePos().toLong());
        tag.setInteger("seat", seat());
        if (rider != null) tag.setUniqueId("rider", rider);
        if (!autoSeat) tag.setBoolean("manualSeat", true);
    }
}
