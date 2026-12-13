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
    private final TableHud hud;
    final TableViewController controller;
    private final TableDice dice = new TableDice();
    private TableBoard board;
    private TableView view;
    private TableImmersiveTable immersive;
    private TableHand hand;
    private TileMesh world;
    private ImmersiveTable indicator;
    private int hovered = Tile.ABSENT;
    private IntPredicate selected = id -> false;
    private boolean console;
    private long flightStart;
    private int flying = Tile.ABSENT;
    private TableHand.Point source;
    private int sourceWidth;
    private double opponentX;
    private boolean sideways;
    private WallLift deal;

    TableRenderer(TableScreen screen, BlockPos pos) {
        this.screen = screen;
        hud = new TableHud(screen);
        controller = new TableViewController(pos);
    }

    boolean live() { return board != null; }

    boolean hasDrawers(BlockPos pos) {
        return controller.pos.equals(pos) && view != null && view.drawers() != null;
    }

    void update(TableView next, List<FreePlayView.HandTile> ordered) {
        view = next;
        world = null;
        if (next.lobby() != null || next.settlement() || next.viewer() < 0) {
            board = null;
            hand = null;
            deal = null;
            flying = Tile.ABSENT;
            controller.seat(-1);
            return;
        }
        console = Minecraft.getMinecraft().world.getBlockState(controller.pos).getBlock() == MchjongLegacy.AUTOMATIC;
        var previous = board;
        board = new TableBoard(next, ordered, console);
        controller.seat(next.viewer());
        var state = board.state;
        dice.update(next, state);
        if (console) {
            var variant = state.seats().getFirst().variant();
            indicator = new ImmersiveTable(TileDimensions.of(variant), TileFaces.of(variant));
            TableIndicator.render(indicator, state);
        }
        if (next.dealWaitTicks() == 0) deal = null;
        else if (deal == null) deal = new WallLift(state, Minecraft.getSystemTime(), next.dealTicks(), next.dealWaitTicks());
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
        long now = Minecraft.getSystemTime();
        var variant = state.seats().getFirst().variant();
        world = new TileMesh(TileDimensions.of(variant), TileFaces.of(variant));
        for (var piece : board.pieces) {
            if (piece.area() == ChineseTableScene.Area.RIVER && !controller.settings.showRiver) continue;
            boolean own = piece.area() == ChineseTableScene.Area.HAND && piece.seat() == view.viewer();
            boolean focus = piece.area() == ChineseTableScene.Area.RIVER && state.focus() != null
                && piece.tile() == state.focus().tile();
            boolean picked = own && selected.test(piece.tile());
            if (deal != null && deal.dealing(now) && piece.area() == ChineseTableScene.Area.WALL) {
                world.place(piece, WallLift.offset(deal.started + WallLift.delay(piece.index()), now), false);
            } else if (deal != null && deal.dealing(now) && piece.area() == ChineseTableScene.Area.HAND) {
                double fraction = deal.dealProgress(piece.seat(), piece.index(), now);
                if (view.riichi() != null && fraction < 1) world.deal(view.riichi(), piece, fraction, deal.started, now);
                else if (fraction > 0) world.place(piece, Math.sin(Math.PI * fraction) * .16, false);
            } else world.place(piece, picked ? .035 : own && piece.tile() == hovered ? .017 : 0, picked || focus);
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
        world.draw();
        dice.render(console, board.state.dealer());
        if (deal != null) world = null;
        if (console) {
            GlStateManager.scale(1.0 / 320, 1.0 / 320, 1.0 / 320);
            indicator.draw(null, true);
            for (int i = 0; i < board.state.players(); i++) {
                GlStateManager.pushMatrix();
                GlStateManager.rotate(90 * i, 0, 1, 0);
                GlStateManager.translate(-38, 14, 65);
                GlStateManager.rotate(90, 1, 0, 0);
                drawText(TableHud.wind(Math.floorMod(i - board.state.dealer(), board.state.players())), 0, 0, 1.75f);
                GlStateManager.popMatrix();
            }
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
        Gui.drawRect(margin(), top(), screen.width - margin(), screen.height - top(), 0xff0e2822);
        double scale = scale();
        GlStateManager.pushMatrix();
        GlStateManager.translate(margin(), top(), 0);
        GlStateManager.scale(scale, scale, 1);
        GlStateManager.depthMask(true);
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        long now = Minecraft.getSystemTime();
        double progress = (now - flightStart) / (double) ImmersiveMotion.duration(false);
        if (progress >= 1) flying = Tile.ABSENT;
        immersive.render(board.state, flying, deal, now, hand != null, controller.settings.showRiver);
        GlStateManager.disableDepth();
        drawText(TableHud.round(board.state), 640, 305, 2.35f);
        drawText(net.minecraft.client.resources.I18n.format("ui.mchjong.remaining.short", board.state.remaining()), 640, 320, 2.35f);
        for (int i = 0; !controller.settings.faceViewer && i < board.state.players(); i++) {
            int side = TableBoard.side(i, view.viewer(), board.state.players());
            var point = TableProjection.seat(side, 0, 58, 8.5);
            GlStateManager.pushMatrix();
            GlStateManager.translate(point.x(), point.y(), 0);
            GlStateManager.rotate(-90 * side, 0, 0, 1);
            String score = TableHud.wind(Math.floorMod(i - board.state.dealer(), board.state.players()))
                + " " + board.state.seats().get(i).points();
            drawText(score, 0, 0, Math.min(1.72f, 82f / Minecraft.getMinecraft().fontRenderer.getStringWidth(score)));
            GlStateManager.popMatrix();
        }
        if (hand != null) hand.draw(selection, hovered, deal, now);
        if (flying >= 0 && controller.settings.showRiver) immersive.discard(flying, source, sourceWidth, opponentX, false, sideways, progress);
        GlStateManager.popMatrix();
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.disableDepth();
    }

    void hud(int toolbarLeft) {
        hud.render(view, board.state, toolbarLeft);
    }
}
