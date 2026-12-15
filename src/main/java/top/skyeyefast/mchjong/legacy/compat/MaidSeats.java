package top.skyeyefast.mchjong.legacy.compat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.legacy.SeatEntity;
import top.skyeyefast.mchjong.legacy.TableEntity;
import top.skyeyefast.mchjong.legacy.TableSeats;

public final class MaidSeats {
    private static final ResourceLocation MAID = new ResourceLocation("touhou_little_maid", "entity.passive.maid");

    private MaidSeats() {}

    public static boolean present(Entity entity, BlockPos pos) {
        return entity instanceof EntityTameable maid && maid.isEntityAlive()
            && (maid.isSitting() || maid.getRidingEntity() instanceof SeatEntity)
            && MAID.equals(EntityList.getKey(maid)) && maid.getDistanceSqToCenter(pos) <= 16;
    }

    public static boolean invite(WorldServer world, BlockPos pos, TableSession room, UUID owner) {
        if (!room.canAddCompanion(owner) || room.full()
                || !(world.getTileEntity(pos) instanceof TableEntity table) || table.session() != room) return false;
        var maid = world.getEntitiesWithinAABB(EntityTameable.class, new AxisAlignedBB(pos).grow(4),
                entity -> present(entity, pos) && !entity.isRiding() && owner.equals(entity.getOwnerId())
                    && room.canAddCompanion(owner, entity.getUniqueID()))
            .stream().min(Comparator.comparingDouble(entity -> entity.getDistanceSqToCenter(pos))).orElse(null);
        if (maid == null) return false;
        for (int seat = 0; seat < room.capacity(); seat++)
            if (TableSeats.available(table, seat)) return TableSeats.joinCompanion(maid, table, seat);
        return false;
    }

    /** Operator-only fixture. If a spawn or mount is refused, keep none of the new companions. */
    public static boolean spawn(WorldServer world, BlockPos pos, TableSession room, EntityPlayerMP owner, List<Integer> seats) {
        if (room == null || !room.canAddCompanion(owner.getUniqueID()) || owner.world != world || !owner.isEntityAlive()
                || owner.isSpectator() || seats.isEmpty() || new HashSet<>(seats).size() != seats.size()
                || !world.isBlockLoaded(pos) || !(world.getTileEntity(pos) instanceof TableEntity table)
                || table.session() != room || seats.stream().anyMatch(i -> !TableSeats.available(table, i))) return false;
        var created = new ArrayList<EntityTameable>();
        boolean complete = false;
        try {
            for (int seat : seats) {
                var target = TableSeats.stool(pos, seat);
                if (!world.isAreaLoaded(target, 1) || !world.getWorldBorder().contains(target)
                        || !(EntityList.createEntityByIDFromName(MAID, world) instanceof EntityTameable maid)) return false;
                created.add(maid);
                double height = TableSeats.physical(table) ? .625 : 0;
                maid.setLocationAndAngles(target.getX() + .5, target.getY() + height, target.getZ() + .5, 180 - seat * 90, 0);
                if (!world.getCollisionBoxes(maid, maid.getEntityBoundingBox()).isEmpty()
                        || world.containsAnyLiquid(maid.getEntityBoundingBox())) return false;
                maid.onInitialSpawn(world.getDifficultyForLocation(target), null);
                maid.setTamed(true);
                maid.setOwnerId(owner.getUniqueID());
                maid.setSitting(true);
                maid.enablePersistence();
                maid.addTag("mchjong_debug_maid");
                if (!world.spawnEntity(maid) || !TableSeats.joinCompanion(maid, table, seat)) return false;
            }
            complete = true;
            return true;
        } finally {
            if (!complete) for (var maid : created) {
                if (room.entityBot(maid.getUniqueID())) room.leaveEntityBot(maid.getUniqueID());
                if (maid.getRidingEntity() instanceof SeatEntity mount) {
                    maid.dismountRidingEntity();
                    mount.setDead();
                }
                maid.setDead();
            }
        }
    }
}
