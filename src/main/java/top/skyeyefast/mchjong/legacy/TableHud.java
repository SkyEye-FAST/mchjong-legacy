package top.skyeyefast.mchjong.legacy;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import top.skyeyefast.mchjong.engine.Tile;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

/** The seated header and seat strip, and the immersive corner and portrait plates. */
final class TableHud extends Gui {
    private static final int TEXT = 0xfff1ead6, MUTED = 0xffb8d4c6, BRASS = 0xffdab25c;
    private static final String[] WINDS = {"east", "south", "west", "north"};
    private final TableScreen screen;
    private final FontRenderer font = Minecraft.getMinecraft().fontRenderer;

    TableHud(TableScreen screen) { this.screen = screen; }

    static String wind(int index) { return I18n.format("wind.mchjong." + WINDS[index]); }

    static String round(TableBoardState state) {
        return I18n.format("ui.mchjong.round.short", wind(Math.clamp(state.round() / state.players(), 0, 3)),
            Math.floorMod(state.round(), state.players()) + 1);
    }

    private static void stick(int x, int y, boolean riichi, int width) {
        String name = riichi ? "riichi" : "honba";
        GlStateManager.color(1, 1, 1, 1);
        Minecraft.getMinecraft().getTextureManager().bindTexture(
            new ResourceLocation("mchjong:textures/gui/sprites/hud/" + name + "_stick.png"));
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, width, 2, width, 2);
    }

    private void deposits(TableBoardState state, int x, int y, int width, int gap) {
        String honba = "×" + state.honba();
        stick(x, y + 3, false, width);
        font.drawStringWithShadow(honba, x + width + 2, y, TEXT);
        x += width + 2 + font.getStringWidth(honba) + gap;
        stick(x, y + 3, true, width);
        font.drawStringWithShadow("×" + state.riichiSticks(), x + width + 2, y, TEXT);
    }

    private void seatedHeader(TableBoardState state, int available, List<Integer> indicators) {
        String title = round(state);
        String remaining = I18n.format("ui.mchjong.remaining.short", state.remaining());
        int label = Math.max(font.getStringWidth(title), font.getStringWidth(remaining));
        boolean sticks = state.honba() >= 0;
        int count = font.getStringWidth("×" + state.honba()) + font.getStringWidth("×" + state.riichiSticks()) + 6;
        int preferred = sticks ? Math.max(160, label + 22 + count + 68 + indicators.size() * 14) : label + 14;
        int width = Math.min(preferred, available);
        boolean compact = preferred > available && sticks;
        int tile = compact ? 8 : 14;
        int right = width - indicators.size() * tile;
        panel(8, 6, width, compact ? 32 : 30);
        font.drawStringWithShadow(title, 14, compact ? 10 : 12, TEXT);
        font.drawStringWithShadow(remaining, 14, compact ? 18 : 22, MUTED);
        if (sticks) {
            int w = compact ? Math.clamp((width - 18 - count) / 2, 6, 20) : 30;
            int gap = compact ? 4 : 8;
            deposits(state, (compact ? width : right - 4) - 2 * w - count - gap, compact ? 26 : 22, w, gap);
        }
        for (int id : indicators) {
            TableScreen.tile(id, right, 12, tile);
            right += tile;
        }
    }

    private void corner(TableBoardState state, List<Integer> indicators, int x, int y) {
        int sticks = 42 + font.getStringWidth("×" + state.honba()) + font.getStringWidth("×" + state.riichiSticks());
        int width = Math.max(55, sticks) + 12;
        panel(x, y, width, 40);
        for (int i = 0; i < 5; i++) {
            int left = x + (width - 55) / 2 + 11 * i;
            if (i < indicators.size()) TableScreen.tile(indicators.get(i), left, y + 6, 11);
            else {
                drawRect(left, y + 6, left + 10, y + 22, IVORY);
                drawRect(left, y + 6, left + 10, y + 19, ImmersiveTable.BONE_COLOR);
            }
        }
        deposits(state, x + (width - sticks) / 2, y + 26, 16, 6);
    }

    void render(TableView view, TableBoardState state, int toolbarLeft) {
        var renderer = screen.renderer;
        boolean immersive = renderer.controller.immersive();
        var indicators = view.riichi() != null ? view.game().indicators() : List.<Integer>of();
        if (!immersive) seatedHeader(state, toolbarLeft - 12, indicators);
        else if (state.honba() >= 0) corner(state, indicators, renderer.margin(), renderer.top());
        int w = (screen.width - 16 - (state.players() - 1) * 4) / state.players();
        for (int seat = 0; seat < state.players(); seat++) {
            var member = view.members().get(seat);
            var player = state.seats().get(seat);
            boolean own = seat == state.viewerSeat(), turn = seat == state.turn();
            String name = member.bot() ? I18n.format("ui.mchjong.bot.short", seat + 1) : member.name();
            String score = wind(Math.floorMod(seat - state.dealer(), state.players())) + " " + player.points();
            if (immersive) {
                int side = TableBoard.side(seat, state.viewerSeat(), state.players());
                immersiveSeat(member, side, name, score, turn, toolbarLeft);
                continue;
            }
            int x = 8 + seat * (w + 4), y = 40;
            var groups = player.meldLayouts(seat);
            int h = groups.isEmpty() ? 22 : 38;
            if (turn) drawRect(x - 1, y - 1, x + w + 1, y + h + 1, BRASS);
            groove(x, y, w, h, own, false);
            RoomLobby.portrait(member, x + 5, y + 2, 10);
            font.drawStringWithShadow(font.trimStringToWidth(name, w - 23), x + 17, y + 3, TEXT);
            font.drawStringWithShadow(font.trimStringToWidth(score, w - 10), x + 5, y + 12, turn ? GOLD : MUTED);
            if (view.riichi() != null && view.riichi().seats().get(seat).riichi()) stick(x + w - 28, y + 14, true, 24);
            if (!groups.isEmpty()) {
                double span = groups.stream().mapToDouble(g -> g.width() / g.dimensions().width()).sum();
                int size = Math.min(8, (int) ((w - 10 - 2 * groups.size()) / span));
                int left = x + 5;
                for (var group : groups) {
                    for (var part : group.parts()) {
                        int px = left + (int) Math.round(part.x() * size / group.dimensions().width());
                        int py = y + 24 + (int) Math.round(part.z() * size / group.dimensions().width());
                        SeatTiles.tile(part.back() ? Tile.HIDDEN : part.tile(), px - (part.sideways() ? 3 * size / 4 : size / 2),
                            py, size, part.sideways(), false);
                    }
                    left += (int) Math.ceil(group.width() * size / group.dimensions().width()) + 2;
                }
            }
        }
    }

    private void immersiveSeat(TableView.Member member, int side, String name, String score, boolean turn, int toolbarLeft) {
        var renderer = screen.renderer;
        int margin = renderer.margin(), top = renderer.top();
        boolean row = side == 0 || side == 2, labels = renderer.controller.settings.faceViewer;
        double scale = renderer.scale();
        int x = switch (side) {
            case 1 -> screen.width - margin - 34;
            case 2 -> Math.max(margin + 88, Math.min(screen.width / 2 - 54, toolbarLeft - 112));
            case 3 -> margin + 34;
            default -> margin + (int) (200 * scale);
        };
        int y = top + switch (side) {
            case 1 -> labels ? 28 : 30;
            case 2 -> 4;
            case 3 -> labels ? Math.max(44, (int) (142 * scale)) : (int) (162 * scale);
            default -> (int) (626 * scale) - 16;
        };
        RoomLobby.portrait(member, row ? x : x - 8, y, 16);
        int available = side == 2 ? toolbarLeft - x - 22 : row ? 104 : 58;
        if (available < 12) return;
        String label = font.trimStringToWidth(name + (row && labels ? " " + score : ""), available - 6);
        int width = Math.max(16, font.getStringWidth(label) + 6);
        if (labels && !row) width = Math.max(width, font.getStringWidth(score) + 6);
        int left = row ? x + 18 : x - width / 2, strip = row ? y + 3 : y + 18;
        int bottom = strip + (labels && !row ? 20 : 10);
        drawRect(left, strip, left + width, bottom, side == 0 ? 0xd85c2219 : 0xc80e2822);
        font.drawStringWithShadow(label, left + 3, strip + 1, TEXT);
        if (!row && labels) font.drawStringWithShadow(score, left + 3, strip + 11, MUTED);
        if (turn) drawRect(left, bottom, left + width, bottom + 1, BRASS);
    }
}
