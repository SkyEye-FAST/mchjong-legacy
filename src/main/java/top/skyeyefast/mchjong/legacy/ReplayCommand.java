package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.replay.ReplayStore;
import top.skyeyefast.mchjong.stats.PlayerProfiles;

final class ReplayCommand extends CommandBase {
    private static final Logger LOG = LogManager.getLogger("mchjong");
    private final ReplayStore store;
    private final PlayerProfiles profiles;
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final Set<UUID> pending = new HashSet<>();
    private final TableInvitations invitations = new TableInvitations();

    ReplayCommand(MinecraftServer server) {
        var root = server.getWorld(0).getSaveHandler().getWorldDirectory().toPath();
        store = new ReplayStore(root.resolve("data/mchjong/replays"));
        profiles = new PlayerProfiles(root.resolve("data/mchjong/statistics"));
    }

    void close() { reader.shutdown(); }

    boolean archive(ReplayMatch match) {
        try {
            store.save(match);
            reader.execute(() -> {
                try { profiles.record(match); }
                catch (IOException | RuntimeException failure) {
                    LOG.error("Cannot update statistics for {}", match.id(), failure);
                }
            });
        } catch (ReplayStore.Oversized oversized) {
            LOG.warn("Skipping oversized replay {}", match.id());
        } catch (IOException | RuntimeException failure) {
            LOG.error("Cannot archive replay {}", match.id(), failure);
            return false;
        }
        return true;
    }

    @Override public String getName() { return "mchjong"; }

    void profile(EntityPlayerMP player, TableContainer table) {
        UUID id = player.getUniqueID();
        var server = player.getServerWorld().getMinecraftServer();
        String name = player.getName();
        if (!table.inLobby() || !pending.add(id)) return;
        reader.execute(() -> {
            TableNetwork.Profile result = null;
            try { result = new TableNetwork.Profile(table.windowId, profiles.load(id, name, store)); }
            catch (IOException | RuntimeException failure) { LOG.error("Cannot load statistics for {}", id, failure); }
            var response = result;
            server.addScheduledTask(() -> {
                pending.remove(id);
                if (player.openContainer != table || !table.inLobby() || server.getPlayerList().getPlayerByUUID(id) != player) return;
                if (response != null) TableNetwork.sendProfile(player, response);
                else player.sendMessage(new TextComponentTranslation("message.mchjong.replay_unavailable"));
            });
        });
    }
    @Override public String getUsage(ICommandSender sender) {
        return "/mchjong replays [page [newest|oldest all|<variant> all|finished|ongoing [search]]]";
    }
    @Override public int getRequiredPermissionLevel() { return 0; }
    @Override public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
        return sender instanceof EntityPlayerMP;
    }

    @Override public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender,
                                                     String[] args, BlockPos pos) {
        return args.length == 1 ? getListOfStringsMatchingLastWord(args, "replays") : List.of();
    }

    @Override public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        var player = getCommandSenderAsPlayer(sender);
        if (args.length == 2 && Set.of("invite", "accept", "decline").contains(args[0])) {
            invitations.execute(server, player, args[0], args[1]);
            return;
        }
        UUID owner = player.getUniqueID();
        UUID match;
        ReplayMatch.Index query;
        if (args.length == 2 && args[0].equals("replay")) {
            try { match = UUID.fromString(args[1]); }
            catch (IllegalArgumentException invalid) { throw new CommandException("message.mchjong.replay_unavailable"); }
            query = null;
        } else if (args.length >= 1 && args[0].equals("replays")) {
            match = null;
            int page = args.length == 1 ? 0 : parseInt(args[1], 1, 100001) - 1;
            if (args.length <= 2) query = new ReplayMatch.Index(page, "", false, List.of(), false);
            else {
                if (args.length < 5 || !args[2].equals("oldest") && !args[2].equals("newest"))
                    throw new WrongUsageException(getUsage(sender));
                String variant = args[3].equals("all") ? "" : args[3];
                if (!variant.isEmpty() && MahjongVariant.values().stream().noneMatch(v ->
                        v.key().equals(variant) && VariantDefinitions.keepsRecords(v)))
                    throw new WrongUsageException(getUsage(sender));
                try {
                    var completion = ReplayMatch.CompletionFilter.valueOf(args[4].toUpperCase(Locale.ROOT));
                    String search = args.length > 5 ? buildString(args, 5) : "";
                    query = new ReplayMatch.Index(page, search, args[2].equals("oldest"), List.of(), false, variant, completion);
                } catch (IllegalArgumentException invalid) {
                    throw new WrongUsageException(getUsage(sender));
                }
            }
        } else throw new WrongUsageException(getUsage(sender));

        var origin = player.openContainer;
        if (origin instanceof TableContainer table && !table.inLobby())
            throw new CommandException("message.mchjong.replays_in_match");
        if (!pending.add(owner)) throw new CommandException("message.mchjong.replay_busy");
        reader.execute(() -> {
            var response = read(owner, match, query);
            server.addScheduledTask(() -> {
                pending.remove(owner);
                if (server.getPlayerList().getPlayerByUUID(owner) != player || player.openContainer != origin) return;
                if (origin instanceof TableContainer table) {
                    if (!table.inLobby()) return;
                    if (response != null) response.window = table.windowId;
                } else if (origin != player.inventoryContainer) return;
                if (response == null) player.sendMessage(new TextComponentTranslation("message.mchjong.replay_unavailable"));
                else TableNetwork.sendReplay(player, response);
            });
        });
    }

    private TableNetwork.Replay read(UUID owner, UUID id, ReplayMatch.Index query) {
        try {
            var packet = new TableNetwork.Replay();
            packet.index = id == null;
            packet.json = ReplayCodec.encode(id == null ? store.list(owner, query.page(), query.search(),
                query.oldestFirst(), query.variant(), query.completion()) : store.load(owner, id));
            return packet;
        } catch (IOException | RuntimeException failure) {
            LOG.debug("Cannot read replay {} for {}", id, owner, failure);
            return null;
        }
    }
}
