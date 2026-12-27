package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import top.skyeyefast.mchjong.engine.Tile;

/** Client-only meshes are scoped to the actual loaded tile, not a reusable coordinate. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class PublicTableRenderer {
    private static final Map<TableEntity, PublicTableRenderer> BOARDS = new WeakHashMap<>();
    private final long instance;
    private PublicBoard board;
    private long expires;
    private TileMesh mesh;
    private TableAppearance appearance;
    private TileFaces faces;
    private ImmersiveTable indicator;
    private boolean console;

    private PublicTableRenderer(long instance) { this.instance = instance; }

    static void receive(PublicTables.Update packet, MessageContext context) {
        var client = Minecraft.getMinecraft();
        var connection = context.getClientHandler();
        client.addScheduledTask(() -> {
            var world = client.world;
            if (world == null || client.getConnection() != connection || world.provider.getDimension() != packet.dimension
                    || !world.isBlockLoaded(packet.pos) || !(world.getTileEntity(packet.pos) instanceof TableEntity table)
                    || table.isInvalid() || table.publicTables.instance != packet.instance) return;
            if (packet.board == null) {
                BOARDS.remove(table);
                return;
            }
            var cached = BOARDS.get(table);
            if (cached == null || cached.instance != packet.instance) {
                cached = new PublicTableRenderer(packet.instance);
                BOARDS.put(table, cached);
            }
            if (!packet.board.equals(cached.board)) {
                cached.board = packet.board;
                cached.mesh = null;
            }
            cached.expires = world.getTotalWorldTime() + 65;
        });
    }

    @SubscribeEvent public static void disconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Minecraft.getMinecraft().addScheduledTask(BOARDS::clear);
    }

    @SubscribeEvent public static void unload(WorldEvent.Unload event) {
        if (event.getWorld().isRemote) BOARDS.clear();
    }

    @SubscribeEvent public static void unload(ChunkEvent.Unload event) {
        if (!event.getWorld().isRemote) return;
        var chunk = event.getChunk();
        BOARDS.keySet().removeIf(table -> table.getWorld() == event.getWorld()
            && table.getPos().getX() >> 4 == chunk.x && table.getPos().getZ() >> 4 == chunk.z);
    }

    static boolean draw(TableEntity table, boolean console) {
        var cached = BOARDS.get(table);
        if (cached == null) return false;
        var client = Minecraft.getMinecraft();
        if (table.getWorld() != client.world || table.isInvalid() || client.player == null
                || client.world.getTotalWorldTime() > cached.expires || table.publicTables.instance != cached.instance
                || client.player.getDistanceSqToCenter(table.getPos()) > PublicTables.RANGE * PublicTables.RANGE) {
            BOARDS.remove(table);
            return false;
        }
        var appearance = table.appearance();
        var faces = TileFaces.of(cached.board.variant(), appearance);
        if (cached.mesh == null || !appearance.equals(cached.appearance) || faces != cached.faces || console != cached.console)
            cached.bake(appearance, faces, console);
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, TableGeometry.FELT_Y + .001, 0);
        if (cached.board.center() == PublicBoard.Center.HOLE) WallOpenings.drawHole();
        else if (cached.board.center() == PublicBoard.Center.BAG)
            TileBagRenderer.render(Math.max(.04, .04 + .16 * cached.board.remaining() / 136.0));
        cached.mesh.draw();
        if (cached.indicator != null) {
            GlStateManager.scale(1.0 / 320, 1.0 / 320, 1.0 / 320);
            cached.indicator.draw(null, true);
        }
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
        return true;
    }

    private void bake(TableAppearance appearance, TileFaces faces, boolean console) {
        this.appearance = appearance;
        this.faces = faces;
        this.console = console;
        var dimensions = TileDimensions.of(board.variant());
        mesh = new TileMesh(dimensions, faces, appearance);
        for (var pose : board.tiles()) mesh.place(pose);
        indicator = null;
        boolean showConsole = console && board.center() == PublicBoard.Center.NORMAL;
        if (showConsole || board.deposits() > 0) {
            var seats = board.scores().stream().map(points -> new TableBoardState.Seat(points, List.of(), Tile.ABSENT,
                List.of(), List.of(), List.of(), false, board.variant())).toList();
            int freePlaySticks = board.depositSeats() == 0 ? board.deposits() : 0;
            var display = new TableBoardState(-1, seats.size(), board.dealer(), board.round(), board.honba(),
                0, board.turn(), board.remaining(), seats, null, false, false, false, board.depositSeats(), freePlaySticks);
            indicator = new ImmersiveTable(dimensions, faces);
            if (showConsole) TableIndicator.render(indicator, display);
            RiichiDeposits.render(indicator, display, showConsole, false);
        }
    }
}
