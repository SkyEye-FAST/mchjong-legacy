package top.skyeyefast.mchjong.legacy;

import static net.minecraft.command.CommandBase.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.Loader;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.legacy.compat.MaidSeats;

/** Runtime-only, operator-controlled debugging. Never carry switches across integrated server restarts. */
final class TableDebugCommands {
    private static final Map<MinecraftServer, TableDebugSettings> SETTINGS = new WeakHashMap<>();
    private static final List<String> OPERATIONS = List.of("autoplay", "clock", "unattended", "pace", "resultDelay",
        "seed", "status", "seat", "companions", "start", "botmatch", "rig");
    private static final List<String> SEATS = List.of("south", "east", "north", "west", "0", "1", "2", "3");

    private TableDebugCommands() {}

    static TableDebugSettings settings(MinecraftServer server) {
        return SETTINGS.computeIfAbsent(server, _ -> new TableDebugSettings());
    }

    static void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (!sender.canUseCommand(2, "mchjong")) throw new CommandException("commands.generic.permission");
        if (args.length < 2 || !OPERATIONS.contains(args[1]))
            throw new WrongUsageException("/mchjong debug <" + String.join("|", OPERATIONS) + ">");
        var settings = settings(server);
        switch (args[1]) {
            case "status" -> {
                if (args.length != 2 && args.length != 5)
                    throw new WrongUsageException("/mchjong debug status [x y z]");
                if (args.length == 5) {
                    var table = table(sender, args, 2);
                    status(sender, settings);
                    stools(sender, table);
                } else {
                    status(sender, settings);
                    var world = sender.getEntityWorld();
                    var origin = sender.getPositionVector();
                    for (var entry : world.loadedTileEntityList)
                        if (entry instanceof TableEntity table && !table.isInvalid()
                                && table.getPos().distanceSqToCenter(origin.x, origin.y, origin.z) <= 24 * 24
                                && world.isBlockLoaded(table.getPos()) && world.getTileEntity(table.getPos()) == table)
                            stools(sender, table);
                }
                return;
            }
            case "seat" -> {
                if (args.length != 6 && args.length != 7)
                    throw new WrongUsageException("/mchjong debug seat <player> <x> <y> <z> [seat]");
                var table = table(sender, args, 3);
                var player = getPlayer(server, sender, args[2]);
                int seat = table.session() == null ? -1 : table.session().seatOf(player.getUniqueID());
                if (args.length == 7) {
                    int selected = SEATS.indexOf(args[6].toLowerCase(Locale.ROOT));
                    if (selected < 0) throw error("seat_selector");
                    seat = selected % 4;
                }
                if (seat < 0) {
                    for (int i = 0; i < 4; i++) if (TableSeats.available(table, i)) { seat = i; break; }
                    if (seat < 0) throw error("no_free_stool");
                }
                if (!TableSeats.sit(player, table, seat)) throw error("seat_unavailable");
                stools(sender, table);
                return;
            }
            case "companions" -> {
                if (args.length != 6 && args.length != 7)
                    throw new WrongUsageException("/mchjong debug companions <x> <y> <z> <owner> [count]");
                if (!Loader.isModLoaded("touhou_little_maid")) throw error("companion_missing");
                var table = table(sender, args, 2);
                var owner = getPlayer(server, sender, args[5]);
                if (table.session() == null || !TableSeats.isSeated(owner, table)) throw error("companion_owner");
                if (!LegacyWorldSettings.of(server).policy().allowCompanionPlayers()
                        || !table.session().canAddCompanion(owner.getUniqueID())) throw error("companion_room");
                var free = new ArrayList<Integer>();
                for (int i = 0; i < table.session().capacity(); i++) if (TableSeats.available(table, i)) free.add(i);
                int count = args.length == 7 ? parseInt(args[6], 1, 3) : free.size();
                if (count == 0 || count > free.size()) throw error("no_free_stool");
                if (!MaidSeats.spawn((WorldServer) table.getWorld(), table.getPos(), table.session(), owner, free.subList(0, count)))
                    throw error("companion_spawn");
                table.markDirty();
                stools(sender, table);
                return;
            }
            case "start", "botmatch" -> {
                boolean bots = args[1].equals("botmatch");
                if (args.length < (bots ? 6 : 5) || args.length > 7)
                    throw new WrongUsageException("/mchjong debug " + args[1] + " <x> <y> <z> "
                        + (bots ? "<variant>" : "[variant]") + " [preset]");
                var table = table(sender, args, 2);
                var variant = args.length > 5 ? variant(args[5]) : MahjongVariant.RIICHI;
                if (bots && !VariantDefinitions.keepsRecords(variant)) throw error("botmatch_unavailable");
                String preset = args.length > 6 ? args[6].toUpperCase(Locale.ROOT) : null;
                if (preset != null && !VariantDefinitions.debugPresets(variant, !bots).contains(preset))
                    throw error("preset");
                table.startDebugMatch(variant, preset, bots);
                var pos = table.getPos();
                sender.sendMessage(new TextComponentTranslation("message.mchjong.debug_" + args[1],
                    pos.getX(), pos.getY(), pos.getZ()));
                return;
            }
            case "rig" -> {
                if (args.length != 6) throw new WrongUsageException("/mchjong debug rig <x> <y> <z> <scenario>");
                String scenario = args[5].toUpperCase(Locale.ROOT);
                if (!VariantDefinitions.debugRigs().contains(scenario)) throw error("scenario");
                var table = table(sender, args, 2);
                if (!table.queueDebugRig(scenario)) throw error("rig_rules");
                var pos = table.getPos();
                sender.sendMessage(new TextComponentTranslation("message.mchjong.debug_rig",
                    scenario.toLowerCase(Locale.ROOT), pos.getX(), pos.getY(), pos.getZ()));
                return;
            }
            default -> {
                if (args.length != 3) throw new WrongUsageException("/mchjong debug " + args[1] + " <value>");
                switch (args[1]) {
                    case "autoplay" -> settings.autoplay = parseBoolean(args[2]);
                    case "clock" -> settings.clock = parseBoolean(args[2]);
                    case "unattended" -> settings.unattended = parseBoolean(args[2]);
                    case "pace" -> settings.paceMillis = parseInt(args[2], 0, 720_000);
                    case "resultDelay" -> settings.resultDelayMillis = parseInt(args[2], 0, 10_000);
                    case "seed" -> settings.seed = args[2].equals("off") ? null : parseLong(args[2]);
                }
                status(sender, settings);
            }
        }
    }

    private static TableEntity table(ICommandSender sender, String[] args, int index) throws CommandException {
        var pos = parseBlockPos(sender, args, index, false);
        var world = sender.getEntityWorld();
        if (world.isBlockLoaded(pos) && world.getTileEntity(pos) instanceof TableEntity table && !table.isInvalid())
            return table;
        throw new CommandException("message.mchjong.table_unavailable");
    }

    private static MahjongVariant variant(String key) throws CommandException {
        try { return MahjongVariant.valueOf(key.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ignored) { throw error("variant"); }
    }

    private static TextComponentTranslation toggle(boolean enabled) {
        return new TextComponentTranslation(enabled ? "options.on" : "options.off");
    }

    private static void status(ICommandSender sender, TableDebugSettings settings) {
        sender.sendMessage(new TextComponentTranslation("message.mchjong.debug_status",
            toggle(settings.autoplay), settings.paceMillis, settings.resultDelayMillis,
            toggle(settings.clock), toggle(settings.unattended), settings.seed == null ? toggle(false) : settings.seed.toString()));
    }

    private static void stools(ICommandSender sender, TableEntity table) {
        var labels = new TextComponentString("");
        var session = table.session();
        var seats = session == null ? List.<TableParticipant>of() : session.participants();
        for (int seat = 0; seat < 4; seat++) {
            var member = seat < seats.size() ? seats.get(seat) : null;
            labels.appendText("\n").appendSibling(new TextComponentTranslation("message.mchjong.debug_stool",
                new TextComponentTranslation("wind.mchjong." + SEATS.get(seat)), seat,
                session != null && member != null && member.id() != null && (!member.bot() || member.entityBot())
                    && session.viewerSeat(member.id()) == seat ? member.entityBot() ? new TextComponentTranslation(member.name()) : new TextComponentString(member.name())
                    : new TextComponentTranslation("message.mchjong.debug_empty_stool")));
        }
        var pos = table.getPos();
        sender.sendMessage(new TextComponentTranslation("message.mchjong.debug_stools",
            pos.getX(), pos.getY(), pos.getZ(), labels));
    }

    static CommandException error(String key) { return new CommandException("message.mchjong.debug_" + key); }

    static List<String> suggest(MinecraftServer server, String[] args, BlockPos pos) {
        if (args.length == 2) return getListOfStringsMatchingLastWord(args, OPERATIONS);
        if (args.length < 3) return List.of();
        switch (args[1]) {
            case "autoplay", "clock", "unattended" -> {
                if (args.length == 3) return getListOfStringsMatchingLastWord(args, "true", "false");
            }
            case "seed" -> {
                if (args.length == 3) return getListOfStringsMatchingLastWord(args, "off");
            }
            case "seat" -> {
                if (args.length == 3) return getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
                if (args.length <= 6) return getTabCompletionCoordinate(args, 3, pos);
                if (args.length == 7) return getListOfStringsMatchingLastWord(args, SEATS);
            }
            case "start", "botmatch", "status", "rig", "companions" -> {
                if (args.length <= 5) return getTabCompletionCoordinate(args, 2, pos);
                if (args[1].equals("companions") && args.length == 6)
                    return getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
                if (args[1].equals("rig") && args.length == 6)
                    return getListOfStringsMatchingLastWord(args, lower(VariantDefinitions.debugRigs()));
                if (!args[1].equals("start") && !args[1].equals("botmatch")) return List.of();
                boolean bots = args[1].equals("botmatch");
                if (args.length == 6) return getListOfStringsMatchingLastWord(args, MahjongVariant.values().stream()
                    .filter(v -> !bots || VariantDefinitions.keepsRecords(v)).map(MahjongVariant::key).toList());
                if (args.length == 7) {
                    try { return getListOfStringsMatchingLastWord(args, lower(VariantDefinitions.debugPresets(variant(args[5]), !bots))); }
                    catch (CommandException ignored) { return List.of(); }
                }
            }
        }
        return List.of();
    }

    private static List<String> lower(List<String> values) {
        return values.stream().map(value -> value.toLowerCase(Locale.ROOT)).toList();
    }
}
