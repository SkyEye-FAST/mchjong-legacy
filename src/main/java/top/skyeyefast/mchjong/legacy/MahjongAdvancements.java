package top.skyeyefast.mchjong.legacy;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.ICriterionInstance;
import net.minecraft.advancements.ICriterionTrigger;
import net.minecraft.advancements.PlayerAdvancements;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.JsonUtils;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import top.skyeyefast.mchjong.engine.AdvancementFacts;
import top.skyeyefast.mchjong.engine.TableSession;

/** Adapts certified engine events and server-side supply actions to 1.12 criteria. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class MahjongAdvancements {
    private static final Logger LOGGER = LogManager.getLogger(MchjongLegacy.ID);
    private static final FactTrigger SUPPLY = new FactTrigger("supply_action");
    private static final FactTrigger HAND = new FactTrigger("hand_settled");
    private static final FactTrigger MATCH = new FactTrigger("match_completed");
    private static final Map<MinecraftServer, List<AdvancementFacts.Event>> QUEUED = new WeakHashMap<>();

    private MahjongAdvancements() {}

    @SubscribeEvent
    public static void register(RegistryEvent.Register<Item> event) {
        CriteriaTriggers.register(SUPPLY);
        CriteriaTriggers.register(HAND);
        CriteriaTriggers.register(MATCH);
    }

    static void supply(EntityPlayer player, String fact) {
        if (player instanceof EntityPlayerMP server) SUPPLY.fire(server, Set.of(fact));
    }

    // Recipe-crafted criteria are not available in 1.12. The matrix still holds the inputs here.
    @SubscribeEvent
    public static void crafted(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.player instanceof EntityPlayerMP) || event.crafting.getItem() != Equipment.TILE
                || Equipment.red(event.crafting)) return;
        boolean undo = false, red = false;
        for (int i = 0; i < event.craftMatrix.getSizeInventory(); i++) {
            var input = event.craftMatrix.getStackInSlot(i);
            if (input.isEmpty()) continue;
            if (!undo && input.getItem() == Equipment.UNDO) undo = true;
            else if (!red && input.getItem() == Equipment.TILE && Equipment.red(input)) red = true;
            else return;
        }
        if (undo && red) supply(event.player, "basics/undo_red");
    }

    static void observe(WorldServer world, TableSession session) {
        var server = world.getMinecraftServer();
        AdvancementFacts.observe(session, event -> QUEUED.computeIfAbsent(server, ignored -> new ArrayList<>()).add(event),
            failure -> LOGGER.error("Cannot evaluate mahjong advancements for a settled hand", failure));
    }

    // addScheduledTask may run inline. Rewards can run commands, so finish the table action first.
    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || QUEUED.isEmpty()) return;
        var server = FMLCommonHandler.instance().getMinecraftServerInstance();
        var batch = QUEUED.remove(server);
        if (batch == null) return;
        for (var fact : batch) {
            try {
                var player = server.getPlayerList().getPlayerByUUID(fact.player());
                var facts = AdvancementCareers.get(server).record(fact, player == null);
                if (player != null && !facts.isEmpty()) trigger(fact.stage()).fire(player, facts);
            } catch (RuntimeException failure) {
                LOGGER.error("Cannot award mahjong advancement", failure);
            }
        }
    }

    @SubscribeEvent
    public static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP player) {
            AdvancementCareers.get(player.getServerWorld().getMinecraftServer()).takePending(player.getUniqueID())
                .forEach((stage, facts) -> trigger(stage).fire(player, facts));
        }
    }

    private static FactTrigger trigger(AdvancementFacts.Stage stage) {
        return switch (stage) {
            case START -> SUPPLY;
            case HAND -> HAND;
            case MATCH -> MATCH;
        };
    }

    private record Fact(ResourceLocation id, String event) implements ICriterionInstance {
        @Override public ResourceLocation getId() { return id; }
    }

    private static final class FactTrigger implements ICriterionTrigger<Fact> {
        private final ResourceLocation id;
        private final Map<PlayerAdvancements, Set<Listener<Fact>>> listeners = new HashMap<>();

        FactTrigger(String path) { id = new ResourceLocation(MchjongLegacy.ID, path); }

        @Override public ResourceLocation getId() { return id; }

        @Override public Fact deserializeInstance(JsonObject conditions, JsonDeserializationContext context) {
            return new Fact(id, JsonUtils.getString(conditions, "event"));
        }

        @Override public void addListener(PlayerAdvancements player, Listener<Fact> listener) {
            listeners.computeIfAbsent(player, ignored -> new HashSet<>()).add(listener);
        }

        @Override public void removeListener(PlayerAdvancements player, Listener<Fact> listener) {
            var active = listeners.get(player);
            if (active != null && active.remove(listener) && active.isEmpty()) listeners.remove(player);
        }

        @Override public void removeAllListeners(PlayerAdvancements player) { listeners.remove(player); }

        void fire(EntityPlayerMP player, Set<String> facts) {
            var progress = player.getAdvancements();
            var active = listeners.get(progress);
            if (active == null) return;
            // Granting a criterion unregisters it, and can also unregister its alternatives.
            for (var listener : List.copyOf(active)) {
                if (facts.contains(listener.getCriterionInstance().event())) listener.grantCriterion(progress);
            }
        }
    }
}
