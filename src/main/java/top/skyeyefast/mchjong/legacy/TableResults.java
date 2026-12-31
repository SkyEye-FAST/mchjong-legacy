package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiHandAnalyzer;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;
import top.skyeyefast.mchjong.engine.SettlementTiming;
import top.skyeyefast.mchjong.engine.Tile;

/** A client-side receipt and point-change list built from the same projected result as the table. */
final class TableResults extends Gui {
    private final TableScreen screen;
    private final SettlementPoints pointsPage = new SettlementPoints();
    private int winner;
    private int page;
    private int tab;
    private boolean table;
    private long pageStarted;
    private boolean manualTab;
    private SettlementTiming.Stage lastStage;

    TableResults(TableScreen screen) { this.screen = screen; }

    void reset() {
        tab = 0;
        table = false;
        winner = page = 0;
        manualTab = false;
        lastStage = null;
        pageStarted = Minecraft.getSystemTime();
    }

    void showPoints() {
        manualTab = false;
        if (tab != 1) {
            tab = 1;
            pageStarted = Minecraft.getSystemTime();
        }
        table = false;
    }

    private void selectTab(int next) {
        if (tab != next) {
            tab = next;
            pageStarted = Minecraft.getSystemTime();
        }
        manualTab = true;
    }

    void syncTiming(TableView view) {
        var timing = view.settlementTiming();
        if (timing == null) return;
        if (timing.stage() != lastStage) {
            lastStage = timing.stage();
            if (lastStage == SettlementTiming.Stage.POINTS && !manualTab && tab == 0) {
                tab = 1;
                pageStarted = Minecraft.getSystemTime();
            }
        }
    }

    boolean closeTable() {
        if (!table) return false;
        table = false;
        return true;
    }

    int actionWidth() { return Math.min(170, (screen.width - 32) / 2); }

    boolean pointsVisible() { return tab == 1 && !table; }

    /** Keep the table and the receipt in the same container. No gameplay controls run on this page. */
    private void riichi(TableView view, TableView.Game game, RiichiView state) {
        int width = screen.width, height = screen.height;
        var washizu = state.washizu();
        if (view.exitVote() != null || view.standings()) table = false;
        if (!table) {
            if (tab == 1 && !view.standings()) drawRect(0, 0, width, height, 0x50000000);
            else panel(4, 4, width - 8, height - 8);
        }
        int toolbar = screen.toolbar();
        if (!table && !view.standings()) {
            var font = Minecraft.getMinecraft().fontRenderer;
            String detail = format("ui.mchjong.result_page.0"), points = format("ui.mchjong.result_page.1");
            String stakesLabel = format("ui.mchjong.result_page.4");
            int count = washizu != null ? 3 : 2;
            int maxTabW = Math.max(font.getStringWidth(detail), font.getStringWidth(points));
            if (washizu != null) maxTabW = Math.max(maxTabW, font.getStringWidth(stakesLabel));
            int tabWidth = Math.min((toolbar - 24 - (count - 1) * 4) / count, 10 + maxTabW);
            if (washizu != null && tabWidth < font.getStringWidth(stakesLabel) + 8) {
                detail = format("ui.mchjong.result_page.0.short");
                points = format("ui.mchjong.result_page.1.short");
                stakesLabel = format("ui.mchjong.result_page.4.short");
            }
            screen.button(16, 18, tabWidth, detail, tab == 0 ? Style.SELECTED : Style.DOWN, () -> selectTab(0));
            screen.button(20 + tabWidth, 18, tabWidth, points, tab == 1 ? Style.SELECTED : Style.DOWN, () -> selectTab(1));
            if (washizu != null) {
                screen.button(24 + 2 * tabWidth, 18, tabWidth, stakesLabel, tab == 2 ? Style.SELECTED : Style.DOWN, () -> selectTab(2));
            } else if (tab == 2) tab = 0;
            if (tab == 1) pointsPage.draw(screen, view, game, state, pageStarted, screen.renderer.controller.settings.animations);
            else if (tab == 2 && washizu != null) stakes(washizu, 16, 46, width - 32, height - 92);
            else if (!state.wins().isEmpty()) hand(view, game, state);
            else {
                if (I18n.hasKey("result.mchjong." + state.result()))
                    centered(format("result.mchjong." + state.result()), width / 2, 44, width - 32, IVORY);
                scores(view, game, 56);
            }
        } else if (view.standings()) {
            centered(format("ui.mchjong.result_page.2"), (16 + toolbar) / 2, 22, toolbar - 20, IVORY);
            int top = 46;
            if (washizu != null) {
                stakes(washizu, 16, top, width - 32, 34);
                top += 40;
            }
            scores(view, game, top);
        }
        if (view.exitVote() != null || view.standings()) return;
        int available = width - 32 - actionWidth() - 6;
        boolean calculator = !game.calculations().isEmpty();
        String label = format("calculator.mchjong.open");
        int button = Math.min(100, calculator ? (available - 6) * 55 / 100 : available);
        screen.button(16, height - 36, button, format(table ? "ui.mchjong.view_results" : "ui.mchjong.view_table"),
            Style.TILE, () -> table = !table);
        if (calculator) screen.button(22 + button, height - 36,
            Math.min(available - button - 6, Minecraft.getMinecraft().fontRenderer.getStringWidth(label) + 11),
            label, Style.TILE, screen::openCalculator);
    }

    private void stakes(RiichiView.Washizu washizu, int x, int y, int width, int height) {
        int half = (width - 6) / 2;
        int challengerCharged = 0, defenderCharged = 0;
        for (var charge : washizu.charges()) {
            if (charge.team() == RiichiView.Washizu.Team.CHALLENGER) challengerCharged += charge.amount();
            else defenderCharged += charge.amount();
        }
        int cardH = Math.min(44, height);
        plaque(x, y, half, cardH, false);
        centered(format("washizu.mchjong.team.challenger"), x + half / 2, y + 5, half - 8, GOLD);
        if (cardH >= 38) {
            centered(format("washizu.mchjong.stake_before", washizu.challengerRemaining() + challengerCharged),
                x + half / 2, y + 17, half - 8, MUTED);
            centered(format("washizu.mchjong.stake_after", washizu.challengerRemaining(), washizu.challengerInitial()),
                x + half / 2, y + 29, half - 8, IVORY);
        } else {
            centered(format("washizu.mchjong.stake_after", washizu.challengerRemaining(), washizu.challengerInitial()),
                x + half / 2, y + 18, half - 8, IVORY);
        }
        int rx = x + half + 6, rw = width - half - 6;
        plaque(rx, y, rw, cardH, false);
        centered(format("washizu.mchjong.team.defender"), rx + rw / 2, y + 5, rw - 8, GOLD);
        if (cardH >= 38) {
            centered(format("washizu.mchjong.stake_before", washizu.defenderRemaining() + defenderCharged),
                rx + rw / 2, y + 17, rw - 8, MUTED);
            centered(format("washizu.mchjong.stake_after", washizu.defenderRemaining(), washizu.defenderInitial()),
                rx + rw / 2, y + 29, rw - 8, IVORY);
        } else {
            centered(format("washizu.mchjong.stake_after", washizu.defenderRemaining(), washizu.defenderInitial()),
                rx + rw / 2, y + 18, rw - 8, IVORY);
        }
        int row = y + cardH + 8;
        if (row + 12 <= y + height) {
            centered(format("washizu.mchjong.charges_heading"), x + width / 2, row, width - 8, GOLD);
            row += 12;
            if (washizu.charges().isEmpty()) {
                centered(format("washizu.mchjong.charges_none"), x + width / 2, row, width - 8, MUTED);
                row += 12;
            } else {
                for (var charge : washizu.charges()) {
                    if (row + 12 > y + height) break;
                    String team = format(charge.team() == RiichiView.Washizu.Team.CHALLENGER
                        ? "washizu.mchjong.team.challenger" : "washizu.mchjong.team.defender");
                    String reason = format(charge.reason() == RiichiView.Washizu.Reason.DIRECT_TRANSFER
                        ? "washizu.mchjong.charge.direct_transfer" : "washizu.mchjong.charge.end_of_hanchan");
                    centered(format("washizu.mchjong.charge.entry", team, reason) + "   -" + charge.amount(),
                        x + width / 2, row, width - 8, MUTED);
                    row += 12;
                }
            }
        }
        if (washizu.outcome() != RiichiView.Washizu.Outcome.NONE && row + 12 <= y + height) {
            String outcomeKey = washizu.outcome() == RiichiView.Washizu.Outcome.DEFENDER
                ? "washizu.mchjong.outcome.defender"
                : washizu.defenderRemaining() == 0 ? "washizu.mchjong.outcome.challenger"
                    : "washizu.mchjong.outcome.challenger_survived";
            centered(format(outcomeKey), x + width / 2, row + 4, width - 8, GOLD);
        }
    }

    void draw(TableView view, TableView.Game game) {
        syncTiming(view);
        var riichi = view.riichi();
        if (riichi != null && screen.renderer.live()) {
            riichi(view, game, riichi);
            return;
        }
        String title = "settings.mchjong.info.results";
        if (view.standings()) title = "ui.mchjong.result_page.2";
        else if (riichi != null && I18n.hasKey("result.mchjong." + riichi.result())) title = "result.mchjong." + riichi.result();
        else if ("sichuan".equals(view.variant())) {
            if (game.exhaustiveDraw()) title = "sichuan.mchjong.exhaustive";
            else if (game.winners().size() >= 3) title = "sichuan.mchjong.three_winners";
        }
        centered(format(title), screen.width / 2 + 12, 14, screen.width - 208, IVORY);
        var bills = view.scoreBills();
        boolean hasDetails = view.taiwanBill() != null || !bills.isEmpty();
        boolean showTabs = !view.standings() && (hasDetails || !view.settlementTransfers().isEmpty());
        if (showTabs) {
            int half = Math.min(140, screen.width / 2 - 14);
            screen.button(screen.width / 2 - half - 2, 35, half, format("ui.mchjong.result_page.0"),
                tab == 0 ? Style.SELECTED : Style.DOWN, () -> selectTab(0));
            screen.button(screen.width / 2 + 2, 35, half, format("ui.mchjong.result_page.1"),
                tab == 1 ? Style.SELECTED : Style.DOWN, () -> selectTab(1));
            if (tab == 0 && hasDetails) {
                if (view.taiwanBill() != null) taiwan(game, view.taiwanBill());
                else chineseBill(view, game, bills);
                return;
            }
            if (tab == 1 && !view.settlementTransfers().isEmpty()) {
                pointsPage.draw(screen, view, game, view.settlementTransfers(), List.of(), true,
                    pageStarted, screen.renderer.controller.settings.animations);
                return;
            }
        }
        scores(view, game, showTabs ? 58 : 32);
    }

    private void scores(TableView view, TableView.Game game, int top) {
        var variant = MahjongVariant.valueOf(view.variant().toUpperCase(Locale.ROOT));
        int count = game.seats().size();
        var order = new ArrayList<Integer>(count);
        for (int i = 0; i < count; i++) order.add(i);
        var riichi = view.riichi();
        boolean ranked = view.standings() && riichi != null && riichi.finalRanks().size() == count;
        if (ranked && riichi != null) order.sort(Comparator.comparingInt(riichi.finalRanks()::get));
        var font = Minecraft.getMinecraft().fontRenderer;
        var noteLines = new ArrayList<String>();
        if (!view.standings() && !view.billNotes().isEmpty()) {
            for (var note : view.billNotes()) {
                noteLines.addAll(font.listFormattedStringToWidth(formatNote(note), screen.width - 36));
            }
        }
        int noteHeight = noteLines.isEmpty() ? 0 : Math.min(44, noteLines.size() * 10 + 6);
        int row = (screen.height - top - (screen.renderer.live() ? 42 : 33) - noteHeight) / count;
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
            if (ranked && riichi != null) {
                int rank = riichi.finalRanks().get(i);
                centered(format("ui.mchjong.rank", rank), 114, mid - 10, 36, rankColor(rank));
            } else if (i == game.dealer()) TableScreen.tile(Tile.id(Tile.EAST, 0, false), 101, mid - 12, 8, variant);
            centered(Long.toString(seat.points()), 43, mid + 2, 49, IVORY);
            if (!view.standings() && i < game.deltas().size()) {
                long delta = game.deltas().get(i);
                centered((delta > 0 ? "+" : "") + delta, 88, mid + 2, 39, deltaColor(delta));
            }
            if (ranked && riichi != null && riichi.finalScores().size() == count) {
                String score = String.format(Locale.ROOT, "%+.1f", riichi.finalScores().get(i));
                centered(format("ui.mchjong.final_score", score), 102, mid + 2, 60, GOLD);
            } else if (!view.standings() && riichi != null && riichi.exhaustiveDraw()) {
                centered(format(seat.exposed() ? "ui.mchjong.tenpai" : "ui.mchjong.noten"), 122, mid + 2, 24,
                    seat.exposed() ? POSITIVE : MUTED);
            } else if (!view.standings() && i < view.drawStatuses().size()) {
                String statusKey = view.drawStatuses().get(i);
                int statusColor = statusKey.endsWith(".won") ? GOLD
                    : statusKey.endsWith(".ready") ? POSITIVE
                    : statusKey.contains("flower_pig") ? NEGATIVE : MUTED;
                centered(format(statusKey), 116, mid + 2, 42, statusColor);
            } else if (won) centered(format("action.mchjong.win"), 122, mid + 2, 24, GOLD);
            int size = Math.min(23, (row - 10) * 2 / 3);
            int endX = SeatTiles.draw(seat, i, view.viewer(), count, view.variant(),
                138, mid - size * 3 / 4, screen.width - 156, size, true);
            if (!view.standings() && riichi != null && riichi.exhaustiveDraw() && seat.exposed()
                && seat.hand().stream().noneMatch(t -> t < 0)) {
                var waits = RiichiHandAnalyzer.waits(seat.hand(), seat.melds()).stream()
                    .filter(k -> !riichi.rules().sanma() || k == 0 || k >= 8)
                    .map(k -> Tile.id(k, 0, false)).toList();
                int ws = Math.max(8, Math.min(12, size * 2 / 3));
                int wx = endX + 6;
                int wy = mid - Math.round(ws * TileDimensions.LARGE.ratio()) / 2;
                if (!waits.isEmpty() && wx + waits.size() * ws <= screen.width - 18) {
                    for (int tile : waits) {
                        TableHud.riichiTile(screen.renderer.appearance(), tile, wx, wy, ws, 1, true);
                        wx += ws;
                    }
                }
            } else if (!view.standings() && i < view.drawWaits().size() && !view.drawWaits().get(i).isEmpty()) {
                var waits = view.drawWaits().get(i);
                int ws = Math.max(8, Math.min(12, size * 2 / 3));
                int wx = endX + 6;
                int wy = mid - Math.round(ws * TileDimensions.LARGE.ratio()) / 2;
                if (wx + waits.size() * ws <= screen.width - 18) {
                    for (int tile : waits) {
                        TableScreen.tile(tile, wx, wy, ws, variant);
                        outline(wx, wy, ws - 1, Math.round(ws * 1.5f) - 1, GOLD);
                        wx += ws;
                    }
                }
            }
        }
        if (!noteLines.isEmpty()) {
            int notesTop = top + count * row;
            int boxHeight = noteHeight - 2;
            groove(12, notesTop, screen.width - 24, boxHeight, false, false);
            int ny = notesTop + 3;
            for (String line : noteLines) {
                if (ny + 10 > notesTop + boxHeight) break;
                centered(line, screen.width / 2, ny, screen.width - 36, GOLD);
                ny += 10;
            }
        }
    }

    private void hand(TableView view, TableView.Game game, RiichiView state) {
        int count = state.wins().size();
        winner = Math.min(winner, count - 1);
        var win = state.wins().get(winner);
        var seat = game.seats().get(win.seat());
        int width = Math.min(540, screen.width - 32), left = (screen.width - width) / 2;
        int right = left + width, x = left;
        var rows = rows(state, win);
        boolean exposed = win.tile() >= 0 && seat.exposed();
        boolean compact = screen.height < 260;
        int size = Math.min(width / 19, Math.clamp((screen.height - 155) / 8, 11, 20));
        int header = compact ? 42 : 46;
        if (count > 1) {
            screen.arrow(x, header + 3, 20, Icon.LEFT, () -> { winner = Math.floorMod(winner - 1, count); page = 0; });
            screen.arrow(right - 20, header + 3, 20, Icon.RIGHT, () -> { winner = (winner + 1) % count; page = 0; });
            x += 24;
            right -= 24;
        }
        int end = exposed ? indicators(state, right, header + 4, state.seats().get(win.seat()).riichi(), right - x - 94) : right;
        String source = win.from() < 0 ? format("result.mchjong." + state.result())
            : format("ui.mchjong.ron_from", screen.name(win.from()));
        int portrait = compact ? 23 : 26;
        RoomLobby.portrait(view.members().get(win.seat()), x + 1, header + 1, portrait);
        String name = screen.name(win.seat()) + (count > 1 ? "   " + (winner + 1) + "/" + count : "");
        x += portrait + 9;
        big(name, x, header, end - x - 5, IVORY, 2);
        big(source, x + 1, header + (compact ? 17 : 19), end - x - 6, MUTED, 1);

        int top = header + (compact ? 33 : 40);
        if (exposed) {
            var hand = new ArrayList<>(seat.hand());
            hand.remove(Integer.valueOf(win.tile()));
            var appearance = screen.renderer.appearance();
            boolean washizu = state.rules().holeWall();
            int start = left + 8;
            if (seat.melds().isEmpty() && seat.extras().isEmpty()) {
                for (int tile : hand) {
                    TableHud.riichiTile(appearance, tile, start, top, size, 2, false, washizu && state.rules().glassTile(tile));
                    start += size;
                }
                start += Math.max(3, size / 4);
            } else {
                var display = new TableView.Seat(seat.points(), hand, seat.melds(), seat.extras(), List.of());
                start = SeatTiles.draw(display, win.seat(), view.viewer(), game.seats().size(), view.variant(),
                    start, top, width - size - 18, size, true);
            }
            TableHud.riichiTile(appearance, win.tile(), start, top, size, 2, true, washizu && state.rules().glassTile(win.tile()));
            top += Math.round(size * TileDimensions.LARGE.ratio()) + 2 + (compact ? 10 : 15);
        }
        int height = screen.height - 46 - top, paper = width * 56 / 100;
        var score = win.score();
        boolean subtotal = score.yakuman() == 0;
        int receiptPadding = subtotal ? 30 : 12;
        int paperHeight = Math.min(height, rows.size() * 10 + receiptPadding);
        receipt(left, top, paper, paperHeight);
        lines(rows, left + 9, top + 6, paper - 18, paperHeight - receiptPadding);
        if (subtotal) subtotal(score, left, top + paperHeight - 22, paper);
        int paperY = top;
        withAsciiNumbers(() -> total(state, win, left + paper + 16, paperY, width - paper - 16, height));
    }

    private void subtotal(top.skyeyefast.mchjong.engine.HandScore score, int left, int y, int paper) {
        drawRect(left + 7, y, left + paper - 7, y + 1, 0xffb4a684);
        var font = Minecraft.getMinecraft().fontRenderer;
        String total = format("ui.mchjong.total");
        int labelWidth = Math.min(font.getStringWidth(total), paper / 3);
        centered(total, left + 9 + labelWidth / 2, y + 6, labelWidth, INK);
        String summary = format("ui.mchjong.han_fu", score.han(), score.fu());
        withAsciiNumbers(() -> {
            int span = Math.min(font.getStringWidth(summary), paper - labelWidth - 24);
            float scale = span / (float) Math.max(1, font.getStringWidth(summary));
            GlStateManager.pushMatrix();
            GlStateManager.translate(left + paper - 10 - span, y + 6, 0);
            GlStateManager.scale(scale, scale, 1);
            font.drawString(summary, 0, 0, 0xffb02921);
            GlStateManager.popMatrix();
        });
    }

    /** Only show public indicators, never the unturned tiles of the wall. */
    private int indicators(RiichiView state, int x, int y, boolean riichi, int space) {
        var dora = TableHud.indicators(state, false);
        var ura = riichi ? TableHud.indicators(state, true) : List.<Integer>of();
        int labels = (dora.isEmpty() ? 0 : 24) + (ura.isEmpty() ? 0 : 38);
        int size = Math.clamp((space - labels) / Math.max(1, dora.size() + ura.size()), 6, 16);
        for (int row = 1; row >= 0; row--) {
            var tiles = row == 0 ? dora : ura;
            if (tiles.isEmpty()) continue;
            x -= tiles.size() * size;
            for (int i = 0; i < tiles.size(); i++)
                TableHud.riichiTile(screen.renderer.appearance(), tiles.get(i), x + i * size, y, size, 0, false);
            int label = row == 0 ? 18 : 26;
            centered(format(row == 0 ? "ui.mchjong.dora.short" : "ui.mchjong.ura.short"),
                x - 6 - label / 2, y + Math.round(size * .65f) - 3, label, MUTED);
            x -= label + (row == 0 ? 6 : 18);
        }
        return x;
    }

    static int big(String text, int x, int y, int available, int color, float size) {
        if (available <= 0 || text.isEmpty()) return 0;
        var font = Minecraft.getMinecraft().fontRenderer;
        int width = Math.max(1, font.getStringWidth(text));
        float scale = Math.min(size, available / (float) width);
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        GlStateManager.scale(scale, scale, 1);
        font.drawStringWithShadow(text, 0, 0, color);
        GlStateManager.popMatrix();
        return Math.round(width * scale);
    }

    private record Line(String name, String value) {}

    private void chineseBill(TableView view, TableView.Game game, List<TableView.ScoreBill> bills) {
        int count = bills.size();
        winner = Math.min(winner, count - 1);
        var bill = bills.get(winner);
        var variant = MahjongVariant.valueOf(view.variant().toUpperCase(Locale.ROOT));
        int width = Math.min(540, screen.width - 24), left = (screen.width - width) / 2;
        int headerLeft = left, headerRight = left + width;
        if (count > 1) {
            screen.arrow(headerLeft, 56, 20, Icon.LEFT, () -> { winner = Math.floorMod(winner - 1, count); page = 0; });
            screen.arrow(headerRight - 20, 56, 20, Icon.RIGHT, () -> { winner = (winner + 1) % count; page = 0; });
            headerLeft += 24;
            headerRight -= 24;
        }
        int span = headerRight - headerLeft;
        String title = screen.name(bill.winner()) + (count > 1 ? "  " + (winner + 1) + "/" + count : "");
        String source = bill.fromSeat() >= 0
            ? format(bill.sourceKey(), screen.name(bill.fromSeat()))
            : format(bill.sourceKey());
        centered(title, headerLeft + span / 4, 60, span / 2 - 4, GOLD);
        centered(source, headerLeft + 3 * span / 4, 60, span / 2 - 4, IVORY);
        int top = 74;
        var winnerSeat = game.seats().get(bill.winner());
        if (bill.winTile() >= 0 && !winnerSeat.hand().isEmpty()) {
            var hand = new ArrayList<>(winnerSeat.hand());
            hand.remove(Integer.valueOf(bill.winTile()));
            var display = new TableView.Seat(winnerSeat.points(), hand, winnerSeat.melds(), winnerSeat.extras(), List.of());
            int size = Math.min(18, Math.max(10, (width - 24) / Math.max(14, hand.size() + 4)));
            int endX = SeatTiles.draw(display, bill.winner(), view.viewer(), game.seats().size(), view.variant(),
                left + 8, top, width - size - 20, size, true);
            TableScreen.tile(bill.winTile(), endX + 4, top, size, variant);
            outline(endX + 4, top, size - 1, Math.round(size * 1.5f) - 1, GOLD);
            top += Math.round(size * 1.5f) + 6;
        }
        int height = screen.height - 36 - top, split = left + width * 2 / 3;
        receipt(left, top, width, height);
        drawRect(split, top + 7, split + 1, top + height - 7, 0xffb4a684);
        var rows = bill.rows().stream().map(r -> new Line(
            format(r.key()) + r.suffix(),
            r.valueKey() == null ? (r.valueArg() == 0 ? "" : Integer.toString(r.valueArg()))
                : format(r.valueKey(), r.valueArg()))).toList();
        lines(rows, left + 8, top + 6, split - left - 16, height - 12);
        int colW = width / 3 - 10;
        int cx = split + width / 6, cy = top + (view.billNotes().isEmpty() ? height / 2 : Math.min(height / 3, 28));
        String totalText = "sichuan.mchjong.fan_value".equals(bill.totalKey())
            ? format(bill.totalKey(), bill.totalArg(), bill.totalArg2())
            : format(bill.totalKey(), bill.totalArg());
        centered(totalText, cx, cy - 11, colW, INK);
        long gain = bill.winner() < game.deltas().size() ? game.deltas().get(bill.winner()) : 0;
        centered(TableHud.pointsText(variant, gain), cx, cy + 2, colW, INK);
        if (!view.billNotes().isEmpty()) {
            var font = Minecraft.getMinecraft().fontRenderer;
            int ny = cy + 16;
            for (var note : view.billNotes()) {
                String formatted = formatNote(note);
                for (String wrapped : font.listFormattedStringToWidth(formatted, colW)) {
                    if (ny + 10 > top + height - 4) break;
                    centered(wrapped, cx, ny, colW, 0xff5a4a38);
                    ny += 10;
                }
            }
        }
    }

    private String formatNote(TableView.BillNote note) {
        return switch (note.key()) {
            case "mcr.mchjong.penalty" -> format(note.key(), screen.name(note.seatA()), note.amount());
            case "hong_kong.mchjong.liability_payment", "hong_kong.mchjong.payment" -> {
                String pts = format(note.amount() == 1 ? "hong_kong.mchjong.points.one" : "hong_kong.mchjong.points.other", note.amount());
                yield format(note.key(), screen.name(note.seatA()), screen.name(note.seatB()), pts);
            }
            case "zung_jung.mchjong.split_payment" ->
                format(note.key(), TableHud.pointsText(null, note.amount()));
            case "zung_jung.mchjong.responsible_payment" ->
                format(note.key(), screen.name(note.seatA()), TableHud.pointsText(null, note.amount()));
            default -> format(note.key());
        };
    }

    private void taiwan(TableView.Game game, TableView.TaiwanBill bill) {
        int width = Math.min(540, screen.width - 24), left = (screen.width - width) / 2;
        String method = bill.supplier() == null ? format("calculator.mchjong.field.method.self_draw")
            : format("calculator.mchjong.taiwan.field.method.discard") + ": " + screen.name(bill.supplier());
        centered(screen.name(bill.winner()), left + width / 4, 64, width / 2 - 4, GOLD);
        centered(method, left + 3 * width / 4, 64, width / 2 - 4, IVORY);
        int top = 82, height = screen.height - 36 - top, split = left + width * 2 / 3;
        receipt(left, top, width, height);
        drawRect(split, top + 7, split + 1, top + height - 7, 0xffb4a684);
        String language = Minecraft.getMinecraft().gameSettings.language;
        var rows = bill.awards().stream().map(a -> new Line(a.custom() == null
            ? format(AwardPanel.nativeKey(a.id())) : a.custom().get(language), format("taiwan.mchjong.tai", a.tai()))).toList();
        lines(rows, left + 8, top + 6, split - left - 16, height - 12);
        int cx = split + width / 6, cy = top + height / 2;
        String total = bill.rawTai() == bill.tai() ? format("taiwan.mchjong.tai", bill.tai())
            : bill.rawTai() + " → " + format("taiwan.mchjong.tai", bill.tai());
        centered(total, cx, cy - 11, width / 3 - 10, INK);
        long gain = game.deltas().get(bill.winner());
        centered(TableHud.pointsText(MahjongVariant.TAIWAN, gain), cx, cy + 2, width / 3 - 10, INK);
    }

    private List<Line> rows(RiichiView state, RiichiView.Win win) {
        var language = Minecraft.getMinecraft().gameSettings.language;
        return ScoreAnnouncements.rows(state, win).stream().map(row -> {
            String name = format(row.translationKey());
            if (row.awardId() != null && row.awardId().contains(":")) {
                var award = state.rules().yakuSelection().find(row.awardId());
                name = award == null ? row.awardId() : award.name().get(language);
            }
            return new Line(name, row.han() > 0 ? format("ui.mchjong.han", row.han()) : "");
        }).toList();
    }

    private void lines(List<Line> rows, int x, int y, int width, int height) {
        int visible = Math.max(1, height / 10);
        if (visible < rows.size()) {
            height -= 21;
            visible = Math.max(1, height / 10);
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
            String name = row.name(), value = row.value();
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
        String grade = CalculatorReceipt.riichiGrade(score, win.seat() == state.dealer());
        long points = score.handPoints(win.seat(), state.dealer(), state.rules().players(), win.from() < 0);
        boolean bonuses = winner == 0 && !state.result().equals("nagashi");
        long honba = bonuses ? (long) state.honba() * 100 * (state.rules().players() - 1) : 0;
        long deposits = bonuses && win.seat() < state.deltas().size()
            ? Math.max(0, state.deltas().get(win.seat()) - points - honba) : 0;
        String unit = format("ui.mchjong.points." + (points == 1 ? "one" : "other"), "").trim();
        var font = Minecraft.getMinecraft().fontRenderer;
        int notes = (honba > 0 ? 11 : 0) + (deposits > 0 ? 11 : 0);
        int unitWidth = Math.min(width / 3, font.getStringWidth(unit));
        int size = Math.min(3, Math.max(2, (height - notes - 42) / 8));
        int number = big(Long.toString(points), x, y, width - unitWidth - 4, GOLD, size);
        big(unit, x + number + 3, y + 8 * (size - 1), unitWidth, GOLD, 1);
        int line = y + size * 8 + 4;
        if (honba > 0) {
            big(format("ui.mchjong.result_honba", honba), x, line, width, MUTED, 1);
            line += 11;
        }
        if (deposits > 0) {
            big(format("ui.mchjong.result_deposits", deposits), x, line, width, MUTED, 1);
            line += 11;
        }
        int stamp = Math.min(52, y + height - line - 2);
        if (grade != null && stamp > 0) {
            int center = Math.clamp(number + unitWidth, width / 2, width * 2 / 3);
            seal(grade, x + center, line + stamp / 2 + 2,
                2 * Math.min(center, width - center), stamp);
        }
    }
}
