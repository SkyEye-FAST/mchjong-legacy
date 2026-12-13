package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

final class TableSeatsTest {
    @Test void physicalSidesAgreeWithViewOrientation() {
        var center = new BlockPos(-17, 80, 15);
        var expected = new BlockPos[]{center.south(2), center.east(2), center.north(2), center.west(2)};
        for (int seat = 0; seat < 4; seat++) {
            var stool = TableSeats.stool(center, seat);
            assertEquals(expected[seat], stool);
            assertEquals(center, TableSeats.center(stool, seat));
            var relative = TableGeometry.orient(0, 0, TableGeometry.STOOL_DISTANCE, seat);
            assertEquals(stool, center.add(relative.x, 0, relative.z));
            assertEquals(seat, TableSeats.nearest(relative.x, relative.z));
            assertEquals(180 - 90 * seat, TableSeats.yaw(seat));
        }
        assertEquals(0, TableSeats.nearest(0, 0));
        assertEquals(2, TableSeats.nearest(1, -1));
    }

    @Test void onlyUniqueCorrectMountsGrantPrivateViews() {
        var room = VariantDefinitions.createDefaultSession(UUID.randomUUID(), 42);
        var host = UUID.randomUUID();
        var guest = UUID.randomUUID();
        assertTrue(room.join(host, "Host", 0));
        assertTrue(room.join(guest, "Guest", 1));
        room.synchronizeSeats(Map.of(host, 0, guest, 0), Set.of(host, guest));
        assertEquals(-1, room.viewerSeat(host));
        assertEquals(-1, room.viewerSeat(guest));
        room.synchronizeSeats(Map.of(host, 0), Set.of(host));
        assertEquals(0, room.viewerSeat(host));
        assertEquals(-1, room.viewerSeat(guest));
        room.synchronizeSeats(Map.of(host, 0, guest, 1), Set.of(host, guest));
        assertEquals(1, room.viewerSeat(guest));
    }
}
