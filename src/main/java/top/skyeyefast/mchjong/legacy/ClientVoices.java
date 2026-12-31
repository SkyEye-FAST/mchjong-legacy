package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import org.apache.logging.log4j.LogManager;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;

/** Automatically downloads server presets on join with content-hash caching; local files are never uploaded. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class ClientVoices {
    private static final PresetDownloads downloads = new PresetDownloads();
    private static final Map<String, String> stickAppearances = new HashMap<>();
    private static NetHandlerPlayClient connection;
    private static PresetNetwork.Notice manifest;
    private static String voice = VoicePresets.DEFAULT, stick = VoicePresets.DEFAULT;
    private static boolean sentStickChoice;

    private ClientVoices() {}

    static void receiveStickAppearance(MessageContext context, String name, String preset) {
        var source = context.getClientHandler();
        var mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
            if (source != mc.getConnection()) return;
            if (VoicePresets.DEFAULT.equals(preset)) stickAppearances.remove(name);
            else if (stickAppearances.size() < 4096 || stickAppearances.containsKey(name)) stickAppearances.put(name, preset);
            ClientPresets.refresh();
        });
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getMinecraft();
        var live = mc.getConnection();
        if (live != null && mc.player != null && (!sentStickChoice || live != connection)) {
            if (live != connection) {
                reset();
                connection = live;
                var settings = new TableSettings();
                voice = settings.voicePreset;
                stick = settings.stickPreset;
            }
            sentStickChoice = true;
            TableNetwork.sendStickChoice(stick);
        }
    }

    static void receive(MessageContext context, IMessage message) {
        var source = context.getClientHandler();
        var mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
            if (source != mc.getConnection()) return;
            if (source != connection) {
                reset();
                connection = source;
                var settings = new TableSettings();
                voice = settings.voicePreset;
                stick = settings.stickPreset;
            }
            if (message instanceof PresetNetwork.Notice notice) {
                if (notice.player != null) {
                    downloads.choice(notice);
                    if (notice.generation.equals(downloads.installed(Kind.STICK))) ClientPresets.refresh();
                    return;
                }
                if (notice.kind == Kind.VOICE) {
                    if (manifest != null && notice.generation.equals(manifest.generation)) return;
                    clear();
                    manifest = notice;
                    PresetNetwork.send(new PresetNetwork.Request(manifest.generation, "+"));
                    if (notice.size > 0) offer(notice);
                } else if (manifest != null) offer(notice);
            } else if (message instanceof PresetNetwork.Part part) receive(part);
        });
    }

    private static void offer(PresetNetwork.Notice notice) {
        if (!downloads.offer(notice)) return;
        var mc = Minecraft.getMinecraft();
        var conn = connection;
        var currentManifest = manifest;
        var cacheDir = PresetCache.directory(mc.gameDir.toPath());
        CompletableFuture.supplyAsync(() -> PresetCache.load(cacheDir, notice.kind, notice.hash, notice.size))
            .whenComplete((loaded, failure) -> mc.addScheduledTask(() -> {
                if (connection != conn || manifest != currentManifest || conn != mc.getConnection()) return;
                if (failure == null && loaded != null) {
                    if (downloads.installCached(notice, loaded)) {
                        ClientPresets.remote(notice.kind, loaded);
                        PresetNetwork.send(new PresetNetwork.Request(notice.generation, "="));
                        if (notice.kind == Kind.VOICE) select(voice);
                        else if (notice.kind == Kind.STICK) selectStick(stick);
                    }
                    return;
                }
                if (downloads.needsTransfer(notice))
                    PresetNetwork.send(new PresetNetwork.Request(notice.generation, null));
            }));
    }

    private static void receive(PresetNetwork.Part part) {
        VoiceTransfer transfer;
        try { transfer = downloads.accept(part); }
        catch (IOException failure) {
            LogManager.getLogger(MchjongLegacy.ID).warn("Discarding malformed preset transfer", failure);
            return;
        }
        if (transfer == null) return;
        var mc = Minecraft.getMinecraft();
        var conn = connection;
        var currentManifest = manifest;
        var cacheDir = PresetCache.directory(mc.gameDir.toPath());
        CompletableFuture.supplyAsync(() -> {
            try {
                var finished = transfer.finishWithBytes();
                try { PresetCache.save(cacheDir, transfer.notice.kind, transfer.notice.hash, finished.raw()); }
                catch (IOException cacheFailure) {
                    LogManager.getLogger(MchjongLegacy.ID).warn("Cannot cache server preset bundle", cacheFailure);
                }
                return finished.files();
            } catch (IOException failure) {
                throw new CompletionException(failure);
            }
        }).whenComplete((loaded, failure) -> mc.addScheduledTask(() -> {
            if (connection != conn || manifest != currentManifest || conn != mc.getConnection()) return;
            if (failure != null) {
                LogManager.getLogger(MchjongLegacy.ID).warn("Cannot install shared presets", failure);
                return;
            }
            if (!downloads.install(transfer, loaded)) return;
            Kind kind = transfer.notice.kind;
            ClientPresets.remote(kind, loaded);
            if (kind == Kind.VOICE) select(voice);
            else if (kind == Kind.STICK) selectStick(stick);
        }));
    }

    static void select(String id) {
        voice = id;
        publish(Kind.VOICE, id);
    }

    static void selectStick(String id) {
        stick = id;
        publish(Kind.STICK, id);
        if (Minecraft.getMinecraft().getConnection() != null) TableNetwork.sendStickChoice(id);
    }

    private static void publish(Kind kind, String id) {
        var generation = downloads.installed(kind);
        if (connection != null && connection == Minecraft.getMinecraft().getConnection() && generation != null)
            PresetNetwork.send(new PresetNetwork.Request(generation,
                ClientPresets.shared(kind, id) ? id : VoicePresets.DEFAULT));
    }

    static String forPlayer(String name) { return forPlayer(Kind.VOICE, name); }

    static String forPlayer(Kind kind, String name) {
        if (kind == Kind.STICK) {
            String chosen = stickAppearances.get(name);
            if (chosen != null && (ClientPresets.isBuiltinStick(chosen) || ClientPresets.shared(Kind.STICK, chosen)))
                return chosen;
        }
        String id = downloads.forPlayer(kind, name);
        return id != null && ClientPresets.shared(kind, id) ? id : VoicePresets.DEFAULT;
    }

    @SubscribeEvent public static void disconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        var manager = event.getManager();
        Minecraft.getMinecraft().addScheduledTask(() -> {
            if (connection != null && connection.getNetworkManager() == manager) reset();
        });
    }

    private static void clear() {
        downloads.clear();
        ClientPresets.clearRemote();
    }

    private static void reset() {
        clear();
        stickAppearances.clear();
        sentStickChoice = false;
        connection = null;
        manifest = null;
        voice = stick = VoicePresets.DEFAULT;
    }
}
