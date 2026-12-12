package top.skyeyefast.mchjong.legacy.compat;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import top.skyeyefast.mchjong.engine.TableSession;

public final class MaidSeats {
    private static final ResourceLocation MAID = new ResourceLocation("touhou_little_maid", "entity.passive.maid");

    private MaidSeats() {}

    public static boolean present(Entity entity, BlockPos pos) {
        return entity instanceof EntityTameable maid && maid.isEntityAlive() && maid.isSitting()
            && MAID.equals(EntityList.getKey(maid)) && maid.getDistanceSqToCenter(pos) <= 16;
    }

    public static boolean invite(WorldServer world, BlockPos pos, TableSession room, UUID owner) {
        if (!room.canAddCompanion(owner) || room.full()) return false;
        int seat = 0;
        while (room.occupied(seat)) seat++;
        var maid = world.getEntitiesWithinAABB(EntityTameable.class, new AxisAlignedBB(pos).grow(4),
                entity -> present(entity, pos) && owner.equals(entity.getOwnerId()) && room.seatOf(entity.getUniqueID()) < 0)
            .stream().min(Comparator.comparingDouble(entity -> entity.getDistanceSqToCenter(pos))).orElse(null);
        return maid != null && room.joinEntityBot(owner, maid.getUniqueID(), maid.getName(), seat);
    }
}
