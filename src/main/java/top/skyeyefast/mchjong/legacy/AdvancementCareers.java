package top.skyeyefast.mchjong.legacy;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.storage.WorldSavedData;
import top.skyeyefast.mchjong.engine.AdvancementFacts.Event;
import top.skyeyefast.mchjong.engine.AdvancementFacts.Stage;

/** Only certified facts count. Replay/profile totals may also contain open-hand or debug games. */
public final class AdvancementCareers extends WorldSavedData {
    private static final String NAME = "mchjong_advancement_careers";
    private NBTTagCompound players = new NBTTagCompound();

    // Public for MapStorage's reflective loader.
    public AdvancementCareers(String name) { super(name); }

    static AdvancementCareers get(MinecraftServer server) {
        var storage = server.getWorld(0).getMapStorage();
        if (storage == null) return new AdvancementCareers(NAME);
        var careers = (AdvancementCareers) storage.getOrLoadData(AdvancementCareers.class, NAME);
        if (careers == null) {
            careers = new AdvancementCareers(NAME);
            storage.setData(NAME, careers);
        }
        return careers;
    }

    @Override public void readFromNBT(NBTTagCompound tag) { players = tag.copy(); }

    @Override public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        tag.merge(players);
        return tag;
    }

    Set<String> record(Event event, boolean offline) {
        var facts = new HashSet<>(event.facts());
        if (!event.won() && event.stage() != Stage.MATCH && (!offline || facts.isEmpty())) return facts;
        String id = event.player().toString();
        var stats = players.getCompoundTag(id);
        if (event.won()) {
            if (increment(stats, "wins") >= 100) facts.add("basics/wins_100");
        } else if (event.stage() == Stage.MATCH) {
            int matches = increment(stats, "matches");
            int firsts = event.first() ? increment(stats, "firsts") : stats.getInteger("firsts");
            int streak = event.first() ? increment(stats, "streak") : 0;
            if (!event.first()) stats.setInteger("streak", 0);
            if (matches >= 10) facts.add("basics/matches_10");
            if (matches >= 50) facts.add("basics/matches_50");
            if (firsts >= 25) facts.add("basics/first_places_25");
            if (streak >= 3) facts.add("tales/win_streak_3");
        }
        if (offline && !facts.isEmpty()) {
            var pending = stats.getCompoundTag("pending");
            var list = pending.getTagList(event.stage().name(), 8);
            for (int i = 0; i < list.tagCount(); i++) facts.remove(list.getStringTagAt(i));
            for (String fact : facts) list.appendTag(new NBTTagString(fact));
            pending.setTag(event.stage().name(), list);
            stats.setTag("pending", pending);
        }
        players.setTag(id, stats);
        markDirty();
        return offline ? Set.of() : facts;
    }

    /** Consume before invoking reward commands. Reconnecting must never count the same result twice. */
    Map<Stage, Set<String>> takePending(UUID player) {
        var stats = players.getCompoundTag(player.toString());
        if (!stats.hasKey("pending", 10)) return Map.of();
        var pending = stats.getCompoundTag("pending");
        stats.removeTag("pending");
        markDirty();
        var batches = new EnumMap<Stage, Set<String>>(Stage.class);
        for (Stage stage : Stage.values()) {
            var list = pending.getTagList(stage.name(), 8);
            if (list.tagCount() == 0) continue;
            var facts = new HashSet<String>();
            for (int i = 0; i < list.tagCount(); i++) facts.add(list.getStringTagAt(i));
            batches.put(stage, facts);
        }
        return batches;
    }

    private static int increment(NBTTagCompound stats, String key) {
        int count = stats.getInteger(key);
        if (count < Integer.MAX_VALUE) stats.setInteger(key, ++count);
        return count;
    }
}
