package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.gui.Gui.drawRect;
import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Tile;

/** Only the GUI projection is shared with live tables. No world, input controller, session or network is attached. */
final class ReplayBoard {
    private final TableBoardState board;
    private final TableImmersiveTable table;
    private final TableHand hand;
    private final TileFaces faces;

    ReplayBoard(TableBoardState board, TileFaces faces) {
        this.board = board;
        this.faces = faces;
        table = new TableImmersiveTable(board, TableAppearance.EMPTY, faces);
        hand = board.seats().get(board.viewerSeat()).hand().isEmpty() ? null
            : new TableHand(board, 770, TableAppearance.EMPTY, faces);
    }

    boolean matches(int viewer, TileFaces faces) { return viewer == board.viewerSeat() && faces == this.faces; }

    static int seatAt(int x, int y, int width, int players) {
        if (y < 50 || y >= 67 || x < 10 || x >= width - 10) return -1;
        return Math.min(players - 1, (x - 10) * players / (width - 20));
    }

    void draw(int width, int height, int mx, int my, IntFunction<String> name, String round) {
        int hover = seatAt(mx, my, width, board.players());
        for (int seat = 0; seat < board.players(); seat++) {
            int left = 10 + seat * (width - 20) / board.players(), right = 10 + (seat + 1) * (width - 20) / board.players() - 2;
            boolean viewer = seat == board.viewerSeat();
            groove(left, 50, right - left, 17, viewer, seat == hover);
            String score = Long.toString(board.seats().get(seat).points());
            int span = right - left - 6, scoreWidth = Math.min(span / 2, Minecraft.getMinecraft().fontRenderer.getStringWidth(score));
            centered(name.apply(seat), left + 3 + (span - scoreWidth - 4) / 2, 54, span - scoreWidth - 4, viewer ? GOLD : IVORY);
            centered(score, right - 3 - scoreWidth / 2, 54, scoreWidth, GOLD);
            if (board.turn() == seat) drawRect(left + 1, 65, right - 1, 66, BRASS);
        }
        double scale = Math.min((width - 18) / 1280.0, (height - 112) / 800.0);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(width * .5 - 640 * scale, (height + 24) * .5 - 400 * scale, 0);
            GlStateManager.scale(scale, scale, 1);
            GlStateManager.depthMask(true);
            GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
            long now = Minecraft.getSystemTime();
            table.render(board, Tile.ABSENT, null, now, hand != null, true);
            GlStateManager.disableDepth();
            GlStateManager.pushMatrix();
            GlStateManager.translate(640, 307, 0);
            GlStateManager.scale(2, 2, 1);
            centered(round, 0, -5, 67, IVORY);
            if (board.remaining() >= 0) centered(format("ui.mchjong.remaining.short", board.remaining()), 0, 6, 67, GOLD);
            GlStateManager.popMatrix();
            if (hand != null) hand.draw(id -> false, Tile.ABSENT, null, now);
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
            GlStateManager.disableDepth();
        }
    }

    static void wall(ReplayWall wall, ReplayFrame frame, MahjongVariant variant, int width, int height,
                     IntFunction<String> name) {
        var marks = wall.marks(frame);
        int span = Math.min(width - 24, 640), left = (width - span) / 2;
        int cardWidth = (span - 4) / 2, cardHeight = (height - 111) / 2;
        centered(format("replay.mchjong.wall_help"), width / 2, 53, span, MUTED);
        for (int seat = 0; seat < wall.sides().size(); seat++) {
            int x = left + seat % 2 * (cardWidth + 4), y = 66 + seat / 2 * (cardHeight + 4);
            int w = seat == 2 && wall.sides().size() == 3 ? span : cardWidth;
            groove(x, y, w, cardHeight, false, false);
            centered(name.apply(seat), x + w / 2, y + 4, w - 8, IVORY);
            var slots = wall.sides().get(seat);
            int columns = slots.size() / 2;
            int size = Math.min(17, Math.min((w - 8) / columns - 1, (cardHeight - 20) / 3));
            int firstX = x + (w - columns * (size + 1)) / 2;
            int firstY = y + 15 + (cardHeight - 17 - size * 3 - 1) / 2;
            for (int i = 0; i < slots.size(); i++) {
                int slot = slots.get(i), id = wall.tiles().get(slot);
                int tx = firstX + (i % columns) * (size + 1), ty = firstY + (i / columns) * (size * 3 / 2 + 1);
                if (slot >= wall.deadStart()) drawRect(tx - 1, ty - 1, tx + size + 1, ty + size * 3 / 2 + 1, INK);
                TableScreen.tile(id, tx, ty, size, variant);
                if (marks.used().contains(id)) drawRect(tx, ty, tx + size, ty + size * 3 / 2, 0x990b1418);
                int dora = wall.dora().indexOf(slot), ura = wall.ura().indexOf(slot);
                if (dora >= 0 && dora < marks.revealed()) outline(tx, ty, size, size * 3 / 2, BRASS);
                else if (ura >= 0 && ura < marks.revealed()) outline(tx, ty, size, size * 3 / 2, MUTED);
                else if (slot == marks.next()) outline(tx, ty, size, size * 3 / 2, POSITIVE);
            }
        }
    }
}
