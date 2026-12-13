package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.function.IntPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.client.event.*;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.FreePlayView;
import top.skyeyefast.mchjong.engine.Tile;

@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class TableRenderer {
    private final TableScreen screen;
    final TableViewController controller;
    private TableBoard board;
    private TableView view;
    private TableImmersiveTable immersive;
    private TableHand hand;
    private ImmersiveTable world;
    private int hovered = Tile.ABSENT;
    private IntPredicate selected = id -> false;
    private boolean console;
    private long flightStart;
    private int flying = Tile.ABSENT;
    private TableHand.Point source;
    private int sourceWidth;
    private double opponentX;
    private boolean sideways;

    TableRenderer(TableScreen screen, BlockPos pos) {
        this.screen = screen;
        controller = new TableViewController(pos);
    }

    boolean live() { return board != null; }

    void update(TableView next, List<FreePlayView.HandTile> ordered) {
        view = next;
        world = null;
        if (next.lobby() != null || next.settlement() || next.viewer() < 0) {
            board = null;
            hand = null;
            controller.seat(-1);
            return;
        }
        console = Minecraft.getMinecraft().world.getBlockState(controller.pos).getBlock() == MchjongLegacy.AUTOMATIC;
        var previous = board;
        board = new TableBoard(next, ordered, console);
        controller.seat(next.viewer());
        var state = board.state;
        if (previous != null && controller.immersive()) {
            for (int i = 0; i < state.players(); i++) {
                var player = state.seats().get(i);
                var old = previous.state.seats().get(i);
                if (player.river().size() <= old.river().size()) continue;
                var discard = player.river().getLast();
                flying = discard.tile();
                flightStart = Minecraft.getSystemTime();
                sideways = discard.riichi();
                source = i == next.viewer() && hand != null ? hand.point(flying) : null;
                sourceWidth = hand == null ? 0 : hand.tileWidth();
                opponentX = TableImmersiveTable.discardSourceX(old, i, next.viewer(), state.players(), flying, discard.tsumogiri());
            }
        }
        immersive = new TableImmersiveTable(state);
        hand = state.seats().get(next.viewer()).hand().isEmpty() ? null
            : new TableHand(state, next.riichi() == null ? 770 : TableHand.LIVE_IMMERSIVE_BOTTOM);
    }

    private static TableRenderer current() {
        return Minecraft.getMinecraft().currentScreen instanceof TableScreen table && table.renderer.live()
            ? table.renderer : null;
    }

    @SubscribeEvent public static void fov(EntityViewRenderEvent.FOVModifier event) {
        var r = current();
        if (r != null && r.controller.active()) event.setFOV(r.controller.fit(event.getFOV()));
    }

    @SubscribeEvent public static void player(RenderPlayerEvent.Pre event) {
        var r = current();
        if (r != null && r.controller.active() && event.getEntityPlayer() == Minecraft.getMinecraft().player)
            event.setCanceled(true);
    }

    @SubscribeEvent public static void hud(RenderGameOverlayEvent.Pre event) {
        if (event.getType() == RenderGameOverlayEvent.ElementType.ALL && current() != null) event.setCanceled(true);
    }

    @SubscribeEvent public static void hand(RenderHandEvent event) {
        if (current() != null) event.setCanceled(true);
    }

    @SubscribeEvent public static void render(RenderWorldLastEvent event) {
        var r = current();
        if (r != null && !r.controller.immersive()) r.renderWorld(event.getPartialTicks());
    }

    private void buildWorld() {
        var state = board.state;
        world = new ImmersiveTable(TileDimensions.of(state.seats().getFirst().variant()));
        world.box(0, 0, 0, 920, 920, -80, 0, 0xff67452d, 0xff906341);
        world.flat(0, -420, -420, 420, 420, .25, 0xff20584f);
        world.cloth(0, -420, -420, 420, 420, .3);
        if (console) {
            world.box(0, 0, 0, 170, 170, 0, 12.48, 0xff101d23, 0xff52666b);
            world.flat(0, -77, -77, 77, 77, 12.6, 0xff101f29);
            if (state.turn() >= 0) world.flat(state.turn(), -57, 81, 57, 85, 13, MahjongUi.GOLD);
        }
        for (var piece : board.pieces) {
            boolean own = piece.area() == ChineseTableScene.Area.HAND && piece.seat() == view.viewer();
            boolean focus = piece.area() == ChineseTableScene.Area.RIVER && state.focus() != null
                && piece.tile() == state.focus().tile();
            boolean picked = own && selected.test(piece.tile());
            world.place(piece, picked ? .035 : own && piece.tile() == hovered ? .017 : 0, picked || focus);
        }
    }

    private void renderWorld(float partial) {
        if (world == null) buildWorld();
        var eye = Minecraft.getMinecraft().getRenderViewEntity();
        var pos = controller.pos;
        GlStateManager.pushMatrix();
        GlStateManager.translate(pos.getX() + .5 - eye.lastTickPosX - (eye.posX - eye.lastTickPosX) * partial,
            pos.getY() + TableGeometry.FELT_Y + .001 - eye.lastTickPosY - (eye.posY - eye.lastTickPosY) * partial,
            pos.getZ() + .5 - eye.lastTickPosZ - (eye.posZ - eye.lastTickPosZ) * partial);
        GlStateManager.scale(1.0 / 320, 1.0 / 320, 1.0 / 320);
        world.draw(null, true);
        if (console) {
            for (int i = 0; i < board.state.players(); i++) {
                GlStateManager.pushMatrix();
                GlStateManager.rotate(90 * i, 0, 1, 0);
                GlStateManager.translate(0, 13, 53);
                GlStateManager.rotate(90, 1, 0, 0);
                drawText(Long.toString(board.state.seats().get(i).points()), 0, 0, 1.75f);
                GlStateManager.popMatrix();
            }
            GlStateManager.translate(0, 13, 0);
            GlStateManager.rotate(90 * view.viewer(), 0, 1, 0);
            GlStateManager.rotate(90, 1, 0, 0);
            drawText(Integer.toString(board.state.remaining()), 0, 0, 3);
        }
        GlStateManager.popMatrix();
    }

    private static void drawText(String text, double x, double y, float scale) {
        var font = Minecraft.getMinecraft().fontRenderer;
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        GlStateManager.scale(scale, scale, scale);
        font.drawString(text, -font.getStringWidth(text) / 2, -4, 0xffb9efcf);
        GlStateManager.popMatrix();
    }

    void invalidate() { world = null; }

    double scale() { return Math.min(screen.width / 1280.0, screen.height / 800.0); }
    int margin() { return (int) Math.round(screen.width * .5 - 640 * scale()); }
    int top() { return (int) Math.round(screen.height * .5 - 400 * scale()); }

    int pick(int x, int y) {
        if (!controller.immersive()) return controller.pick(board, x, y, screen.width, screen.height);
        return hand == null ? Tile.ABSENT : hand.pick((x - margin()) / scale(), (y - top()) / scale(), selected);
    }

    void draw(int x, int y, IntPredicate selection) {
        selected = selection;
        int tile = pick(x, y);
        if (hovered != tile) { hovered = tile; invalidate(); }
        if (!controller.immersive()) return;
        Gui.drawRect(0, 0, screen.width, screen.height, 0xff000000);
        double scale = scale();
        GlStateManager.pushMatrix();
        GlStateManager.translate(margin(), top(), 0);
        GlStateManager.scale(scale, scale, 1);
        GlStateManager.depthMask(true);
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        long now = Minecraft.getSystemTime();
        double progress = (now - flightStart) / (double) ImmersiveMotion.duration(false);
        if (progress >= 1) flying = Tile.ABSENT;
        immersive.render(board.state, flying, null, now, hand != null);
        GlStateManager.disableDepth();
        drawText(Integer.toString(board.state.remaining()), 640, 313, 2.4f);
        for (int i = 0; i < board.state.players(); i++) {
            int side = TableBoard.side(i, view.viewer(), board.state.players());
            var point = TableProjection.seat(side, 0, 52, 9);
            GlStateManager.pushMatrix();
            GlStateManager.translate(point.x(), point.y(), 0);
            GlStateManager.rotate(-90 * side, 0, 0, 1);
            drawText(Long.toString(board.state.seats().get(i).points()), 0, 0, 1.7f);
            GlStateManager.popMatrix();
        }
        if (hand != null) hand.draw(selection, hovered);
        if (flying >= 0) immersive.discard(flying, source, sourceWidth, opponentX, false, sideways, progress);
        GlStateManager.popMatrix();
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.disableDepth();
        for (int i = 0; i < board.state.players(); i++) {
            int side = TableBoard.side(i, view.viewer(), board.state.players());
            int px = switch (side) {
                case 1 -> screen.width - margin() - 20;
                case 2 -> screen.width / 2 - 8;
                case 3 -> margin() + 4;
                default -> margin() + (int) (200 * scale);
            };
            int py = top() + switch (side) {
                case 1 -> 30;
                case 2 -> 4;
                case 3 -> (int) (162 * scale);
                default -> (int) (626 * scale) - 16;
            };
            RoomLobby.portrait(view.members().get(i), px, py, 16);
            var font = Minecraft.getMinecraft().fontRenderer;
            String name = font.trimStringToWidth(screen.name(i), 55);
            int textX = side == 1 ? px - 4 - font.getStringWidth(name) : px + 19;
            font.drawStringWithShadow(name, textX, py + 4, i == board.state.turn() ? MahjongUi.GOLD : MahjongUi.IVORY);
        }
    }
}
