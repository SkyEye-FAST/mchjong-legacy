package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.SettlementTiming;
import top.skyeyefast.mchjong.engine.Tile;

/** Unified framed settlement renderer shared by live tables and replay screens across all six variants. */
final class TableResults extends Gui {
    enum Page { HAND, POINTS, MATCH, PAYMENTS, STAKES }

    private record Hit(int x, int y, int w, int h, Runnable click, String tooltip) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final TableScreen screen;
    private final SettlementPoints pointsPage = new SettlementPoints();
    private final List<Hit> replayHits = new ArrayList<>();
    private SettlementPresentation presentation;
    private TableResultState liveState;
    private String liveKey;
    private int winner;
    private int rowPage;
    private int paymentPage;
    private int paymentPages = 1;
    private boolean expanded = true;
    private long revealUntil;
    private String hoveredTip;
    private TableSettings cachedSettings;

    TableResults(TableScreen screen) { this.screen = screen; }

    void reset() {
        presentation = null;
        liveState = null;
        liveKey = null;
        winner = rowPage = paymentPage = 0;
        expanded = true;
        revealUntil = 0;
        hoveredTip = null;
    }

    boolean expanded() { return expanded; }
    boolean revealing() { return revealUntil != 0 && Minecraft.getSystemTime() < revealUntil; }
    int selectedWinner() { return winner; }
    int actionWidth() { return Math.min(170, (screen.width - 32) / 2); }
    boolean pointsVisible() {
        return expanded && presentation != null && presentation.page() == Page.POINTS;
    }

    boolean closeTable() {
        if (expanded) return false;
        expanded = true;
        return true;
    }

    private void ensureLive(TableView view, TableView.Game game, TableAudio audio) {
        String key = view.incarnation() + ":" + game.handNumber() + ":" + view.viewer() + ":" + game.winners().size()
            + ":" + view.standings() + ":" + view.variant();
        if (liveState == null || !key.equals(liveKey)) {
            boolean freshHand = liveKey == null || !liveKey.startsWith(view.incarnation() + ":" + game.handNumber() + ":");
            liveState = TableResultState.fromLive(view, game, screen::name);
            liveKey = key;
            long now = Minecraft.getSystemTime();
            if (freshHand || presentation == null) {
                var readout = new ResultReadout(liveState, now);
                if (!screen.renderer.controller.settings.animations || view.standings()) readout.finish(now);
                presentation = new SettlementPresentation(readout, liveState.wins().isEmpty(), now);
                boolean drawReveal = view.riichi() != null && view.riichi().exhaustiveDraw() && !view.standings();
                revealUntil = drawReveal ? now + SettlementTiming.DRAW_REVEAL_TICKS * 50L : 0;
                expanded = revealUntil == 0;
                winner = rowPage = paymentPage = 0;
                audio.stopVoices();
            }
        }
    }

    void tick(TableView view, TableAudio audio) {
        if (view == null || !view.settlement() || view.exitVote() != null) return;
        var game = view.game();
        if (game == null) return;
        ensureLive(view, game, audio);
        long now = Minecraft.getSystemTime();
        if (revealUntil != 0 && now >= revealUntil) {
            revealUntil = 0;
            expanded = true;
            presentation.showDraw(now);
        }
        var readout = presentation.readout();
        if (!readout.complete() && revealUntil == 0 && expanded && presentation.page() == Page.HAND) {
            var event = readout.tick(now, audio.isSpeaking(now));
            if (event != null) {
                audio.onReadoutEvent(event, view, liveState);
                if (event.stage() == ResultReadout.Stage.NEXT_WINNER) {
                    winner = Math.clamp(event.winner(), 0, Math.max(0, liveState.wins().size() - 1));
                    rowPage = 0;
                }
            }
        }
        presentation.tick(view.settlementTiming(), revealUntil != 0, now,
            () -> screen.choose(TableNetwork.Kind.NEXT, view.matchDecision(), 1));
    }

    void scroll(int delta) {
        if (delta == 0 || paymentPages <= 1) return;
        if (presentation != null && presentation.page() == Page.PAYMENTS) {
            paymentPage = Math.clamp(paymentPage - Integer.signum(delta), 0, paymentPages - 1);
        }
    }

    void drawLive(TableView view, TableView.Game game, TableAudio audio) {
        ensureLive(view, game, audio);
        hoveredTip = null;
        boolean showResults = screen.renderer.controller.settings.show(TableSettings.Information.RESULTS);
        int width = screen.width, height = screen.height;
        if (view.exitVote() != null) expanded = false;
        if (!showResults) {
            expanded = false;
            int toolbarLeft = screen.toolbar();
            screen.renderer.hud(toolbarLeft);
            if (view.exitVote() == null) primaryAction(view, height - 36);
            return;
        }
        boolean framed = expanded && view.exitVote() == null;
        if (framed) {
            paintPanel(width, height, presentation.page());
        }
        int toolbarLeft = screen.toolbar();
        if (!framed) {
            screen.renderer.hud(toolbarLeft);
            if (view.riichi() != null && view.riichi().exhaustiveDraw()) {
                renderDrawRevealWaits(view, game);
            }
            if (view.exitVote() == null) {
                int y = height - 36;
                String label = format("ui.mchjong.view_results");
                int bw = Math.min(100, Math.max(60, Minecraft.getMinecraft().fontRenderer.getStringWidth(label) + 14));
                screen.button(16, y, bw, label, Style.TILE, () -> {
                    revealUntil = 0;
                    expanded = true;
                    presentation.showDraw(Minecraft.getSystemTime());
                });
                if (screen.canPay()) {
                    String drawerText = screen.drawerLabel();
                    int dw = Math.min(100, Minecraft.getMinecraft().fontRenderer.getStringWidth(drawerText) + 14);
                    screen.button(22 + bw, y, dw, drawerText, Style.TILE, screen::openDrawer);
                }
                primaryAction(view, y);
            }
            return;
        }
        var pages = pages(liveState, view.standings());
        if (!pages.contains(presentation.page())) {
            presentation.select(pages.getFirst(), Minecraft.getSystemTime(), audio::stopVoices, () -> {});
        }
        int bodyTop = drawTabs(pages, toolbarLeft - 4, 16, 16, presentation.page(), page -> {
            presentation.select(page, Minecraft.getSystemTime(), audio::stopVoices,
                () -> screen.choose(TableNetwork.Kind.NEXT, view.matchDecision(), 1));
            rowPage = paymentPage = 0;
        });
        int bodyHeight = height - 36 - bodyTop - 6;
        boolean animated = screen.renderer.controller.settings.animations;
        boolean showMarks = screen.renderer.controller.settings.show(TableSettings.Information.EXPLANATION_MARKS);
        drawBody(liveState, presentation.page(), 16, bodyTop, width - 32, bodyHeight,
            presentation.readout(), presentation.pageStarted(), animated, showMarks,
            screen.renderer.appearance(), TileFaces.of(MahjongVariant.valueOf(view.variant().toUpperCase(Locale.ROOT)), screen.renderer.appearance()),
            screen.mouseXPosition(), screen.mouseYPosition(), true, null,
            (title, desc, topic) -> openLiveHelp(title, desc, topic),
            next -> { winner = next; rowPage = 0; },
            nextPage -> rowPage = nextPage,
            nextPay -> paymentPage = nextPay);

        if (view.exitVote() == null) {
            int y = height - 36;
            int actionW = actionWidth();
            int avail = width - 32 - actionW - 6;
            boolean hasCalc = !game.calculations().isEmpty();
            String calcLabel = format("calculator.mchjong.open");
            int viewW = Math.min(100, hasCalc ? (avail - 6) * 55 / 100 : avail);
            screen.button(16, y, viewW, format("ui.mchjong.view_table"), Style.TILE, () -> expanded = false);
            int nextX = 22 + viewW;
            if (hasCalc) {
                int cw = Math.min(avail - viewW - 6, Minecraft.getMinecraft().fontRenderer.getStringWidth(calcLabel) + 12);
                screen.button(nextX, y, cw, calcLabel, Style.TILE, () -> {
                    int idx = Math.clamp(winner, 0, game.calculations().size() - 1);
                    screen.openCalculator(idx);
                });
                nextX += cw + 6;
            }
            if (screen.canPay()) {
                String drawerText = screen.drawerLabel();
                int dw = Math.min(Math.max(40, width - 16 - actionW - 6 - nextX),
                    Minecraft.getMinecraft().fontRenderer.getStringWidth(drawerText) + 12);
                if (dw >= 40) screen.button(nextX, y, dw, drawerText, Style.TILE, screen::openDrawer);
            }
            primaryAction(view, y);
        }
        if (hoveredTip != null) screen.hint(hoveredTip);
    }

    private void openLiveHelp(String title, String desc, RuleHelp.Topic topic) {
        Runnable back = () -> screen.archive(null);
        screen.archive(new TableHelpPage(title, desc, topic, back,
            target -> screen.archive(new ManualPage(back, target))));
    }

    private void primaryAction(TableView view, int y) {
        for (var control : view.controls()) {
            if (control.name().equals("return_to_lobby")) {
                int span = actionWidth();
                screen.button(screen.width - 16 - span, y, span,
                    format("action.mchjong.return_to_lobby"), Style.PRIMARY,
                    () -> screen.choose(TableNetwork.Kind.ROOM, view.roomDecision(), control.index()));
                return;
            }
        }
        int span = actionWidth();
        int bx = screen.width - 16 - span;
        var timing = view.settlementTiming();
        boolean skipped = timing != null && view.viewer() >= 0 && (timing.skipped() & (1 << view.viewer())) != 0;
        if (skipped) {
            screen.button(bx, y, span, format("ui.mchjong.confirmed"), Style.DISABLED, () -> {});
        } else {
            String caption = SettlementPresentation.action(timing, view.finished(), false);
            screen.button(bx, y, span, caption, Style.PRIMARY, () -> {
                long now = Minecraft.getSystemTime();
                presentation.skip(now, screen.audio::stopVoices,
                    () -> screen.choose(TableNetwork.Kind.NEXT, view.matchDecision(), 1),
                    () -> screen.choose(TableNetwork.Kind.NEXT, view.matchDecision(), 0));
            });
        }
    }

    private void renderDrawRevealWaits(TableView view, TableView.Game game) {
        var riichi = view.riichi();
        if (riichi == null || !riichi.exhaustiveDraw()) return;
        int count = game.seats().size();
        boolean immersive = screen.renderer.controller.immersive();
        var occupied = new ArrayList<RiichiDrawReveal.Rect>();
        occupied.add(new RiichiDrawReveal.Rect(0, 0, screen.width, 32));
        occupied.add(new RiichiDrawReveal.Rect(0, screen.height - 44, screen.width, 44));
        var bounds = new RiichiDrawReveal.Rect[count];
        for (int seat = 0; seat < count; seat++) {
            bounds[seat] = immersive ? screen.renderer.immersiveHandBounds(seat)
                : screen.renderer.seatedHandBounds(seat, screen.width, screen.height);
            if (bounds[seat] != null) occupied.add(bounds[seat]);
        }
        var appearance = screen.renderer.appearance();
        for (int seat = 0; seat < count; seat++) {
            var s = game.seats().get(seat);
            if (!s.exposed() || bounds[seat] == null) continue;
            var waits = RiichiDrawReveal.waits(true, s.hand(), s.melds(), riichi.rules().sanma());
            int center = bounds[seat].left() + bounds[seat].width() / 2;
            RiichiDrawReveal.render(appearance, waits, center, bounds[seat].top(), screen.width, screen.height, occupied);
        }
    }

    /** Renders a replay settlement frame inside {@link ReplayScreen} using the exact same layout. */
    void drawReplay(TableResultState state, Page activePage, long pageStarted, boolean standings,
                    int width, int height, int top, int footerY, int rightLimit,
                    TileFaces faces, int mx, int my,
                    IntConsumer onTab, IntConsumer onWinner, Runnable onViewTable,
                    Runnable onCalculator, Runnable onPrimary, String primaryLabel, boolean showCalc,
                    HelpOpener openHelp) {
        replayHits.clear();
        hoveredTip = null;
        paintPanel(width, height, activePage);
        var availPages = pages(state, standings);
        var page = availPages.contains(activePage) ? activePage : availPages.getFirst();
        var font = Minecraft.getMinecraft().fontRenderer;
        int tabX = 16;
        int maxTabW = 0;
        for (var p : availPages) maxTabW = Math.max(maxTabW, font.getStringWidth(tabLabel(p)));
        int span = Math.max(24, rightLimit - tabX);
        int tabW = Math.min(10 + maxTabW, (span - (availPages.size() - 1) * 4) / availPages.size());
        boolean compact = false;
        for (var p : availPages) {
            if (p != Page.PAYMENTS && tabW < font.getStringWidth(shortTabLabel(p)) + 8) { compact = true; break; }
        }
        for (int i = 0; i < availPages.size(); i++) {
            var p = availPages.get(i);
            String label = compact ? shortTabLabel(p) : tabLabel(p);
            int bx = tabX + i * (tabW + 4);
            boolean hover = mx >= bx && mx < bx + tabW && my >= top && my < top + 19;
            button(bx, top, tabW, 19, label, p == page ? Style.SELECTED : Style.DOWN, hover);
            replayHits.add(new Hit(bx, top, tabW, 19, () -> onTab.accept(p.ordinal()), null));
        }
        int bodyTop = top + 24;
        int bodyHeight = Math.max(40, footerY - bodyTop - 6);
        if (cachedSettings == null) cachedSettings = new TableSettings();
        boolean animated = cachedSettings.animations;
        boolean showMarks = cachedSettings.show(TableSettings.Information.EXPLANATION_MARKS);
        drawBody(state, page, 16, bodyTop, width - 32, bodyHeight,
            null, pageStarted, animated, showMarks, TableAppearance.EMPTY, faces,
            mx, my, false, replayHits, openHelp,
            next -> { winner = next; rowPage = 0; onWinner.accept(next); },
            nextPage -> rowPage = nextPage,
            nextPay -> paymentPage = nextPay);

        int actionW = Math.min(150, (width - 32) / 2);
        int avail = width - 32 - actionW - 6;
        int viewW = Math.min(100, showCalc ? (avail - 6) * 55 / 100 : avail);
        boolean vHover = mx >= 16 && mx < 16 + viewW && my >= footerY && my < footerY + 19;
        button(16, footerY, viewW, 19, format("ui.mchjong.view_table"), Style.TILE, vHover);
        replayHits.add(new Hit(16, footerY, viewW, 19, onViewTable, format("ui.mchjong.view_table") + " (H)"));
        if (showCalc) {
            String calcLabel = format("calculator.mchjong.open");
            int cw = Math.min(avail - viewW - 6, font.getStringWidth(calcLabel) + 12);
            boolean cHover = mx >= 22 + viewW && mx < 22 + viewW + cw && my >= footerY && my < footerY + 19;
            button(22 + viewW, footerY, cw, 19, calcLabel, Style.TILE, cHover);
            replayHits.add(new Hit(22 + viewW, footerY, cw, 19, onCalculator, null));
        }
        int px = width - 16 - actionW;
        boolean pHover = mx >= px && mx < px + actionW && my >= footerY && my < footerY + 19;
        button(px, footerY, actionW, 19, primaryLabel, Style.PRIMARY, pHover);
        replayHits.add(new Hit(px, footerY, actionW, 19, onPrimary, null));
    }

    boolean clickReplay(int x, int y) {
        for (var hit : replayHits) {
            if (hit.contains(x, y)) {
                MahjongUi.playClick();
                hit.click().run();
                return true;
            }
        }
        return false;
    }

    String hoveredTip() { return hoveredTip; }

    @FunctionalInterface
    interface HelpOpener {
        void open(String title, String description, RuleHelp.Topic topic);
    }

    static List<Page> pages(TableResultState state, boolean standings) {
        var list = new ArrayList<Page>();
        list.add(Page.HAND);
        list.add(Page.POINTS);
        if (state.washizu() != null) list.add(Page.STAKES);
        if (standings) list.add(Page.MATCH);
        if (!state.payments().isEmpty()) list.add(Page.PAYMENTS);
        return list;
    }

    static String tabLabel(Page page) {
        return format("ui.mchjong.result_page." + page.ordinal());
    }

    static String shortTabLabel(Page page) {
        return page == Page.PAYMENTS ? tabLabel(page)
            : format("ui.mchjong.result_page." + page.ordinal() + ".short");
    }

    private static void paintPanel(int width, int height, Page page) {
        if (page == Page.POINTS) drawRect(0, 0, width, height, 0x50000000);
        else panel(4, 4, width - 8, height - 8);
    }

    private int drawTabs(List<Page> pages, int rightLimit, int left, int y, Page current, java.util.function.Consumer<Page> onSelect) {
        var font = Minecraft.getMinecraft().fontRenderer;
        int maxW = 0;
        for (var p : pages) maxW = Math.max(maxW, font.getStringWidth(tabLabel(p)));
        int avail = Math.max(pages.size(), rightLimit - left - (pages.size() - 1) * 4);
        int tabW = Math.max(1, Math.min(10 + maxW, avail / pages.size()));
        boolean useShort = false;
        for (var p : pages) {
            if (p != Page.PAYMENTS && tabW < font.getStringWidth(shortTabLabel(p)) + 8) {
                useShort = true;
                break;
            }
        }
        int ty = y;
        if (useShort) {
            ty = y + 22;
            tabW = Math.max(1, Math.min(10 + maxW, (screen.width - 32 - (pages.size() - 1) * 4) / pages.size()));
        }
        for (int i = 0; i < pages.size(); i++) {
            var p = pages.get(i);
            String label = useShort ? shortTabLabel(p) : tabLabel(p);
            screen.button(left + i * (tabW + 4), ty, tabW, label, p == current ? Style.SELECTED : Style.DOWN,
                () -> onSelect.accept(p));
        }
        return ty + 28;
    }

    private void drawBody(TableResultState state, Page page, int x, int y, int width, int height,
                          ResultReadout readout, long pageStarted, boolean animated, boolean showMarks,
                          TableAppearance appearance, TileFaces faces, int mx, int my,
                          boolean live, List<Hit> hits, HelpOpener openHelp,
                          IntConsumer onWinner, IntConsumer onRowPage, IntConsumer onPaymentPage) {
        switch (page) {
            case POINTS -> pointsPage.draw(state, x, y, width, height, pageStarted, animated);
            case MATCH -> drawStandings(state, x, y, width, height, pageStarted, animated, mx, my);
            case PAYMENTS -> drawPayments(state, x, y, width, height, live, hits, mx, my, onPaymentPage);
            case STAKES -> drawStakes(state, x, y, width, height);
            case HAND -> {
                if (state.wins().isEmpty()) {
                    centered(state.heading(), x + width / 2, y + 2, width, IVORY);
                    if (!state.drawWaits().isEmpty()) drawExhaustiveHands(state, x, y + 16, width, height - 16, appearance, faces);
                    else drawGenericHands(state, x, y + 16, width, height - 16, appearance, faces);
                } else {
                    drawWinningHand(state, x, y, width, height, readout, animated, showMarks, appearance, faces,
                        mx, my, live, hits, openHelp, onWinner, onRowPage);
                }
            }
        }
    }

    private void drawPayments(TableResultState state, int x, int y, int width, int height,
                              boolean live, List<Hit> hits, int mx, int my, IntConsumer onPaymentPage) {
        groove(x, y, width, height, false, false);
        var font = Minecraft.getMinecraft().fontRenderer;
        var list = state.payments();
        int rows = Math.max(1, (height - 26) / 13);
        paymentPages = Math.max(1, Math.ceilDiv(list.size(), rows));
        paymentPage = Math.clamp(paymentPage, 0, paymentPages - 1);
        int start = paymentPage * rows;
        int end = Math.min(list.size(), start + rows);
        int ry = y + 7;
        for (int i = start; i < end; i++) {
            String line = font.trimStringToWidth(list.get(i), width - 16);
            font.drawStringWithShadow(line, x + 8, ry, IVORY);
            ry += 13;
        }
        if (paymentPages > 1) {
            int fy = y + height - 22;
            String label = (paymentPage + 1) + " / " + paymentPages;
            centered(label, x + width / 2, fy + 6, width - 60, MUTED);
            int prevTarget = Math.floorMod(paymentPage - 1, paymentPages);
            int nextTarget = (paymentPage + 1) % paymentPages;
            if (live) {
                screen.arrow(x + 8, fy, 22, Icon.LEFT, () -> onPaymentPage.accept(prevTarget));
                screen.arrow(x + width - 30, fy, 22, Icon.RIGHT, () -> onPaymentPage.accept(nextTarget));
            } else {
                boolean pH = mx >= x + 8 && mx < x + 30 && my >= fy && my < fy + 19;
                boolean nH = mx >= x + width - 30 && mx < x + width - 8 && my >= fy && my < fy + 19;
                iconButton(x + 8, fy, 22, 19, Icon.LEFT, Style.TILE, pH);
                iconButton(x + width - 30, fy, 22, 19, Icon.RIGHT, Style.TILE, nH);
                hits.add(new Hit(x + 8, fy, 22, 19, () -> onPaymentPage.accept(prevTarget), null));
                hits.add(new Hit(x + width - 30, fy, 22, 19, () -> onPaymentPage.accept(nextTarget), null));
            }
        }
    }

    private void drawStakes(TableResultState state, int x, int y, int width, int height) {
        var washizu = state.washizu();
        if (washizu == null) return;
        var font = Minecraft.getMinecraft().fontRenderer;
        int curY = y;
        String series = format("washizu.mchjong.series_hanchan", washizu.hanchan(), washizu.totalHanchan());
        int titleScale = width >= 340 && height >= 130 ? 2 : 1;
        big(series, x, curY, width, IVORY, titleScale);
        curY += 8 * titleScale + 6;
        int largest = Math.max(washizu.challengerInitial(), washizu.defenderInitial());
        int labelW = Math.max(font.getStringWidth(format("washizu.mchjong.stake_before", largest)),
            font.getStringWidth(format("washizu.mchjong.stake_after", largest, largest)));
        boolean compact = (width - 6) / 2 - 12 < labelW || height - (curY - y) < 88;
        int gap = compact ? 2 : 6;
        int cardW = compact ? width : (width - gap) / 2;
        int cardH = compact ? 16 : 44;
        var teams = RiichiView.Washizu.Team.values();
        for (int i = 0; i < teams.length; i++) {
            var team = teams[i];
            boolean own = team == RiichiView.Washizu.Team.CHALLENGER
                ? state.viewerSeat() == 0 || state.viewerSeat() == 1
                : state.viewerSeat() == 2 || state.viewerSeat() == 3;
            int cx = compact ? x : x + i * (cardW + gap);
            int cy = compact ? curY + i * (cardH + gap) : curY;
            plaque(cx, cy, cardW, cardH, own);
            long charged = 0;
            for (var charge : washizu.charges()) if (charge.team() == team) charged += charge.amount();
            int initial = team == RiichiView.Washizu.Team.CHALLENGER ? washizu.challengerInitial() : washizu.defenderInitial();
            int after = team == RiichiView.Washizu.Team.CHALLENGER ? washizu.challengerRemaining() : washizu.defenderRemaining();
            String teamName = format(team == RiichiView.Washizu.Team.CHALLENGER
                ? "washizu.mchjong.team.challenger" : "washizu.mchjong.team.defender");
            if (charged > 0) {
                String delta = "-" + charged;
                font.drawStringWithShadow(delta, cx + cardW - 6 - font.getStringWidth(delta), cy + (compact ? 4 : 6), NEGATIVE);
            }
            if (compact) {
                String line = format(team == RiichiView.Washizu.Team.CHALLENGER
                    ? "washizu.mchjong.stake.challenger" : "washizu.mchjong.stake.defender", after, initial);
                font.drawStringWithShadow(font.trimStringToWidth(line, cardW - 44), cx + 6, cy + 4, after == 0 ? NEGATIVE : IVORY);
            } else {
                font.drawStringWithShadow(font.trimStringToWidth(teamName, cardW - 44), cx + 6, cy + 6, GOLD);
                font.drawStringWithShadow(format("washizu.mchjong.stake_before", after + charged), cx + 6, cy + 18, MUTED);
                font.drawStringWithShadow(format("washizu.mchjong.stake_after", after, initial), cx + 6, cy + 30,
                    after == 0 ? NEGATIVE : IVORY);
            }
        }
        curY += (cardH + gap) * (compact ? teams.length : 1);
        if (washizu.outcome() != RiichiView.Washizu.Outcome.NONE) {
            String key = washizu.outcome() == RiichiView.Washizu.Outcome.DEFENDER
                ? "washizu.mchjong.outcome.defender"
                : washizu.defenderRemaining() == 0 ? "washizu.mchjong.outcome.challenger"
                    : "washizu.mchjong.outcome.challenger_survived";
            var lines = font.listFormattedStringToWidth(format(key), Math.max(40, width - 16));
            int outcomeH = 8 + lines.size() * 10;
            if (!compact) groove(x, curY, width, outcomeH, false, false);
            for (int i = 0; i < lines.size(); i++) {
                font.drawStringWithShadow(lines.get(i), x + 8, curY + (compact ? 1 : 5) + i * 10, GOLD);
            }
            curY += outcomeH + (compact ? 2 : 6);
        }
        int chargesH = Math.max(20, y + height - curY);
        groove(x, curY, width, chargesH, false, false);
        int ry = curY + 6;
        if (chargesH >= 32) {
            font.drawStringWithShadow(format("washizu.mchjong.charges_heading"), x + 8, ry, MUTED);
            ry += 13;
        }
        if (washizu.charges().isEmpty()) {
            font.drawStringWithShadow(format("washizu.mchjong.charges_none"), x + 8, ry, MUTED);
        } else {
            for (var charge : washizu.charges()) {
                if (ry + 10 > curY + chargesH) break;
                String amount = "-" + charge.amount();
                int aw = font.getStringWidth(amount);
                String team = format(charge.team() == RiichiView.Washizu.Team.CHALLENGER
                    ? "washizu.mchjong.team.challenger" : "washizu.mchjong.team.defender");
                String reason = format(charge.reason() == RiichiView.Washizu.Reason.DIRECT_TRANSFER
                    ? "washizu.mchjong.charge.direct_transfer" : "washizu.mchjong.charge.end_of_hanchan");
                String entry = font.trimStringToWidth(format("washizu.mchjong.charge.entry", team, reason), width - 24 - aw);
                font.drawStringWithShadow(entry, x + 8, ry, IVORY);
                font.drawStringWithShadow(amount, x + width - 8 - aw, ry, NEGATIVE);
                ry += 12;
            }
        }
    }

    private void drawStandings(TableResultState state, int x, int y, int width, int height,
                               long started, boolean animated, int mx, int my) {
        int count = state.seats().size();
        var order = new ArrayList<Integer>(count);
        for (int i = 0; i < count; i++) order.add(i);
        order.sort(Comparator.comparingInt(seat -> state.rank(seat, false)));
        int gap = 4;
        int base = Math.clamp((int) ((height - gap * (count - 1)) / (count + 0.25f)), 20, 56);
        int rowY = y;
        long now = Minecraft.getSystemTime();
        var font = Minecraft.getMinecraft().fontRenderer;
        for (int i = 0; i < count; i++) {
            int seat = order.get(i);
            var player = state.seats().get(seat);
            int rank = state.rank(seat, false);
            int rowH = i == 0 ? base + base / 4 : base;
            float enter = animated ? SettlementPoints.progress(now, started + i * 60L, 220L) : 1f;
            float tally = animated ? SettlementPoints.easeOut(SettlementPoints.progress(now, started + i * 60L + 220L, 600L)) : 1f;
            float slide = animated ? (1f - SettlementPoints.easeOut(enter)) * 48f : 0f;
            int by = rowY;
            rowY += rowH + gap;
            if (enter <= 0.03f) continue;
            GlStateManager.pushMatrix();
            GlStateManager.translate(slide, 0, 0);
            plaque(x, by, width, rowH - 2, seat == state.viewerSeat());
            int scale = rowH >= 44 ? 4 : rowH >= 30 ? 3 : 2;
            big(Integer.toString(rank), x + 16, by + (rowH - 8 * scale) / 2, 24, rankColor(rank), scale);
            int face = Math.clamp(rowH - 14, 10, 36), faceX = x + 40;
            if (player.occupied()) {
                RoomLobby.portrait(player.id(), player.bot(), player.maid(), player.name(),
                    faceX, by + (rowH - face) / 2, face);
            }
            int right = x + width - 12;
            if (seat < state.finalScores().size()) {
                double finalScore = state.finalScores().get(seat);
                String text = String.format(Locale.ROOT, "%+.1f", finalScore * tally);
                int w = font.getStringWidth(String.format(Locale.ROOT, "%+.1f", finalScore)) * 2;
                int color = finalScore > 0 ? POSITIVE : finalScore < 0 ? NEGATIVE : MUTED;
                big(text, right - font.getStringWidth(text) * 2, by + (rowH - 16) / 2, w, color, 2);
                right -= w + 14;
            }
            String ptsText = Long.toString(Math.round(player.points() * (double) tally));
            int ptsW = Math.min(width / 3, font.getStringWidth(Long.toString(player.points())) * scale);
            big(ptsText, right - font.getStringWidth(ptsText) * Math.min(scale, ptsW / Math.max(1, font.getStringWidth(ptsText))),
                by + (rowH - 8 * scale) / 2, ptsW, IVORY, scale);
            int nameX = faceX + face + 10;
            String trimmed = font.trimStringToWidth(player.name(), Math.max(10, right - ptsW - 10 - nameX));
            font.drawStringWithShadow(trimmed, nameX, by + (rowH - 8) / 2, IVORY);
            GlStateManager.popMatrix();
            if (mx >= x && mx < x + width && my >= by && my < by + rowH) {
                hoveredTip = player.name() + "  " + TableHud.pointsText(player.variant(), player.points());
            }
        }
    }

    private void drawExhaustiveHands(TableResultState state, int x, int y, int width, int height,
                                     TableAppearance appearance, TileFaces faces) {
        int count = state.seats().size();
        int row = Math.max(20, height / count);
        int cardH = row - Math.clamp(row - 20, 1, 4);
        int labelW = Math.clamp(width / 4, 76, 126);
        var font = Minecraft.getMinecraft().fontRenderer;
        for (int seat = 0; seat < count; seat++) {
            var player = state.seats().get(seat);
            int top = y + seat * row;
            groove(x, top, width, cardH, seat == state.viewerSeat(), false);
            int textY = top + Math.max(1, (cardH - 18) / 2);
            font.drawStringWithShadow(font.trimStringToWidth(player.name(), labelW - 12), x + 8, textY, IVORY);
            font.drawStringWithShadow(font.trimStringToWidth(player.status(), labelW - 12), x + 8, textY + 10, player.statusColor());
            if (!player.exposed()) continue;
            var waits = seat < state.drawWaits().size() ? state.drawWaits().get(seat) : List.<Integer>of();
            int size = Math.min(20, Math.max(6, (cardH - 6) * 2 / 3));
            var viewSeat = new TableView.Seat(player.points(), player.hand(), player.melds(), player.extras(), List.of());
            int tx = SeatTiles.draw(viewSeat, seat, state.viewerSeat(), count, player.variant().key(),
                x + labelW, top + (cardH - Math.round(size * 1.5f)) / 2,
                width - labelW - (waits.isEmpty() ? 10 : waits.size() * Math.min(12, size) + 22), size, true);
            if (!waits.isEmpty()) {
                int ws = Math.max(6, Math.min(12, size));
                int wy = top + (cardH - Math.round(ws * 1.5f)) / 2;
                int wx = tx + 8;
                groove(wx - 2, wy - 2, waits.size() * ws + 4, Math.round(ws * 1.5f) + 4, false, false);
                for (int tile : waits) {
                    if (player.variant() == MahjongVariant.RIICHI) {
                        TableHud.riichiTile(appearance, tile, wx, wy, ws, 1, false, state.holeWall() && state.glassTile().test(tile));
                    } else {
                        drawTile(faces, tile, wx, wy, ws);
                    }
                    wx += ws;
                }
            }
        }
    }

    private void drawGenericHands(TableResultState state, int x, int y, int width, int height,
                                  TableAppearance appearance, TileFaces faces) {
        int count = state.seats().size();
        int cols = 2, rows = Math.ceilDiv(count, 2);
        int cw = width / cols, ch = height / rows;
        var font = Minecraft.getMinecraft().fontRenderer;
        for (int seat = 0; seat < count; seat++) {
            var player = state.seats().get(seat);
            int cx = x + (seat % cols) * cw, cy = y + (seat / cols) * ch;
            groove(cx, cy, cw - 6, ch - 6, seat == state.viewerSeat(), false);
            font.drawStringWithShadow(font.trimStringToWidth(player.name(), cw - 20), cx + 8, cy + 6, IVORY);
            font.drawStringWithShadow(font.trimStringToWidth(player.status(), cw - 20), cx + 8, cy + 17, player.statusColor());
            if (player.exposed() && (!player.hand().isEmpty() || !player.melds().isEmpty())) {
                int size = Math.max(5, Math.min(16, (ch - 38) * 2 / 3));
                var viewSeat = new TableView.Seat(player.points(), player.hand(), player.melds(), player.extras(), List.of());
                SeatTiles.draw(viewSeat, seat, state.viewerSeat(), count, player.variant().key(),
                    cx + 8, cy + 30, cw - 22, size, true);
            }
        }
    }

    private void drawWinningHand(TableResultState state, int x, int y, int width, int height,
                                 ResultReadout readout, boolean animated, boolean showMarks,
                                 TableAppearance appearance, TileFaces faces, int mx, int my,
                                 boolean live, List<Hit> hits, HelpOpener openHelp,
                                 IntConsumer onWinner, IntConsumer onRowPage) {
        int count = state.wins().size();
        winner = Math.clamp(winner, 0, count - 1);
        var win = state.wins().get(winner);
        var player = state.seats().get(win.seat());
        var font = Minecraft.getMinecraft().fontRenderer;
        int left = x, right = x + width;
        if (count > 1) {
            int prev = Math.floorMod(winner - 1, count);
            int next = (winner + 1) % count;
            if (live) {
                screen.arrow(left, y + 3, 20, Icon.LEFT, () -> onWinner.accept(prev));
                screen.arrow(right - 20, y + 3, 20, Icon.RIGHT, () -> onWinner.accept(next));
            } else {
                boolean pH = mx >= left && mx < left + 20 && my >= y + 3 && my < y + 22;
                boolean nH = mx >= right - 20 && mx < right && my >= y + 3 && my < y + 22;
                iconButton(left, y + 3, 20, 19, Icon.LEFT, Style.TILE, pH);
                iconButton(right - 20, y + 3, 20, 19, Icon.RIGHT, Style.TILE, nH);
                hits.add(new Hit(left, y + 3, 20, 19, () -> onWinner.accept(prev), null));
                hits.add(new Hit(right - 20, y + 3, 20, 19, () -> onWinner.accept(next), null));
            }
            left += 24;
            right -= 24;
        }
        int indEnd = win.tile() >= 0 && player.exposed() && (!win.indicators().isEmpty() || !win.ura().isEmpty())
            ? drawIndicators(appearance, win.indicators(), win.ura(), right, y + 3, Math.max(0, right - left - 100))
            : right;
        int faceSize = 24;
        if (player.occupied()) {
            RoomLobby.portrait(player.id(), player.bot(), player.maid(), player.name(), left + 1, y + 1, faceSize);
        }
        int tx = left + faceSize + 8;
        String title = player.name() + (count > 1 ? "   " + (winner + 1) + "/" + count : "");
        big(title, tx, y, Math.max(20, indEnd - tx - 4), IVORY, 2);
        big(win.source(), tx, y + 18, Math.max(20, indEnd - tx - 4), MUTED, 1);

        int curY = y + 32;
        if (win.tile() >= 0 && player.exposed() && !player.hand().isEmpty()) {
            var hand = new ArrayList<>(player.hand());
            hand.remove(Integer.valueOf(win.tile()));
            int size = Math.min(width / 19, Math.clamp((height - 110) / 8, 10, 19));
            var viewSeat = new TableView.Seat(player.points(), hand, player.melds(), player.extras(), List.of());
            int endX = SeatTiles.draw(viewSeat, win.seat(), state.viewerSeat(), state.seats().size(),
                player.variant().key(), x + 6, curY, width - size - 18, size, true);
            int wx = endX + Math.max(3, size / 4);
            if (player.variant() == MahjongVariant.RIICHI) {
                TableHud.riichiTile(appearance, win.tile(), wx, curY, size, 2, true, state.holeWall() && state.glassTile().test(win.tile()));
            } else {
                drawTile(faces, win.tile(), wx, curY, size);
                outline(wx, curY, size - 1, Math.round(size * 1.5f) - 1, GOLD);
            }
            curY += Math.round(size * 1.5f) + 8;
        }
        int bodyH = Math.max(24, y + height - curY);
        int paperW = width * 56 / 100;
        var rows = win.rows();
        boolean hasSubtotal = !win.score().isEmpty();
        int padBottom = hasSubtotal ? 26 : 10;
        int paperH = Math.min(bodyH, rows.size() * 11 + padBottom + 6);
        receipt(x, curY, paperW, paperH);

        int visible = readout == null ? rows.size() : readout.visibleRows(winner);
        boolean scored = readout == null || readout.scoredAt(winner) >= 0;
        boolean limitVisible = readout == null || readout.limitVisible(winner);
        int maxLines = Math.max(1, (paperH - padBottom - 8) / 11);
        int pages = Math.max(1, Math.ceilDiv(rows.size(), maxLines));
        if (pages > 1) {
            maxLines = Math.max(1, (paperH - padBottom - 26) / 11);
            pages = Math.max(1, Math.ceilDiv(rows.size(), maxLines));
        }
        rowPage = Math.clamp(rowPage, 0, pages - 1);
        int first = rowPage * maxLines, last = Math.min(rows.size(), first + maxLines);
        int ry = curY + 6;
        for (int i = first; i < last; i++) {
            var row = rows.get(i);
            if (i < visible) {
                boolean current = readout != null && !readout.complete() && i == visible - 1;
                int ink = current ? 0xffb02921 : INK;
                boolean hasHelp = RuleHelp.award(row.awardKey()) != null;
                boolean mark = hasHelp && showMarks;
                int bw = font.getStringWidth(row.badge());
                int labelSpan = Math.max(10, paperW - 20 - bw - (mark ? 12 : 0));
                String trimmed = font.trimStringToWidth(row.label(), labelSpan);
                int tw = font.getStringWidth(trimmed);
                font.drawString(trimmed, x + 8, ry, ink);
                int leaderStart = x + 8 + tw + 4;
                if (mark) {
                    font.drawString("?", leaderStart, ry, 0xff8a7a62);
                    leaderStart += 10;
                }
                if (!row.badge().isEmpty()) {
                    for (int dx = leaderStart; dx < x + paperW - 10 - bw; dx += 3) {
                        drawRect(dx, ry + 6, dx + 1, ry + 7, 0xffab9c7d);
                    }
                    font.drawString(row.badge(), x + paperW - 8 - bw, ry, ink);
                }
                if (hasHelp) {
                    var topic = RuleHelp.award(row.awardKey());
                    String tip = RuleHelp.hover(row.label(), row.awardKey());
                    Runnable open = () -> openHelp.open(row.label(), topic.description(true), topic);
                    if (mx >= x + 4 && mx < x + paperW - 4 && my >= ry - 1 && my < ry + 10) hoveredTip = tip;
                    if (live) screen.target(x + 4, ry - 1, paperW - 8, 11, open);
                    else hits.add(new Hit(x + 4, ry - 1, paperW - 8, 11, open, tip));
                }
            }
            ry += 11;
        }
        if (pages > 1) {
            int fy = curY + paperH - padBottom - 18;
            int prevP = Math.floorMod(rowPage - 1, pages);
            int nextP = (rowPage + 1) % pages;
            centered((rowPage + 1) + " / " + pages, x + paperW / 2, fy + 5, paperW - 52, INK);
            if (live) {
                screen.arrow(x + 8, fy, 20, Icon.LEFT, () -> onRowPage.accept(prevP));
                screen.arrow(x + paperW - 28, fy, 20, Icon.RIGHT, () -> onRowPage.accept(nextP));
            } else {
                boolean pH = mx >= x + 8 && mx < x + 28 && my >= fy && my < fy + 19;
                boolean nH = mx >= x + paperW - 28 && mx < x + paperW - 8 && my >= fy && my < fy + 19;
                iconButton(x + 8, fy, 20, 19, Icon.LEFT, Style.TILE, pH);
                iconButton(x + paperW - 28, fy, 20, 19, Icon.RIGHT, Style.TILE, nH);
                hits.add(new Hit(x + 8, fy, 20, 19, () -> onRowPage.accept(prevP), null));
                hits.add(new Hit(x + paperW - 28, fy, 20, 19, () -> onRowPage.accept(nextP), null));
            }
        }
        if (hasSubtotal) {
            int sy = curY + paperH - 22;
            drawRect(x + 7, sy, x + paperW - 7, sy + 1, 0xffb4a684);
            font.drawString(format("ui.mchjong.total"), x + 9, sy + 6, INK);
            if (scored) {
                int sw = Math.min(paperW - 56, font.getStringWidth(win.score()));
                String text = font.trimStringToWidth(win.score(), sw);
                font.drawString(text, x + paperW - 9 - font.getStringWidth(text), sy + 6, 0xffb02921);
            }
        }

        if (scored) {
            final int totalTop = curY;
            int rx = x + paperW + 14;
            int rw = width - paperW - 14;
            long gain = win.points() != null ? win.points() : state.delta(win.seat());
            boolean riichi = player.variant() == MahjongVariant.RIICHI;
            String unit = format((riichi ? "ui.mchjong.points." : "ui.mchjong.score_points.") + (Math.abs(gain) == 1 ? "one" : "other"), "").trim();
            withAsciiNumbers(() -> {
                int unitW = Math.min(rw / 3, font.getStringWidth(unit));
                int size = Math.min(3, Math.max(2, (bodyH - 42) / 8));
                int numW = big(Long.toString(gain), rx, totalTop, Math.max(10, rw - unitW - 4), GOLD, size);
                big(unit, rx + numW + 3, totalTop + 8 * (size - 1), unitW, GOLD, 1);
                int ny = totalTop + size * 8 + 4;
                for (String note : win.notes()) {
                    big(note, rx, ny, rw, MUTED, 1);
                    ny += 11;
                }
                if (limitVisible && !win.grade().isEmpty()) {
                    int stamp = Math.min(52, totalTop + bodyH - ny - 2);
                    if (stamp > 8) {
                        float pop = 1f;
                        if (animated && readout != null && readout.limitShownAt(winner) > 0) {
                            float p = SettlementPoints.progress(Minecraft.getSystemTime(), readout.limitShownAt(winner), 220L);
                            pop = 1.6f - 0.6f * SettlementPoints.easeOut(p);
                        }
                        int center = Math.clamp(numW + unitW, rw / 2, rw * 2 / 3);
                        GlStateManager.pushMatrix();
                        GlStateManager.translate(rx + center, ny + stamp / 2f + 2, 0);
                        GlStateManager.scale(pop, pop, 1);
                        seal(win.grade(), 0, 0, 2 * Math.min(center, rw - center), stamp);
                        GlStateManager.popMatrix();
                    }
                }
            });
        }
    }

    private static int drawIndicators(TableAppearance appearance, List<Integer> dora, List<Integer> ura,
                                      int right, int y, int space) {
        int total = dora.size() + ura.size();
        if (total == 0) return right;
        int labels = (dora.isEmpty() ? 0 : 24) + (ura.isEmpty() ? 0 : 38);
        int size = Math.clamp((space - labels) / total, 6, 16);
        int x = right;
        for (int row = 1; row >= 0; row--) {
            var tiles = row == 0 ? dora : ura;
            if (tiles.isEmpty()) continue;
            x -= tiles.size() * size;
            for (int i = 0; i < tiles.size(); i++) {
                TableHud.riichiTile(appearance, tiles.get(i), x + i * size, y, size, 0, false);
            }
            int label = row == 0 ? 18 : 26;
            centered(format(row == 0 ? "ui.mchjong.dora.short" : "ui.mchjong.ura.short"),
                x - 6 - label / 2, y + Math.round(size * .65f) - 3, label, MUTED);
            x -= label + (row == 0 ? 6 : 18);
        }
        return x;
    }

    private static void drawTile(TileFaces faces, int tile, int x, int y, int w) {
        int h = Math.round(w * 1.5f);
        drawRect(x, y + 1, x + w - 1, y + h, 0xffa48e67);
        if (tile < 0) tileBack(x, y, w - 1, h - 2);
        else faces.draw(tile, x, y, w - 1, h - 2);
    }

    static int big(String text, int x, int y, int available, int color, float size) {
        if (available <= 0 || text == null || text.isEmpty()) return 0;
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
}
