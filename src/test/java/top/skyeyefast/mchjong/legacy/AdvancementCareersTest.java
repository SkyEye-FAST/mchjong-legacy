package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.engine.AdvancementFacts.Event;
import top.skyeyefast.mchjong.engine.AdvancementFacts.Stage;

final class AdvancementCareersTest {
    private static final UUID PLAYER = UUID.randomUUID();

    @Test void offlineFactsSurviveReloadWithoutDoubleCounting() {
        var careers = new AdvancementCareers("test");
        var hand = new Event(Stage.HAND, PLAYER, List.of("tales/root"), true, false);
        var first = new Event(Stage.MATCH, PLAYER, List.of("basics/all_variants/mcr"), false, true);
        for (int i = 0; i < 99; i++) assertTrue(careers.record(hand, true).isEmpty());
        for (int i = 0; i < 3; i++) careers.record(first, true);
        var saved = careers.writeToNBT(new NBTTagCompound());
        var restored = new AdvancementCareers("test");
        restored.readFromNBT(saved);
        assertTrue(restored.takePending(UUID.randomUUID()).isEmpty());
        assertEquals(Map.of(Stage.HAND, Set.of("tales/root"),
            Stage.MATCH, Set.of("basics/all_variants/mcr", "tales/win_streak_3")), restored.takePending(PLAYER));
        assertTrue(restored.takePending(PLAYER).isEmpty());
        assertEquals(99, restored.writeToNBT(new NBTTagCompound()).getCompoundTag(PLAYER.toString()).getInteger("wins"));
        assertTrue(restored.record(hand, false).contains("basics/wins_100"));
        assertTrue(restored.record(new Event(Stage.MATCH, PLAYER, List.of(), false, false), false).isEmpty());
        assertFalse(restored.record(first, false).contains("tales/win_streak_3"));
        for (int matches = 6; matches <= 50; matches++) {
            var facts = restored.record(first, false);
            assertEquals(matches >= 10, facts.contains("basics/matches_10"));
            assertEquals(matches >= 50, facts.contains("basics/matches_50"));
            assertEquals(matches >= 26, facts.contains("basics/first_places_25"));
        }
    }

    @Test void onlyNormalGamesCertifyHumanSeats() {
        assertEquals(List.of(new Event(Stage.START, PLAYER, List.of("basics/table_ready"), false, false)),
            start(room -> {}));
        assertEquals(1, start(room -> assertTrue(room.configureConvenienceHints(PLAYER, room.decision(), true))).size());
        assertTrue(start(room -> assertTrue(room.configureOpenHands(PLAYER, room.decision(), true))).isEmpty());
        assertTrue(start(room -> assertTrue(room.configureHandVisibility(PLAYER, room.decision(),
            PlayerHandVisibility.ALL))).isEmpty());
        assertTrue(start(room -> {
            var debug = new TableDebugSettings();
            debug.seed = 1L;
            room.configureDebug(debug);
        }).isEmpty());
    }

    private static List<Event> start(Consumer<RiichiSession> configure) {
        var room = (RiichiSession) VariantDefinitions.createDefaultSession(UUID.randomUUID(), 42);
        room.configureWorld(WorldPolicy.DEFAULT);
        assertTrue(room.join(PLAYER, "Host", 0));
        room.synchronizeSeats(Map.of(PLAYER, 0));
        assertTrue(room.configureEquipment(false, room.requiredTiles()));
        configure.accept(room);
        assertFalse(CalculatorUse.closedBook(room));
        var facts = new ArrayList<Event>();
        AdvancementFacts.observe(room, facts::add, failure -> { throw failure; });
        act(room, RoomAction.Type.FILL_BOTS);
        act(room, RoomAction.Type.BEGIN_SEATING);
        room.synchronizeSeats(Map.of(PLAYER, room.seatOf(PLAYER)));
        act(room, RoomAction.Type.READY);
        for (int i = 0; i < 200 && room.lobby(); i++) room.tick();
        assertFalse(room.lobby());
        assertEquals(!room.convenienceHints(), CalculatorUse.closedBook(room));
        return facts;
    }

    private static void act(TableSession room, RoomAction.Type type) {
        var actions = room.roomActions(PLAYER);
        var choice = actions.stream().filter(action -> action.type() == type).findFirst().orElseThrow();
        assertTrue(room.actRoom(PLAYER, room.tableId(), room.incarnation(), room.decision(), actions.indexOf(choice)));
    }
}
