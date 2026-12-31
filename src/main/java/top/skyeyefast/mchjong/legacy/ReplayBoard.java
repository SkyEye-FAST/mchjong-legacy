package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.gui.Gui.drawRect;
import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.function.IntFunction;
import java.util.function.IntPredicate;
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
    private final boolean holeWall;

    ReplayBoard(TableBoardState board, TileFaces faces) {
        this(board, faces, false, _ -> false);
    }

    ReplayBoard(TableBoardState board, TileFaces faces, boolean holeWall, IntPredicate glassTile) {
        this.board = board;
        this.faces = faces;
        this.holeWall = holeWall;
        table = new TableImmersiveTable(board, TableAppearance.EMPTY, faces);
        table.washizu(holeWall, false, glassTile);
        hand = board.seats().get(board.viewerSeat()).hand().isEmpty() ? null
            : new TableHand(board, 770, TableAppearance.EMPTY, faces);
        if (hand != null) hand.glassTiles(glassTile);
    }

    boolean matches(int viewer, TileFaces faces) { return viewer == board.viewerSeat() && faces == this.faces; }

    static int seatAt(int x, int y, int width, int players) {
        if (y < 50 || y >= 67 || x < 10 || x >= width - 10) return -1;
        return Math.min(players - 1, (x - 10) * players / (width - 20));
    }

    void draw(int width, int height, int mx, int my, java.util.List<top.skyeyefast.mchjong.engine.ReplayMatch.Participant> participants,
              IntFunction<String> name, String round, java.util.List<Integer> dora, boolean riichi) {
        int hover = seatAt(mx, my, width, board.players());
        for (int seat = 0; seat < board.players(); seat++) {
            int left = 10 + seat * (width - 20) / board.players(), right = 10 + (seat + 1) * (width - 20) / board.players() - 2;
            boolean viewer = seat == board.viewerSeat();
            groove(left, 50, right - left, 17, viewer, seat == hover);
            if (participants != null && seat < participants.size()) {
                var p = participants.get(seat);
                RoomLobby.portrait(p.id(), p.bot(), false, p.name(), left + 2, 52, 13);
            }
            int textLeft = left + (participants != null && seat < participants.size() ? 18 : 3);
            String score = Long.toString(board.seats().get(seat).points());
            int span = Math.max(8, right - textLeft - 3), scoreWidth = Math.min(span / 2, Minecraft.getMinecraft().fontRenderer.getStringWidth(score));
            centered(name.apply(seat), textLeft + (span - scoreWidth - 4) / 2, 54, Math.max(4, span - scoreWidth - 4), viewer ? GOLD : IVORY);
            centered(score, right - 3 - scoreWidth / 2, 54, Math.max(4, scoreWidth), GOLD);
            if (board.turn() == seat) drawRect(left + 1, 65, right - 1, 66, BRASS);
        }
        boolean showDora = riichi || (dora != null && !dora.isEmpty());
        boolean showDeposits = riichi || board.honba() != 0 || board.riichiSticks() != 0;
        if (showDora || showDeposits) {
            var font = Minecraft.getMinecraft().fontRenderer;
            String honbaStr = Integer.toString(board.honba());
            String stickStr = Integer.toString(board.riichiSticks());
            int hx = 10, hy = 70;
            int doraW = showDora ? Math.max(1, dora == null ? 0 : dora.size()) * 11 + 8 : 0;
            int depW = showDeposits ? 4 + 18 + font.getStringWidth(honbaStr) + 8 + 18 + font.getStringWidth(stickStr) + 4 : 0;
            int boxW = Math.max(doraW, depW);
            int boxH = (showDora ? 18 : 0) + (showDeposits ? 12 : 0) + 6;
            groove(hx, hy, boxW, boxH, false, false);
            int iy = hy + 3;
            if (showDora && dora != null) {
                for (int i = 0; i < dora.size(); i++) {
                    TableHud.riichiTile(TableAppearance.EMPTY, dora.get(i), hx + 4 + i * 11, iy, 10, 1, false);
                }
                iy += 18;
            }
            if (showDeposits) {
                TableHud.stick(hx + 4, iy + 3, false, 16);
                font.drawStringWithShadow(honbaStr, hx + 22, iy, IVORY);
                int rx = hx + 22 + font.getStringWidth(honbaStr) + 8;
                TableHud.stick(rx, iy + 3, true, 16);
                font.drawStringWithShadow(stickStr, rx + 18, iy, IVORY);
            }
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
            if (!holeWall) {
                GlStateManager.pushMatrix();
                GlStateManager.translate(640, 307, 0);
                GlStateManager.scale(2, 2, 1);
                centered(round, 0, -5, 67, IVORY);
                if (board.remaining() >= 0) centered(format("ui.mchjong.remaining.short", board.remaining()), 0, 6, 67, GOLD);
                GlStateManager.popMatrix();
            }
            if (hand != null) hand.draw(_ -> false, Tile.ABSENT, null, now);
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
            GlStateManager.disableDepth();
        }
    }

    static void wall(ReplayWall wall, ReplayFrame frame, MahjongVariant variant, int width, int height,
                     IntFunction<String> name) {
        wall(wall, frame, variant, width, height, name, false, _ -> false);
    }

    static void wall(ReplayWall wall, ReplayFrame frame, MahjongVariant variant, int width, int height,
                     IntFunction<String> name, boolean holeWall, IntPredicate glassTile) {
        var marks = wall.marks(frame);
        int span = Math.min(width - 24, 640), left = (width - span) / 2;
        if (holeWall) {
            int revealed = marks.revealed();
            int columns = Math.max(1, Math.max(wall.dora().size(), wall.ura().size()));
            int labelW = 52;
            int areaW = Math.max(16, span - labelW - 24);
            int tileW = Math.min(34, Math.max(12, areaW / columns - 4));
            int tileH = Math.round(tileW * TileDimensions.LARGE.ratio());
            int rowH = tileH + 14;
            int boxH = Math.min(height - 108, rowH * 2 + 24);
            int boxY = 58 + (height - 108 - boxH) / 2;
            groove(left, boxY, span, boxH, false, false);
            for (int r = 0; r < 2; r++) {
                var list = r == 0 ? wall.dora() : wall.ura();
                int count = Math.min(revealed, list.size());
                int ry = boxY + 12 + r * rowH;
                centered(format(r == 0 ? "ui.mchjong.dora.short" : "ui.mchjong.ura.short"),
                    left + 8 + labelW / 2, ry + tileH / 2 - 4, labelW, r == 0 ? GOLD : MUTED);
                int rowSpan = count * tileW + Math.max(0, count - 1) * 4;
                int firstX = left + labelW + 16 + Math.max(0, (areaW - rowSpan) / 2);
                for (int i = 0; i < count; i++) {
                    int slot = list.get(i), id = wall.tiles().get(slot);
                    int tx = firstX + i * (tileW + 4);
                    TableHud.riichiTile(TableAppearance.EMPTY, id, tx, ry, tileW, 2, false,
                        id >= 0 && glassTile.test(id));
                    outline(tx, ry, tileW, tileH, r == 0 ? BRASS : MUTED);
                }
            }
            return;
        }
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
