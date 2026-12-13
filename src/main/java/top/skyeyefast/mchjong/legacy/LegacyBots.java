package top.skyeyefast.mchjong.legacy;

import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.TableSession;

/** One server-wide discovery loop, with separate decision queues for each table incarnation. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class LegacyBots {
    private RiichiSession owner;
    private BotServiceClient client;

    static void start() { BotServiceClient.load(Loader.instance().getConfigDir().toPath()); }

    static void reload() {
        BotAdvice.stop();
        BotServiceClient.reload();
    }

    static void stop() {
        BotAdvice.stop();
        BotServiceClient.stop();
    }

    @SubscribeEvent public static void discover(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) BotServiceClient.tick();
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!event.player.world.isRemote) BotAdvice.cancel(event.player.getUniqueID());
    }

    void prepare(TableSession session) {
        var riichi = session instanceof RiichiSession r ? r : null;
        if (owner != riichi) {
            owner = riichi;
            client = owner == null ? null : new BotServiceClient();
        }
        if (owner != null) owner.configureExternalBots(BotServiceClient.availableBots());
    }

    void tick(TableSession session) {
        if (owner != null && owner == session) client.tick(owner);
    }

    BotServiceState state(TableSession session) {
        return owner != null && owner == session ? client.state(owner) : null;
    }
}
