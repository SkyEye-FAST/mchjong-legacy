package top.skyeyefast.mchjong.legacy;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.TimeControl;

/**
 * What this client knows about one nearby table: the latest view it may see, the moving picture of it, its sounds and
 * its settlement readout. An open table screen only looks at this state, so opening or closing it interrupts nothing.
 */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class ClientTable {
    private static final Map<TableEntity, ClientTable> TABLES = new WeakHashMap<>();
    private static final int LINGER_TICKS = PublicTables.RENEW_TICKS + 25;

    private static final class Settlement {
        private final ResultReadout readout;
        private boolean finalVoicePlayed;

        private Settlement(RiichiView view, boolean alreadyShowing) {
            long now = Minecraft.getSystemTime();
            readout = new ResultReadout(view, now);
            finalVoicePlayed = alreadyShowing;
            // Joining or reopening a hand that is already completed must not replay its announcements.
            if (alreadyShowing) readout.finish(now);
        }
    }

    private final BlockPos pos;
    final TableWorldScene scene;
    private TableView view;
    private long received, expires;
    private Settlement settlement;

    private ClientTable(BlockPos pos) {
        this.pos = pos.toImmutable();
        scene = new TableWorldScene(this.pos);
    }

    static ClientTable of(TableEntity table) {
        return TABLES.computeIfAbsent(table, entity -> new ClientTable(entity.getPos()));
    }

    private static ClientTable at(BlockPos pos) {
        var world = Minecraft.getMinecraft().world;
        return world != null && world.isBlockLoaded(pos) && world.getTileEntity(pos) instanceof TableEntity table
            ? TABLES.get(table) : null;
    }

    /** The table this player sits at. Where there are no stools, the open table screen is the seat. */
    static BlockPos seat() {
        var client = Minecraft.getMinecraft();
        if (client.player == null) return null;
        if (client.player.getRidingEntity() instanceof SeatEntity seat) return seat.tablePos();
        return client.currentScreen instanceof TableScreen screen && !screen.readOnly() ? screen.tablePos() : null;
    }

    static void receive(PublicTables.Update packet, MessageContext context) {
        var client = Minecraft.getMinecraft();
        var connection = context.getClientHandler();
        client.addScheduledTask(() -> {
            var world = client.world;
            if (world == null || client.getConnection() != connection || world.provider.getDimension() != packet.dimension
                || !world.isBlockLoaded(packet.pos) || !(world.getTileEntity(packet.pos) instanceof TableEntity table)
                || table.isInvalid() || table.publicTables.instance != packet.instance) return;
            var known = TABLES.get(table);
            switch (packet.kind) {
                case PublicTables.Update.VIEW -> of(table).accept(table, packet.view);
                case PublicTables.Update.KEEP -> { if (known != null) known.keep(); }
                default -> { if (known != null) known.forget(); }
            }
        });
    }

    void accept(TableEntity table, TableView next) {
        var before = view;
        view = next;
        received = Minecraft.getSystemTime();
        keep();
        scene.update(next, table);
        listen(before, next, table.getBlockType() == MchjongLegacy.AUTOMATIC);
    }

    private void keep() { expires = Minecraft.getMinecraft().world.getTotalWorldTime() + LINGER_TICKS; }

    private void forget() {
        view = null;
        settlement = null;
        scene.clear();
        TableAudio.clearSpeech(pos);
    }

    /** Sounds follow from the difference between two views. A table seen for the first time is silent. */
    private void listen(TableView before, TableView next, boolean automatic) {
        boolean fresh = before == null || !before.incarnation().equals(next.incarnation())
            || before.viewer() != next.viewer() || !before.variant().equals(next.variant());
        if (fresh || next.lobby() != null) {
            TableAudio.clearSpeech(pos);
            settlement = null;
        }
        if (next.lobby() != null) return;
        if (!fresh && next.scored() != null && before.scored() != null
            && before.scored().handNumber() != next.scored().handNumber()) TableAudio.clearSpeech(pos);
        if (next.viewer() >= 0 && next.riichi() != null && ended(next.riichi())) {
            if (settlement == null || !settlement.readout.matches(next.riichi())) {
                TableAudio.clearSpeech(pos);
                settlement = new Settlement(next.riichi(), next.standings());
            }
        } else if (settlement != null) {
            finish(settlement.readout);
            settlement = null;
        }
        boolean voices = TableAudio.canHearVoices(pos);
        for (var cue : TableAudioEvents.between(before, next)) {
            if (cue.sound() != null && (automatic || !cue.sound().equals("table_mechanical")))
                TableAudio.effect(cue.sound(), switch (cue.sound()) {
                    case "ui_accent", "score_reveal", "match_end" -> null;
                    default -> pos;
                }, cue.delay());
            if (voices && cue.voice() != null) TableAudio.enqueue(speech(cue.seat(), cue.voice(), cue.delay()));
        }
    }

    private static boolean ended(RiichiView riichi) {
        return riichi.phase() == RiichiView.Phase.HAND_END || riichi.phase() == RiichiView.Phase.MATCH_END;
    }

    private TableAudio.Speech speech(int seat, String event, int delay) {
        boolean remote = seat >= 0 && seat != view.viewer() && seat < view.members().size();
        return new TableAudio.Speech(pos, TableAudio.ticks() + delay, event, remote
            ? ClientVoices.forPlayer(view.members().get(seat).name()) : TableSettings.get().voicePreset);
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        TableAudio.tick(left -> {
            var table = at(left);
            if (table != null && table.settlement != null) table.finish(table.settlement.readout);
            else TableAudio.clearSpeech(left);
        });
        var pos = seat();
        var table = pos == null ? null : at(pos);
        if (table == null || table.view == null || table.view.lobby() != null) {
            TableAudio.clearCountdown();
            return;
        }
        table.readResults();
        var view = table.view;
        var clock = table.clock();
        if (clock != null && !view.settlement() && !view.paused() && view.exitVote() == null)
            TableAudio.tickCountdown(view.incarnation(), view.riichi() != null ? view.riichi().decision() : view.scored().decision(), clock);
    }

    private void readResults() {
        if (settlement == null || !settlement.readout.matches(view.riichi())) return;
        var readout = settlement.readout;
        if (view.standings()) {
            if (settlement.finalVoicePlayed) return;
            finish(readout);
            if (TableAudio.playing()) return;
            settlement.finalVoicePlayed = true;
            TableAudio.effect("match_end", null, 0);
            TableAudio.speak(speech(-1, "match_end", 0));
        } else if (!TableAudio.hasQueuedSpeech()) {
            var event = readout.tick(Minecraft.getSystemTime(), TableAudio.playing());
            if (event == null) return;
            switch (event.stage()) {
                case POINTS -> TableAudio.effect("score_reveal", null, 0);
                case LIMIT -> TableAudio.effect("grade_reveal", null, 0);
                default -> { }
            }
            if (event.voice() != null)
                TableAudio.speak(speech(view.riichi().wins().get(event.winner()).seat(), event.voice(), 0));
        }
    }

    /** The readout this table is running by itself, or null when the results screen has to run its own. */
    ResultReadout readout() {
        return settlement != null && view != null && settlement.readout.matches(view.riichi()) ? settlement.readout : null;
    }

    /** Shows the rest of a result at once and, when it is being read aloud here, stops reading. */
    void finish(ResultReadout readout) {
        readout.finish(Minecraft.getSystemTime());
        if (settlement != null && settlement.readout == readout) TableAudio.clearSpeech(pos);
    }

    /** The viewer's turn clock now, not when the view was sent; null for a spectator. */
    TimeControl.Clock clock() {
        if (view == null || view.viewer() < 0) return null;
        TimeControl.Clock sent = view.riichi() == null ? view.scored() == null ? null : view.scored().clock()
            : view.viewer() < view.riichi().clocks().size() ? view.riichi().clocks().get(view.viewer()) : null;
        return sent == null ? null : sent.after(Minecraft.getSystemTime() - received);
    }

    /** Draws the running game in the block renderer, whose origin is the middle of the table's floor. */
    static boolean draw(TableEntity table) {
        var known = TABLES.get(table);
        var client = Minecraft.getMinecraft();
        if (known == null || !known.scene.live() || client.player == null || table.getWorld() != client.world
            || client.world.getTotalWorldTime() > known.expires
            || client.player.getDistanceSqToCenter(table.getPos()) > PublicTables.RANGE * PublicTables.RANGE) return false;
        known.scene.drawPlaced(table);
        return true;
    }

    /** A screen draws this table itself, and the server sends its view there. */
    static void held(TableEntity table) {
        var known = TABLES.get(table);
        if (known != null) known.keep();
    }

    static void refreshAll() { TABLES.values().forEach(table -> table.scene.rebuild()); }

    private static void clear() {
        TABLES.clear();
        TableAudio.close();
    }

    // Leaving a server unloads its world too. A task from its network thread could wait forever for a client that is
    // closing the connection inside a task of its own.
    @SubscribeEvent public static void unload(WorldEvent.Unload event) {
        if (event.getWorld().isRemote) clear();
    }

    @SubscribeEvent public static void unload(ChunkEvent.Unload event) {
        if (!event.getWorld().isRemote) return;
        var chunk = event.getChunk();
        TABLES.keySet().removeIf(table -> table.getWorld() == event.getWorld()
            && table.getPos().getX() >> 4 == chunk.x && table.getPos().getZ() >> 4 == chunk.z);
    }
}
