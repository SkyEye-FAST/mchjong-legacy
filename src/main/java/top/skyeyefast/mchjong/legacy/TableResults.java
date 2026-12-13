package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;
import top.skyeyefast.mchjong.engine.Tile;

/** A client-side receipt and point-change list built from the same projected result as the table. */
final class TableResults extends Gui {
    private final TableScreen screen;
    private int winner;
    private int page;
    private boolean changes;

    TableResults(TableScreen screen) { this.screen = screen; }

    void reset() {
        changes = false;
        winner = page = 0;
    }

    void draw(TableView view, TableView.Game game) {
        var riichi = view.riichi();
        String title = "settings.mchjong.info.results";
        if (view.standings()) title = "ui.mchjong.result_page.2";
        else if (riichi != null && I18n.hasKey("result.mchjong." + riichi.result())) title = "result.mchjong." + riichi.result();
        centered(format(title), screen.width / 2 + 12, 14, screen.width - 208, IVORY);
        boolean details = !view.standings() && riichi != null && !riichi.wins().isEmpty();
        if (details) {
            int half = Math.min(140, screen.width / 2 - 14);
            screen.button(screen.width / 2 - half - 2, 35, half, format("ui.mchjong.result_page.0"),
                changes ? Style.DOWN : Style.SELECTED, () -> changes = false);
            screen.button(screen.width / 2 + 2, 35, half, format("ui.mchjong.result_page.1"),
                changes ? Style.SELECTED : Style.DOWN, () -> changes = true);
            if (!changes) {
                hand(view, game, riichi);
                return;
            }
        }
        scores(view, game, details ? 58 : 32);
    }

    private void scores(TableView view, TableView.Game game, int top) {
        var variant = MahjongVariant.valueOf(view.variant().toUpperCase(Locale.ROOT));
        int count = game.seats().size();
        var order = new ArrayList<Integer>(count);
        for (int i = 0; i < count; i++) order.add(i);
        var riichi = view.riichi();
        boolean ranked = view.standings() && riichi != null && riichi.finalRanks().size() == count;
        if (ranked) order.sort(Comparator.comparingInt(riichi.finalRanks()::get));
        int row = (screen.height - top - 33) / count;
        for (int index = 0; index < count; index++) {
            int i = order.get(index), y = top + index * row;
            var seat = game.seats().get(i);
            var member = view.members().get(i);
            plaque(12, y, screen.width - 24, row - 3, i == view.viewer());
            boolean won = game.winners().contains(i);
            int mid = y + (row - 3) / 2;
            RoomLobby.portrait(member, 18, mid - 11, 11);
            String name = member.seated() ? screen.name(i) : "(" + screen.name(i) + ")";
            centered(name, 62, mid - 10, 60, won ? GOLD : IVORY);
            if (ranked) {
                int rank = riichi.finalRanks().get(i);
                centered(format("ui.mchjong.rank", rank), 114, mid - 10, 36, rankColor(rank));
            } else if (i == game.dealer()) TableScreen.tile(Tile.id(Tile.EAST, 0, false), 101, mid - 12, 8, variant);
            centered(Long.toString(seat.points()), 43, mid + 2, 49, IVORY);
            if (!view.standings() && i < game.deltas().size()) {
                long delta = game.deltas().get(i);
                centered((delta > 0 ? "+" : "") + delta, 88, mid + 2, 39, deltaColor(delta));
            }
            if (ranked && riichi.finalScores().size() == count) {
                String score = String.format(Locale.ROOT, "%+.1f", riichi.finalScores().get(i));
                centered(format("ui.mchjong.final_score", score), 102, mid + 2, 60, GOLD);
            } else if (!view.standings() && riichi != null && riichi.exhaustiveDraw()) {
                centered(format(seat.exposed() ? "ui.mchjong.tenpai" : "ui.mchjong.noten"), 122, mid + 2, 24, MUTED);
            } else if (won) centered(format("action.mchjong.win"), 122, mid + 2, 24, GOLD);
            int size = Math.min(23, (row - 10) * 2 / 3);
            SeatTiles.draw(seat, i, view.viewer(), count, view.variant(),
                138, mid - size * 3 / 4, screen.width - 156, size, true);
        }
    }

    private void hand(TableView view, TableView.Game game, RiichiView state) {
        int count = state.wins().size();
        winner = Math.min(winner, count - 1);
        var win = state.wins().get(winner);
        var seat = game.seats().get(win.seat());
        int width = Math.min(540, screen.width - 24), left = (screen.width - width) / 2;
        int right = left + width;
        int x = left;
        if (count > 1) {
            screen.arrow(x, 58, 21, Icon.LEFT, () -> { winner = Math.floorMod(winner - 1, count); page = 0; });
            screen.arrow(right - 21, 58, 21, Icon.RIGHT, () -> { winner = (winner + 1) % count; page = 0; });
            x += 25;
            right -= 25;
        }
        int end = indicators(state, right, state.seats().get(win.seat()).riichi());
        String source = win.from() < 0 ? format("result.mchjong." + state.result())
            : format("ui.mchjong.ron_from", screen.name(win.from()));
        RoomLobby.portrait(view.members().get(win.seat()), x, 60, 14);
        String name = screen.name(win.seat()) + (count > 1 ? "   " + (winner + 1) + "/" + count : "");
        int span = end - x - 20;
        centered(name, x + 18 + span / 4, 63, span / 2 - 3, GOLD);
        centered(source, x + 18 + 3 * span / 4, 63, span / 2 - 3, IVORY);

        // A ron tile is not in the winner's concealed hand. Separate a self-drawn tile as well.
        var hand = new ArrayList<>(seat.hand());
        if (win.tile() >= 0) hand.remove(Integer.valueOf(win.tile()));
        var display = new TableView.Seat(seat.points(), hand, seat.melds(), seat.extras(), List.of());
        int size = Math.min(26, Math.min(width / 16, (screen.height - 152) / 4));
        int top = 79 + size * 3 / 2 + 5;
        SeatTiles.draw(display, win.seat(), view.viewer(), game.seats().size(), view.variant(),
            left, 79, width - size - 6, size, true);
        if (win.tile() >= 0) {
            TableScreen.tile(win.tile(), left + width - size, 79, size, MahjongVariant.RIICHI);
            drawRect(left + width - size, top - 5, left + width - 1, top - 4, GOLD);
        }
        int height = screen.height - 36 - top, split = left + width * 2 / 3;
        receipt(left, top, width, height);
        drawRect(split, top + 7, split + 1, top + height - 7, 0xffb4a684);
        rows(state, win, left + 8, top + 6, split - left - 16, height - 12);
        total(state, win, split + 5, top + 5, left + width - split - 10, height - 10);
    }

    /** Only show public indicators, never the unturned tiles of the wall. */
    private static int indicators(RiichiView state, int x, boolean riichi) {
        for (int row = riichi ? 1 : 0; row >= 0; row--) {
            var tiles = TableHud.indicators(state, row == 1);
            if (tiles.isEmpty()) continue;
            x -= tiles.size() * 11;
            TableScreen.line(tiles, x, 59, tiles.size() * 11, 11, MahjongVariant.RIICHI);
            centered(format(row == 0 ? "ui.mchjong.dora.short" : "ui.mchjong.ura.short"), x - 14, 63, 24, MUTED);
            x -= 30;
        }
        return x;
    }

    private void rows(RiichiView state, RiichiView.Win win, int x, int y, int width, int height) {
        var rows = ScoreAnnouncements.rows(state, win);
        int visible = Math.max(1, height / 11);
        if (visible < rows.size()) {
            height -= 21;
            visible = Math.max(1, height / 11);
            int pages = Math.ceilDiv(rows.size(), visible);
            page = Math.min(page, pages - 1);
            screen.arrow(x, y + height + 2, 22, Icon.LEFT, () -> page = Math.floorMod(page - 1, pages));
            screen.arrow(x + width - 22, y + height + 2, 22, Icon.RIGHT, () -> page = (page + 1) % pages);
            centered((page + 1) + " / " + pages, x + width / 2, y + height + 6, width - 50, INK);
        } else page = 0;
        int first = page * visible, count = Math.min(visible, rows.size() - first);
        int line = Math.min(16, height / Math.max(1, count));
        int top = y + (height - line * count) / 2;
        var client = Minecraft.getMinecraft();
        var font = client.fontRenderer;
        for (int i = 0; i < count; i++) {
            var row = rows.get(first + i);
            String name = format(row.translationKey());
            if (row.awardId() != null && row.awardId().contains(":")) {
                var award = state.rules().yakuSelection().find(row.awardId());
                name = award == null ? row.awardId() : award.name().get(client.gameSettings.language);
            }
            String value = row.han() > 0 ? format("ui.mchjong.han", row.han()) : "";
            int right = x + width - font.getStringWidth(value);
            int textWidth = Math.min(right - x - 6, font.getStringWidth(name));
            int baseline = top + i * line + (line - 8) / 2;
            centered(name, x + textWidth / 2, baseline, textWidth, INK);
            if (value.isEmpty()) continue;
            for (int dx = x + textWidth + 4; dx < right - 3; dx += 3)
                drawRect(dx, baseline + 6, dx + 1, baseline + 7, 0xffab9c7d);
            font.drawString(value, right, baseline, INK);
        }
    }

    private void total(RiichiView state, RiichiView.Win win, int x, int y, int width, int height) {
        var score = win.score();
        String limit = ScoreAnnouncements.limit(score, win.seat() == state.dealer());
        String summary = score.yakuman() > 0 ? format("ui.mchjong.yakuman", score.yakuman())
            : format("ui.mchjong.han_fu", score.han(), score.fu());
        long points = score.handPoints(win.seat(), state.dealer(), state.rules().players(), win.from() < 0);
        boolean bonuses = winner == 0 && !state.result().equals("nagashi");
        long honba = bonuses ? (long) state.honba() * 100 * (state.rules().players() - 1) : 0;
        long deposits = bonuses && win.seat() < state.deltas().size()
            ? Math.max(0, state.deltas().get(win.seat()) - points - honba) : 0;
        int cx = x + width / 2, textHeight = 24 + (honba > 0 ? 11 : 0) + (deposits > 0 ? 11 : 0);
        int stamp = limit != null ? Math.min(height - textHeight, 56) : 0;
        int line = y + (height - textHeight - stamp) / 2;
        if (stamp > 0) seal(format(ScoreAnnouncements.SUBTITLES.get(limit)), cx, line + stamp / 2, width, stamp);
        line += stamp;
        centered(summary, cx, line + 2, width, INK);
        centered(format("ui.mchjong.points." + (points == 1 ? "one" : "other"), points), cx, line + 14, width, INK);
        if (honba > 0) {
            centered(format("ui.mchjong.result_honba", honba), cx, line + 25, width, INK);
            line += 11;
        }
        if (deposits > 0) centered(format("ui.mchjong.result_deposits", deposits), cx, line + 25, width, INK);
    }
}
