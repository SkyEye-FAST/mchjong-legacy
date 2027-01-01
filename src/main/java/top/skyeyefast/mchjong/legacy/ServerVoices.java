package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import top.skyeyefast.mchjong.config.PresetArchives;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.config.PresetDirectory;

/** A voice-compatible discovery notice precedes opt-in access to the other preset families. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class ServerVoices {
    static final Set<String> BUILTIN_STICKS = Set.of("mchjong:end_rod", "mchjong:ivory", "mchjong:red_lacquer", "mchjong:black_lacquer", "mchjong:jade");
    private record Transfer(UUID player, Family family, int part) {}
    private static final Set<UUID> discover = new HashSet<>();
    private static final ArrayDeque<Transfer> queue = new ArrayDeque<>();
    private static final Map<String, String> stickAppearances = new HashMap<>();
    private static Map<Kind, Family> families = Map.of();
    private static MinecraftServer server;
    private static ExecutorService executor;
    private static Future<Map<Kind, Family>> pending;
    private static Scanner scanner;
    private static int ticks;

    private ServerVoices() {}

    static void start(MinecraftServer instance) {
        stop();
        server = instance;
        executor = Executors.newSingleThreadExecutor(runnable -> {
            var thread = new Thread(runnable, "MChjong server presets");
            thread.setDaemon(true);
            return thread;
        });
        scanner = new Scanner(Loader.instance().getConfigDir().toPath().resolve("mchjong/server-presets"));
        pending = executor.submit(scanner::poll);
    }

    static void stop() {
        if (pending != null) pending.cancel(true);
        if (executor != null) executor.shutdownNow();
        pending = null;
        executor = null;
        scanner = null;
        server = null;
        ticks = 0;
        queue.clear();
        discover.clear();
        stickAppearances.clear();
        families = Map.of();
    }

    static String publicStick(String requested) {
        if (requested == null || requested.isEmpty()) return VoicePresets.DEFAULT;
        if (BUILTIN_STICKS.contains(requested)) return requested;
        var stickFamily = families.get(Kind.STICK);
        return stickFamily != null && stickFamily.publicIds.contains(requested) ? requested : VoicePresets.DEFAULT;
    }

    static void chooseStick(EntityPlayerMP player, String requested) {
        if (server == null) return;
        String publicId = publicStick(requested);
        String name = player.getGameProfile().getName();
        String prior = VoicePresets.DEFAULT.equals(publicId) ? stickAppearances.remove(name) : stickAppearances.put(name, publicId);
        if (publicId.equals(prior == null ? VoicePresets.DEFAULT : prior)) return;
        for (var target : server.getPlayerList().getPlayers()) {
            TableNetwork.sendStickAppearance(target, name, publicId);
        }
    }

    private static final class Family {
        final PresetNetwork.Notice notice;
        final byte[] bundle;
        final Set<String> publicIds;
        final Set<UUID> subscribers = new HashSet<>();
        final Map<UUID, Integer> cooldown = new HashMap<>();
        final Map<String, String> choices = new HashMap<>(), changes = new HashMap<>();

        Family(Kind kind, PresetArchives.Collection files) throws IOException {
            publicIds = switch (kind) {
                case STICK -> ids(files.sticks());
                case VOICE -> ids(files.voices());
                default -> Set.of();
            };
            bundle = PresetFiles.bytes(files) == 0 ? new byte[0] : PresetArchives.bundle(files, kind);
            notice = new PresetNetwork.Notice(kind, bundle);
        }

        private static Set<String> ids(Map<?, ?> map) {
            return map.keySet().stream().map(Object::toString).collect(Collectors.toUnmodifiableSet());
        }

        void publish(String name, String preset) {
            String prior = VoicePresets.DEFAULT.equals(preset) ? choices.remove(name) : choices.put(name, preset);
            if (preset.equals(prior == null ? VoicePresets.DEFAULT : prior)) return;
            var message = new PresetNetwork.Notice(notice.generation, name, preset);
            for (var id : subscribers) {
                var player = server.getPlayerList().getPlayerByUUID(id);
                if (player != null) PresetNetwork.send(player, message);
            }
        }
    }

    private static final class Scanner {
        private final Path root;
        private PresetDirectory monitor;
        private int retryDelay, retryWait;
        Scanner(Path root) { this.root = root; }

        Map<Kind, Family> poll() throws IOException {
            boolean changed = monitor == null;
            if (changed) monitor = new PresetDirectory(root);
            else changed = monitor.changed();
            if (!changed && (retryWait == 0 || --retryWait > 0)) return null;
            monitor.markApplied();
            retryWait = 0;
            try {
                return load();
            } catch (IOException | RuntimeException failure) {
                // Another program may still hold an archive. Only the first failure is logged.
                retryDelay = retryWait = changed ? 1 : Math.min(2 * retryDelay, 60);
                if (changed) throw failure;
                return null;
            }
        }

        private Map<Kind, Family> load() throws IOException {
            var result = new EnumMap<Kind, Family>(Kind.class);
            long zipped = 0, unzipped = 0;
            for (var kind : Kind.values()) {
                var files = PresetFiles.load(root, kind);
                if ((unzipped += PresetFiles.bytes(files)) > PresetNetwork.TOTAL_LIMIT)
                    throw new IOException("Unpacked preset collection is too large");
                var family = new Family(kind, files);
                if ((zipped += family.bundle.length) > PresetNetwork.TOTAL_LIMIT)
                    throw new IOException("Published preset collection is too large");
                result.put(kind, family);
            }
            return result;
        }
    }

    private static void apply(Map<Kind, Family> next) {
        if (next == null || next.entrySet().stream().allMatch(e -> {
            var old = families.get(e.getKey());
            return old == null ? e.getValue().bundle.length == 0 : old.notice.hash.equals(e.getValue().notice.hash);
        })) return;
        families = next;
        discover.clear();
        queue.clear();
        for (var player : server.getPlayerList().getPlayers()) PresetNetwork.send(player, families.get(Kind.VOICE).notice);
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || executor == null) return;
        if (pending != null && pending.isDone()) {
            try { apply(pending.get()); }
            catch (ExecutionException failure) {
                LogManager.getLogger(MchjongLegacy.ID).warn("Cannot load shared presets", failure.getCause());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            pending = null;
        }
        if (++ticks % 20 == 0 && pending == null) pending = executor.submit(scanner::poll);
        if (ticks % 10 == 0) for (var family : families.values()) {
            family.changes.forEach(family::publish);
            family.changes.clear();
        }
        // Round-robin pacing bounds the total amount queued on a server tick.
        for (int n = Math.min(16, queue.size()); n > 0; n--) {
            var transfer = queue.remove();
            var family = transfer.family();
            var player = server.getPlayerList().getPlayerByUUID(transfer.player());
            if (player == null || !family.subscribers.contains(transfer.player())) continue;
            if (transfer.part() == 0) {
                if (ticks < family.cooldown.getOrDefault(transfer.player(), 0)) {
                    queue.add(transfer);
                    continue;
                }
                family.cooldown.put(transfer.player(), ticks + 100);
                family.choices.forEach((name, preset) -> PresetNetwork.send(player,
                    new PresetNetwork.Notice(family.notice.generation, name, preset)));
            }
            int start = transfer.part() * PresetNetwork.CHUNK;
            int end = Math.min(start + PresetNetwork.CHUNK, family.bundle.length);
            PresetNetwork.send(player, new PresetNetwork.Part(family.notice.generation, transfer.part(),
                Arrays.copyOfRange(family.bundle, start, end)));
            if (end < family.bundle.length) queue.add(new Transfer(transfer.player(), family, transfer.part() + 1));
        }
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP player)) return;
        if (families.values().stream().anyMatch(f -> f.bundle.length > 0))
            PresetNetwork.send(player, families.get(Kind.VOICE).notice);
        stickAppearances.forEach((name, preset) -> TableNetwork.sendStickAppearance(player, name, preset));
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.player instanceof EntityPlayerMP player) {
            unsubscribe(player);
            String name = player.getGameProfile().getName();
            if (stickAppearances.remove(name) != null && server != null) {
                for (var target : server.getPlayerList().getPlayers()) {
                    if (target != player) TableNetwork.sendStickAppearance(target, name, VoicePresets.DEFAULT);
                }
            }
            for (var family : families.values()) family.cooldown.remove(player.getUniqueID());
        }
    }

    static void accept(EntityPlayerMP player, PresetNetwork.Request request) {
        UUID id = player.getUniqueID();
        if (server == null || server.getPlayerList().getPlayerByUUID(id) != player) return;
        for (var family : families.values()) {
            if (!family.notice.generation.equals(request.generation)) continue;
            if ("+".equals(request.preset) && family.notice.kind == Kind.VOICE) {
                if (!discover.add(id)) return;
                for (var other : families.values()) if (other != family && other.bundle.length > 0)
                    PresetNetwork.send(player, other.notice);
            } else if ("=".equals(request.preset) && (family.notice.kind == Kind.VOICE || discover.contains(id))) {
                if (family.bundle.length > 0 && family.subscribers.add(id)) {
                    family.choices.forEach((name, preset) -> PresetNetwork.send(player,
                        new PresetNetwork.Notice(family.notice.generation, name, preset)));
                }
            } else if (family.notice.kind == Kind.VOICE || discover.contains(id)) {
                if (request.preset == null && family.bundle.length > 0 && family.subscribers.add(id))
                    queue.add(new Transfer(id, family, 0));
                else if (request.preset != null && family.subscribers.contains(id) && !family.publicIds.isEmpty())
                    family.changes.put(player.getGameProfile().getName(),
                        family.publicIds.contains(request.preset) ? request.preset : VoicePresets.DEFAULT);
            }
            return;
        }
    }

    private static void unsubscribe(EntityPlayerMP player) {
        UUID id = player.getUniqueID();
        discover.remove(id);
        queue.removeIf(transfer -> transfer.player().equals(id));
        for (var family : families.values()) if (family.subscribers.remove(id)) {
            String name = player.getGameProfile().getName();
            family.changes.remove(name);
            family.publish(name, VoicePresets.DEFAULT);
        }
    }
}
