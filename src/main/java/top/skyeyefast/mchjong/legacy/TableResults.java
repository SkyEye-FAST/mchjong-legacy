package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import top.skyeyefast.mchjong.engine.RiichiView;

/** The pages of one settlement for all variants, at the table and in replays. {@link ResultFrame} surrounds them. */
final class TableResults extends Gui {
    /** The order is part of the translation keys. */
    enum Page { HAND, POINTS, MATCH, PAYMENTS, STAKES }

    interface HelpOpener { void open(String title, String description, RuleHelp.Topic topic); }

    private record Hit(int x, int y, int w, int h, Runnable click, String tooltip) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final HelpOpener help;
    private final Runnable finishReadout;
    private final SettlementPoints points = new SettlementPoints();
    private final List<Hit> hits = new ArrayList<>();
    private FontRenderer font;
    private TableResultState view;
    private ResultReadout readout;
    private TileGui tiles;
    private Page page;
    private int left, top, winner, paymentPage;
    private float receiptScale = 1, receiptX, receiptY;

    /** {@code finishReadout} runs when the viewer turns to another winner, which ends the reading of the first one. */
    TableResults(HelpOpener help, Runnable finishReadout) {
        this.help = help;
        this.finishReadout = finishReadout;
    }

    /** Starts over for another hand. */
    void reset() {
        winner = paymentPage = 0;
        readout = null;
        page = null;
        clear();
    }

    /** Forgets the clickable parts while the settlement is not on the screen. */
    void clear() { hits.clear(); }

    int selectedWinner() { return readout != null && !readout.complete() ? readout.winner() : winner; }

    void draw(TableResultState state, Page page, long started, ResultReadout readout, TileGui tiles, ResultFrame.Rect body) {
        font = Minecraft.getMinecraft().fontRenderer;
        view = state;
        this.readout = readout;
        this.tiles = tiles;
        this.page = page;
        left = body.left();
        top = body.top();
        winner = Math.clamp(selectedWinner(), 0, Math.max(0, state.wins().size() - 1));
        hits.clear();
        int width = body.width(), height = body.height();
        if (page == Page.POINTS) {
            // The point changes cache their arrows in screen coordinates.
            int heading = view.wins().isEmpty() ? height < 140 ? 12 : 24 : 0;
            if (heading > 0) big(true, view.heading(), left, top, IVORY, heading / 12, -1);
            points.draw(view, left, top + heading, width, height - heading, started);
            return;
        }
        GlStateManager.pushMatrix();
        GlStateManager.translate(left, top, 0);
        switch (page) {
            case STAKES -> stakes(width, height);
            case PAYMENTS -> payments(width, height);
            case MATCH -> standings(width, height, started);
            default -> hand(width, height);
        }
        GlStateManager.popMatrix();
    }

    private void hand(int width, int height) {
        int from = 0;
        if (view.wins().size() > 1) {
            int span = Math.min(110, width / view.wins().size());
            for (int i = 0; i < view.wins().size(); i++) {
                int choice = i;
                MahjongUi.button(i * span, 2, span - 4, 18, "", i == winner ? Style.SELECTED : Style.DOWN, false);
                var style = i == winner ? Style.SELECTED : Style.DOWN;
                text(view.seats().get(view.wins().get(i).seat()).name(), i * span + 6, faceCenter(2, 18, style), span - 16,
                    style.caption, style == Style.DOWN);
                hits.add(new Hit(left + i * span, top, span - 4, 22, () -> {
                    finishReadout.run();
                    winner = choice;
                }, null));
            }
            from = 26;
        }
        int body = height - from;
        if (view.wins().isEmpty()) {
            int heading = body < 120 ? 12 : 24;
            big(true, view.heading(), 0, from, IVORY, heading / 12, -1);
            if (view.drawWaits().isEmpty()) drawHands(from + heading, width, body - heading);
            else exhaustiveHands(from + heading, width, body - heading);
            return;
        }
        // Shrink the tiles, then tighten the receipt's rows, then shrink the tiles further, before scaling the whole
        // receipt, which would blur the pixel font.
        int maxTile = 30, rowHeight = 13, needed;
        while ((needed = winningHand(false, width, maxTile, rowHeight)) > body) {
            if (maxTile > 20) maxTile -= 2;
            else if (rowHeight > 10) rowHeight--;
            else if (maxTile > 12) maxTile -= 2;
            else break;
        }
        // A frame taller than the hand needs keeps the hand in its middle rather than at the top.
        receiptScale = Math.min(1f, body / (float) Math.max(1, needed));
        receiptX = (width - width * receiptScale) / 2;
        receiptY = from + Math.max(0, (body - needed * receiptScale) / 2);
        GlStateManager.pushMatrix();
        GlStateManager.translate(receiptX, receiptY, 0);
        GlStateManager.scale(receiptScale, receiptScale, 1);
        winningHand(true, width, maxTile, rowHeight);
        GlStateManager.popMatrix();
    }

    /**
     * One winning hand: the winner and how the hand was won with the indicators at their right, the tiles touching on
     * the felt at most {@code maxTile} wide, then the scoring rows {@code rowHeight} apart on a paper receipt at the
     * left and the points and grade seal at the right. Only measures unless {@code paint}; returns the height.
     */
    private int winningHand(boolean paint, int span, int maxTile, int rowHeight) {
        var win = view.wins().get(winner);
        var player = view.seats().get(win.seat());
        boolean named = view.wins().size() == 1, scored = readout == null || readout.scoredAt(winner) >= 0;

        int indicatorWidth = 0;
        if (win.tile() >= 0) {
            int dora = indicators(false, 0, 0, false), ura = indicators(false, 0, 0, true);
            indicatorWidth = dora + (dora > 0 && ura > 0 ? 12 : 0) + ura;
            int x = span - indicatorWidth;
            x += indicators(paint, x, named ? 4 : 0, false) + (dora > 0 && ura > 0 ? 12 : 0);
            indicators(paint, x, named ? 4 : 0, true);
        }
        int textSpan = span - indicatorWidth - (indicatorWidth > 0 ? 12 : 0), y;
        if (named) {
            int face = 26;
            if (paint && player.occupied()) PlayerPortrait.draw(player.id(), player.bot(), player.maid(), player.name(), 1, 1, face, 1);
            big(paint, player.name(), face + 9, 0, IVORY, 2, -1);
            if (paint) text(win.source(), face + 10, 19, textSpan - face - 10, MUTED, true);
            y = 34;
        } else {
            if (paint) text(win.source(), 0, 2, textSpan, MUTED, true);
            y = 16;
        }

        if (win.tile() >= 0 && player.exposed()) {
            var hand = new ArrayList<>(player.hand());
            hand.remove(Integer.valueOf(win.tile()));
            hand.add(win.tile());
            int tileWidth = maxTile;
            while (tileWidth > 5 && handWidth(hand.size(), player, win.seat(), tileWidth, true) > span - 16) tileWidth--;
            // The concealed tiles share the melds' proportions, which are the variant's own. They stand with their
            // body showing below the face, as in the hand on the table.
            var dimensions = TileDimensions.of(player.variant());
            int depth = Math.max(2, tileWidth / 8), raise = raise(player, win.seat(), tileWidth);
            int tileY = y + 6 + raise, separation = separation(tileWidth), x = 8;
            for (int i = 0; i < hand.size(); i++) {
                boolean last = i == hand.size() - 1;
                if (last) x += separation;
                if (paint) tiles.tile(hand.get(i), x, tileY, tileWidth, depth, last, dimensions);
                x += tileWidth;
            }
            if (paint) melds(player, win.seat(), x, tileY, tileWidth, depth);
            y += raise + Math.round(tileWidth * dimensions.ratio()) + depth + 20;
        }

        // The receipt: one ivory slip as the background of all scoring rows, reserved in full from the first frame.
        var rows = win.rows();
        int visible = readout == null ? rows.size() : readout.visibleRows(winner);
        int receiptWidth = span * 56 / 100, from = y;
        boolean subtotal = !win.score().isEmpty();
        int receiptHeight = rows.size() * rowHeight + (subtotal ? 30 : 14);
        if (paint) receipt(0, from, receiptWidth, receiptHeight);
        int rowY = from + 7;
        for (int i = 0; i < rows.size(); i++, rowY += rowHeight)
            if (paint && i < visible) row(rows.get(i), i, rowY, rowHeight, receiptWidth, readout != null && !readout.complete() && i == visible - 1);
        if (paint && subtotal) {
            drawRect(7, rowY + 1, receiptWidth - 7, rowY + 2, 0xff6e604e);
            String total = format("ui.mchjong.total");
            font.drawString(total, 9, rowY + 7, INK);
            if (scored) {
                int start = 9 + font.getStringWidth(total) + 6, available = Math.max(0, receiptWidth - 9 - start);
                int width = Math.min(available, font.getStringWidth(win.score()));
                receiptLine(win.score(), receiptWidth - 9 - width, rowY + 7, width, RED_INK, false);
            }
        }

        // Points as large words; the grade is a seal stamped beside them.
        int pointsX = receiptWidth + 16, column = span - pointsX, pointsScale = 3;
        long gain = win.points() != null ? win.points() : view.delta(win.seat());
        while (pointsScale > 1 && points(false, gain, 0, 0, pointsScale) > column) pointsScale--;
        int pointsWidth = points(false, gain, 0, 0, pointsScale);
        var notes = win.notes();
        var seal = win.grade().isEmpty() ? null : GradeSeal.of(font.getStringWidth(win.grade()), column, pointsWidth);
        int sealTop = from + 8 * pointsScale + (notes.isEmpty() ? 0 : 2 + 11 * notes.size());
        if (paint && scored) {
            points(true, gain, pointsX, from, pointsScale);
            for (int i = 0; i < notes.size(); i++)
                receiptLine(notes.get(i), pointsX, from + 8 * pointsScale + 4 + i * 11, column, MUTED, true);
            if (seal != null && (readout == null || readout.limitVisible(winner))) {
                float impact = readout == null ? 1 : UiMotion.progress(readout.limitShownAt(winner), 240);
                seal(win.grade(), pointsX + seal.x(), sealTop + seal.y(),
                    Math.min(1 + .5f * (1 - UiMotion.easeOutBack(impact)), seal.maxScale()), UiMotion.alpha(impact));
            }
        }
        return Math.max(from + receiptHeight, sealTop + (seal == null ? 4 : seal.height())) + 2;
    }

    private void row(TableResultState.Row row, int index, int y, int height, int width, boolean current) {
        float reveal = readout == null ? 1 : UiMotion.progress(readout.rowShownAt(winner, index), 180);
        if (reveal <= .03f) return;
        var topic = RuleHelp.award(row.awardKey());
        boolean mark = topic != null && TableSettings.get().show(TableSettings.Information.EXPLANATION_MARKS);
        int valueWidth = font.getStringWidth(row.badge()), span = width - 24 - valueWidth - (mark ? 16 : 0);
        int ink = fade(current ? RED_INK : INK, UiMotion.alpha(reveal));
        if (topic == null) receiptLine(row.label(), 9, y, span, ink, false);
        else {
            text(row.label(), 9, y, span, ink, false);
            hits.add(receiptHit(0, y - 2, width, height, () -> help.open(row.label(), topic.description(true), topic),
                RuleHelp.hover(row.label(), row.awardKey())));
        }
        int leader = 9 + Math.min(span, font.getStringWidth(row.label())) + 4;
        if (mark) {
            // Three quarters of the icon's size, so it stays smaller than the row's text.
            GlStateManager.pushMatrix();
            GlStateManager.translate(leader + 4, y + 3, 0);
            GlStateManager.scale(.75f, .75f, 1);
            Icon.HELP.draw(-5, -5, fade(0xff8a7a62, UiMotion.alpha(reveal)));
            GlStateManager.popMatrix();
            leader += 12;
        }
        for (int dot = leader; dot < width - 12 - valueWidth; dot += 3) drawRect(dot, y + 6, dot + 1, y + 7, 0xffd6cbb0);
        text(row.badge(), width - 9 - valueWidth, y, valueWidth, ink, false);
    }

    private Hit receiptHit(int x, int y, int width, int height, Runnable click, String tooltip) {
        return new Hit(left + Math.round(receiptX + x * receiptScale), top + Math.round(receiptY + y * receiptScale),
            Math.max(1, Math.round(width * receiptScale)), Math.max(1, Math.round(height * receiptScale)), click, tooltip);
    }

    /** A line of the scaled receipt; the whole text shows on hover when it had to be cut. */
    private void receiptLine(String value, int x, int y, int span, int color, boolean shadow) {
        text(value, x, y, span, color, shadow);
        if (font.getStringWidth(value) > span) hits.add(receiptHit(x, y, span, 10, null, value));
    }

    /** A line of an unscaled page; the whole text shows on hover when it had to be cut. */
    private void line(String value, int x, int y, int span, int color) {
        text(value, x, y, span, color, true);
        if (font.getStringWidth(value) > span) hits.add(new Hit(left + x, top + y, Math.max(0, span), 10, null, value));
    }

    private void name(int seat, int x, int y, int span) {
        var player = view.seats().get(seat);
        int inset = player.occupied() ? PlayerPortrait.draw(player.id(), player.bot(), player.maid(), player.name(), x, y - 1, 10, 1) : 0;
        line(player.name(), x + inset, y, span - inset, IVORY);
    }

    /**
     * The settlement total in large numerals with its localized unit at half their size; returns the width. The number
     * is located inside the counted text so the unit keeps each language's word order.
     */
    private int points(boolean paint, long gain, int x, int y, int scale) {
        String full = TableHud.pointsText(view.seats().getFirst().variant(), gain), number = Long.toString(gain);
        int at = full.indexOf(number), unitScale = Math.max(1, scale / 2), unitY = y + 8 * (scale - unitScale), cursor = x;
        String prefix = at < 0 ? "" : full.substring(0, at), suffix = at < 0 ? "" : full.substring(at + number.length());
        if (!prefix.isBlank()) cursor += big(paint, prefix.strip(), cursor, unitY, GOLD, unitScale, -1) + 3;
        cursor += number(paint, at < 0 ? full : number, cursor, y, GOLD, scale, -1);
        if (!suffix.isBlank()) cursor += 3 + big(paint, suffix.strip(), cursor + 3, unitY, GOLD, unitScale, -1);
        return cursor - x;
    }

    /** The dora or ura indicators after their label; returns the width, 0 when there are none. */
    private int indicators(boolean paint, int x, int y, boolean ura) {
        var ids = ura ? view.wins().get(winner).ura() : view.wins().get(winner).indicators();
        if (ids.isEmpty()) return 0;
        String label = format(ura ? "ui.mchjong.ura.short" : "ui.mchjong.dora.short");
        int labelWidth = font.getStringWidth(label) + 5;
        if (paint) {
            font.drawStringWithShadow(label, x, y + 8, MUTED);
            for (int i = 0; i < ids.size(); i++)
                tiles.tile(ids.get(i), x + labelWidth + i * 16, y, 16, view.holeWall() ? 2 : 0, false, TileDimensions.LARGE);
        }
        return labelWidth + ids.size() * 16;
    }

    /** Space between the concealed tiles and the winning tile, and before each call. */
    private static int separation(int tileWidth) { return Math.max(3, tileWidth / 4); }

    /** An added kan stacks a tile above the row. */
    private static int raise(TableResultState.Seat player, int owner, int tileWidth) {
        return player.melds().stream().mapToInt(meld -> TileGui.meldRaise(player.layout(meld, owner), tileWidth)).max().orElse(0);
    }

    private static int handWidth(int count, TableResultState.Seat player, int owner, int tileWidth, boolean winningTile) {
        int separation = separation(tileWidth);
        return count * tileWidth + (winningTile ? separation : 0) + player.melds().stream()
            .mapToInt(meld -> TileGui.meldWidth(player.layout(meld, owner), tileWidth) + separation).sum();
    }

    private int row(TableResultState.Seat player, List<Integer> hand, int owner, int x, int y, int tileWidth, int depth,
                    TileDimensions dimensions) {
        for (int tile : hand) {
            tiles.tile(tile, x, y, tileWidth, depth, false, dimensions);
            x += tileWidth;
        }
        return melds(player, owner, x, y, tileWidth, depth);
    }

    private int melds(TableResultState.Seat player, int owner, int x, int y, int tileWidth, int depth) {
        for (var meld : player.melds()) {
            var layout = player.layout(meld, owner);
            x += separation(tileWidth);
            tiles.meld(layout, x, y, tileWidth, depth);
            x += TileGui.meldWidth(layout, tileWidth);
        }
        return x;
    }

    /** Hands and waits share one tile row; the waits stand apart in their own groove, as they float over the table. */
    private void exhaustiveHands(int y, int span, int available) {
        int count = view.seats().size(), row = available / count, height = row - Math.clamp(row - 20, 1, 4);
        int labelWidth = Math.clamp(span / 4, 76, 126);
        for (int seat = 0; seat < count; seat++) {
            var player = view.seats().get(seat);
            var waits = view.drawWaits().get(seat);
            int from = y + seat * row, textY = from + Math.max(1, (height - 20) / 2);
            groove(0, from, span, height, seat == view.viewerSeat(), false);
            name(seat, 8, textY, labelWidth - 14);
            line(player.status(), 8, textY + 11, labelWidth - 14, waits.isEmpty() ? MUTED : POSITIVE);
            if (!player.exposed()) continue;
            var dimensions = TileDimensions.of(player.variant());
            int tileWidth = 22, pad = waits.isEmpty() ? 0 : 3, raise, depth, tileHeight;
            while (true) {
                raise = raise(player, seat, tileWidth);
                depth = Math.max(1, tileWidth / 8);
                tileHeight = Math.round(tileWidth * dimensions.ratio());
                int waitWidth = waits.isEmpty() ? 0 : 10 + waits.size() * tileWidth + 2 * pad;
                if (tileWidth <= 4 || Math.max(raise, pad) + tileHeight + depth + pad <= height - 4
                    && handWidth(player.hand().size(), player, seat, tileWidth, false) + waitWidth <= span - labelWidth - 8) break;
                tileWidth--;
            }
            int tileY = from + (height - raise - tileHeight - depth) / 2 + raise;
            int x = row(player, player.hand(), seat, labelWidth, tileY, tileWidth, depth, dimensions);
            if (waits.isEmpty()) continue;
            groove(x + 10, tileY - pad, waits.size() * tileWidth + 2 * pad, tileHeight + depth + 2 * pad, false, false);
            for (int i = 0; i < waits.size(); i++)
                tiles.tile(waits.get(i), x + 10 + pad + i * tileWidth, tileY, tileWidth, depth, false, dimensions);
        }
    }

    /** The generic no-winner page used by other draws. */
    private void drawHands(int y, int span, int available) {
        int rows = (view.seats().size() + 1) / 2, cardWidth = span / 2, cardHeight = available / rows;
        for (int seat = 0; seat < view.seats().size(); seat++) {
            var player = view.seats().get(seat);
            int cx = seat % 2 * cardWidth, cy = y + seat / 2 * cardHeight;
            groove(cx, cy, cardWidth - 6, cardHeight - 6, seat == view.viewerSeat(), false);
            name(seat, cx + 8, cy + 6, cardWidth - 24);
            line(player.status(), cx + 8, cy + 18, cardWidth - 24, player.exposed() ? POSITIVE : MUTED);
            var hand = player.exposed() ? player.hand() : Collections.<Integer>emptyList();
            if (hand.isEmpty() && player.melds().isEmpty()) continue;
            int tileWidth = Math.clamp((cardHeight - 40) * 2 / 3, 4, 16);
            while (tileWidth > 4 && handWidth(hand.size(), player, seat, tileWidth, false) > cardWidth - 22) tileWidth--;
            row(player, hand, seat, cx + 8, cy + 32, tileWidth, 0, TileDimensions.LARGE);
        }
    }

    /** Payment lines on one groove that takes the page; the wheel turns the pages of a list longer than the groove. */
    private void payments(int width, int height) {
        groove(0, 0, width, height, false, false);
        var payments = view.payments();
        int rows = Math.max(1, (height - 24) / 14), pages = Math.max(1, Math.ceilDiv(payments.size(), rows));
        paymentPage = Math.clamp(paymentPage, 0, pages - 1);
        for (int i = paymentPage * rows; i < Math.min(payments.size(), (paymentPage + 1) * rows); i++)
            line(payments.get(i), 8, 6 + i % rows * 14, width - 16, IVORY);
        if (pages > 1) {
            String label = paymentPage + 1 + " / " + pages;
            font.drawStringWithShadow(label, width - 8 - font.getStringWidth(label), height - 14, MUTED);
        }
    }

    /** Washizu mahjong team stakes before and after the hand, this hand's charges, and any series outcome. */
    private void stakes(int width, int height) {
        var washizu = view.washizu();
        if (washizu == null) return;
        var outcome = washizu.outcome() == RiichiView.Washizu.Outcome.NONE ? List.<String>of()
            : font.listFormattedStringToWidth(format(washizu.outcome() == RiichiView.Washizu.Outcome.DEFENDER
                ? "washizu.mchjong.outcome.defender" : washizu.defenderRemaining() == 0
                ? "washizu.mchjong.outcome.challenger" : "washizu.mchjong.outcome.challenger_survived"), Math.max(40, width - 16));
        int outcomeHeight = 10 + outcome.size() * 10, rows = Math.max(1, washizu.charges().size());
        // Below the title: plaques, the outcome, and a charges groove tall enough for every charge row.
        int below = 52 + (outcome.isEmpty() ? 0 : outcomeHeight + 6) + 21 + 13 * rows;
        int largest = Math.max(washizu.challengerInitial(), washizu.defenderInitial());
        int labelWidth = Math.max(font.getStringWidth(format("washizu.mchjong.stake_before", largest)),
            font.getStringWidth(format("washizu.mchjong.stake_after", largest, largest)));
        boolean compact = (width - 6) / 2 - 12 < labelWidth || 14 + below > height;
        int titleScale = !compact && width >= 340 && 22 + below <= height ? 2 : 1;
        big(true, format("washizu.mchjong.series_hanchan", washizu.hanchan(), washizu.totalHanchan()), 0, 0, IVORY, titleScale, -1);
        int y = 8 * titleScale + (compact ? 4 : 6), gap = compact ? 2 : 6;
        int cardWidth = compact ? width : (width - gap) / 2, cardHeight = compact ? 16 : 46;
        var teams = RiichiView.Washizu.Team.values();
        for (int index = 0; index < teams.length; index++) {
            var team = teams[index];
            boolean challenger = team == RiichiView.Washizu.Team.CHALLENGER;
            int cx = compact ? 0 : index * (cardWidth + gap), cy = compact ? y + index * (cardHeight + gap) : y;
            plaque(cx, cy, cardWidth, cardHeight, view.viewerSeat() >= 0 && challenger == view.viewerSeat() < 2);
            long charged = washizu.charges().stream().filter(charge -> charge.team() == team)
                .mapToLong(RiichiView.Washizu.Charge::amount).sum();
            int initial = challenger ? washizu.challengerInitial() : washizu.defenderInitial();
            int after = challenger ? washizu.challengerRemaining() : washizu.defenderRemaining();
            String before = format("washizu.mchjong.stake_before", after + charged);
            int textY = cy + (compact ? 4 : 6), inner = cardWidth - 12, amountWidth = 0;
            if (charged > 0) {
                String delta = "-" + charged;
                amountWidth = font.getStringWidth(delta) + 4;
                font.drawStringWithShadow(delta, cx + cardWidth - 6 - font.getStringWidth(delta), textY, NEGATIVE);
            }
            if (compact) {
                text(format(challenger ? "washizu.mchjong.stake.challenger" : "washizu.mchjong.stake.defender", after, initial),
                    6, textY, inner - amountWidth, after == 0 ? NEGATIVE : IVORY, true);
                hits.add(new Hit(left + cx, top + cy, cardWidth, cardHeight, null, before));
                continue;
            }
            line(washizuTeam(team), cx + 6, textY, inner - amountWidth, IVORY);
            line(before, cx + 6, y + 19, inner, MUTED);
            line(format("washizu.mchjong.stake_after", after, initial), cx + 6, y + 31, inner, after == 0 ? NEGATIVE : IVORY);
        }
        y += (cardHeight + gap) * (compact ? teams.length : 1);
        if (!outcome.isEmpty()) {
            if (!compact) groove(0, y, width, outcomeHeight, false, false);
            for (int i = 0; i < outcome.size(); i++) font.drawStringWithShadow(outcome.get(i), 8, y + (compact ? 1 : 6) + i * 10, GOLD);
            y += compact ? outcome.size() * 10 + 2 : outcomeHeight + 6;
        }
        groove(0, y, width, height - y, false, false);
        boolean heading = height - y >= 21 + 13 * rows;
        if (heading) line(format("washizu.mchjong.charges_heading"), 8, y + 6, width - 16, MUTED);
        int rowY = y + (heading ? 20 : 4);
        if (washizu.charges().isEmpty()) line(format("washizu.mchjong.charges_none"), 8, rowY, width - 16, MUTED);
        for (var charge : washizu.charges()) {
            if (rowY + 8 > height) break;
            String amount = "-" + charge.amount();
            int amountWidth = font.getStringWidth(amount);
            line(format("washizu.mchjong.charge.entry", washizuTeam(charge.team()),
                format(charge.reason() == RiichiView.Washizu.Reason.DIRECT_TRANSFER
                    ? "washizu.mchjong.charge.direct_transfer" : "washizu.mchjong.charge.end_of_hanchan")),
                8, rowY, width - 24 - amountWidth, IVORY);
            font.drawStringWithShadow(amount, width - 8 - amountWidth, rowY, NEGATIVE);
            rowY += heading ? 13 : 11;
        }
    }

    private static String washizuTeam(RiichiView.Washizu.Team team) {
        return format(team == RiichiView.Washizu.Team.CHALLENGER ? "washizu.mchjong.team.challenger" : "washizu.mchjong.team.defender");
    }

    /**
     * Final standings, one plaque per player in order of rank, first place taller and the viewer's plaque red. The rank,
     * portrait and name stand at the left; the points are large at the right, with Riichi's final result beside them
     * in the gain or loss color.
     */
    private void standings(int span, int available, long started) {
        int count = view.seats().size(), gap = 4, rowY = 0;
        int base = Math.clamp((int) ((available - gap * (count - 1)) / (count + .25f)), 20, 56);
        var order = IntStream.range(0, count).boxed().sorted(Comparator.comparingInt(seat -> view.rank(seat, false))).toList();
        scissor(-1, -1, span + 1, available + 1);
        for (int index = 0; index < count; index++) {
            int seat = order.get(index), rank = view.rank(seat, false);
            var player = view.seats().get(seat);
            int height = index == 0 ? base + base / 4 : base, by = rowY;
            long enterAt = UiMotion.stagger(started, index, UiMotion.STAGGER);
            float enter = UiMotion.progress(enterAt, UiMotion.SLIDE), alpha = UiMotion.alpha(enter), offset = UiMotion.slideOffset(enter, 48);
            rowY += height + gap;
            if (alpha <= .03f) continue;
            GlStateManager.pushMatrix();
            GlStateManager.translate(offset, 0, 0);
            plaque(0, by, span - 2, height - 2, seat == view.viewerSeat(), alpha);
            int scale = height >= 44 ? 4 : height >= 30 ? 3 : 2, face = Math.clamp(height - 14, 10, 36);
            number(true, Integer.toString(rank), 20, by + (height - 8 * scale) / 2, fade(rankColor(rank), alpha), scale, 0);
            if (player.occupied())
                PlayerPortrait.draw(player.id(), player.bot(), player.maid(), player.name(), 42, by + (height - face) / 2, face, alpha);
            float tally = UiMotion.easeOut(UiMotion.progress(enterAt + UiMotion.SLIDE, 600));
            int right = span - 12;
            if (seat < view.finalScores().size()) {
                double result = view.finalScores().get(seat);
                number(true, String.format(Locale.ROOT, "%+.1f", result * tally), right, by + (height - 16) / 2,
                    fade(result > 0 ? POSITIVE : result < 0 ? NEGATIVE : MUTED, alpha), 2, 1);
                right -= number(false, String.format(Locale.ROOT, "%+.1f", result), 0, 0, 0, 2, 1) + 16;
            }
            int pointsWidth = number(false, Long.toString(player.points()), 0, 0, 0, scale, 1);
            number(true, Long.toString(Math.round(player.points() * (double) tally)), right, by + (height - 8 * scale) / 2,
                fade(IVORY, alpha), scale, 1);
            int nameX = 42 + face + 10;
            text(player.name(), nameX, by + (height - 8) / 2, right - pointsWidth - 10 - nameX, fade(IVORY, alpha), true);
            GlStateManager.popMatrix();
            hits.add(new Hit(left + Math.round(offset), top + by, span - Math.round(offset), height, null,
                player.name() + "  " + TableHud.pointsText(player.variant(), player.points())));
        }
        endScissor();
    }

    /** Makes the clickable parts targets of the table screen, which also gives them keyboard focus. */
    void targets(TableScreen screen) {
        for (var hit : hits) if (hit.click() != null) screen.target(hit.x(), hit.y(), hit.w(), hit.h(), hit.click());
    }

    boolean click(int x, int y) {
        for (var hit : hits) if (hit.click() != null && hit.contains(x, y)) {
            MahjongUi.playClick();
            hit.click().run();
            return true;
        }
        return false;
    }

    String tooltip(int x, int y) {
        for (var hit : hits) if (hit.tooltip() != null && hit.contains(x, y)) return hit.tooltip();
        return null;
    }

    boolean scroll(int delta) {
        if (page != Page.PAYMENTS || delta == 0) return false;
        paymentPage = Math.max(0, paymentPage - Integer.signum(delta));
        return true;
    }
}
