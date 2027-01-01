package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;

import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.SettlementTiming;

/**
 * The settlement at a running table: which page is open, when it moves on, and what its buttons do. The pages
 * themselves come from {@link TableResults}, their place on the screen from {@link ResultFrame}.
 */
final class SettlementPanel {
    private final TableScreen screen;
    private final TableResults results;
    private SettlementPresentation presentation;
    private UUID incarnation;
    private int hand;
    private TableView source;
    private TableResultState state;
    private boolean expanded;
    private long revealUntil;
    /** The view a pressed button answered. The button stays disabled until the table sends another one. */
    private TableView answered;

    SettlementPanel(TableScreen screen) {
        this.screen = screen;
        results = new TableResults(this::help, this::finishReadout);
    }

    private static long now() { return Minecraft.getSystemTime(); }
    private ClientTable table() { return ClientTable.of(screen.table()); }
    private void finishReadout() { table().finish(presentation.readout()); }

    void reset() {
        presentation = null;
        source = answered = null;
        state = null;
        revealUntil = 0;
        results.reset();
    }

    private boolean framed(TableView view) {
        return presentation != null && expanded && view.exitVote() == null
            && screen.renderer.controller.settings.show(TableSettings.Information.RESULTS);
    }

    /** The table itself can be used, not only the settlement in front of it. */
    boolean showsTable(TableView view) { return presentation != null && !framed(view) && view.exitVote() == null; }

    boolean scroll(TableView view, int delta) { return framed(view) && results.scroll(delta); }

    /** Follows the newest view. A new hand starts a new sequence of pages; standings continue the current one. */
    private boolean sync(TableView view) {
        if (!view.settlement() || view.game() == null) {
            if (presentation != null) reset();
            return false;
        }
        if (source != view) {
            state = TableResultState.fromLive(view, view.game(), screen::name);
            source = view;
        }
        int number = view.game().handNumber();
        if (presentation != null && hand == number && view.incarnation().equals(incarnation)) return true;
        results.reset();
        incarnation = view.incarnation();
        hand = number;
        answered = null;
        long now = now();
        // Riichi hands are read aloud for the seated player whether or not this screen is open.
        var readout = table().readout();
        if (readout == null) readout = new ResultReadout(state, now);
        presentation = new SettlementPresentation(readout, state.wins().isEmpty(), now);
        if (!screen.renderer.controller.settings.animations || view.standings()) readout.finish(now);
        revealUntil = view.riichi() != null && view.riichi().exhaustiveDraw() && !view.standings()
            ? now + SettlementTiming.DRAW_REVEAL_TICKS * 50L : 0;
        expanded = revealUntil == 0;
        return true;
    }

    void tick(TableView view) {
        if (!sync(view) || view.exitVote() != null) return;
        long now = now();
        if (table().readout() != presentation.readout()) presentation.readout().tick(now, false);
        if (revealUntil != 0 && now >= revealUntil) open(now);
        presentation.tick(view.settlementTiming(), revealUntil != 0, now, () -> acknowledge(view));
    }

    private void open(long now) {
        if (revealUntil != 0) {
            revealUntil = 0;
            presentation.showDraw(now);
        }
        expanded = true;
    }

    private void acknowledge(TableView view) { screen.choose(TableNetwork.Kind.NEXT, view.matchDecision(), 1); }

    private void vote(TableView view) {
        answered = view;
        screen.choose(TableNetwork.Kind.NEXT, view.matchDecision(), 0);
    }

    void draw(TableView view) {
        results.clear();
        if (!sync(view)) return;
        var renderer = screen.renderer;
        if (view.exitVote() != null) {
            renderer.hud(screen.toolbar(false));
            drawWaits(view);
            return;
        }
        if (framed(view)) drawFramed(view);
        else {
            renderer.hud(screen.toolbar(false));
            drawTableControls(view);
            drawWaits(view);
        }
    }

    private void drawFramed(TableView view) {
        var font = Minecraft.getMinecraft().fontRenderer;
        ResultFrame.paint(presentation.page(), screen.width, screen.height);
        int toolbarLeft = screen.toolbar(true);
        var pages = ResultFrame.pages(state, view.standings());
        if (!pages.contains(presentation.page()))
            presentation.select(pages.getFirst(), now(), this::finishReadout, () -> {});
        var frame = ResultFrame.of(font, screen.width, screen.height, toolbarLeft, pages);
        frame.tabs(font, pages, presentation.page(), screen::button,
            page -> presentation.select(page, now(), this::finishReadout, () -> acknowledge(view)));
        var variant = MahjongVariant.valueOf(view.variant().toUpperCase(java.util.Locale.ROOT));
        var appearance = renderer().appearance();
        results.draw(state, presentation.page(), presentation.pageStarted(), presentation.readout(),
            new TileGui(appearance, TileFaces.of(variant, appearance), state.glassTile()), frame.body());
        results.targets(screen);
        String tip = results.tooltip(screen.mouseXPosition(), screen.mouseYPosition());
        if (tip != null) screen.hint(tip);

        boolean calculable = !state.wins().isEmpty() && !view.game().calculations().isEmpty();
        var footer = frame.buttons(calculable ? ResultFrame.calculatorWidth(font) : 0, screen.canPay() ? drawerWidth() : 0);
        button(footer.table(), format("ui.mchjong.view_table"), MahjongUi.Style.TILE, () -> expanded = false);
        if (footer.calculator() != null) {
            String caption = format("calculator.mchjong.open");
            if (font.getStringWidth(caption) + 8 > footer.calculator().width()) caption = format("calculator.mchjong.open.short");
            button(footer.calculator(), caption, MahjongUi.Style.TILE, () -> screen.openCalculator(results.selectedWinner()));
        }
        if (footer.drawer() != null) button(footer.drawer(), screen.drawerLabel(), MahjongUi.Style.TILE, screen::openDrawer);
        primary(view, footer.primary());
    }

    private void drawTableControls(TableView view) {
        int width = screen.width, height = screen.height;
        if (screen.renderer.controller.settings.show(TableSettings.Information.RESULTS))
            button(new ResultFrame.Rect(10, height - 48, 100, 20), format("ui.mchjong.view_results"),
                MahjongUi.Style.TILE, () -> open(now()));
        if (screen.canPay()) {
            int span = drawerWidth();
            button(new ResultFrame.Rect(width - 10 - span, height - 48, span, 20), screen.drawerLabel(),
                MahjongUi.Style.TILE, screen::openDrawer);
        }
        int span = Math.min(260, width - 24);
        primary(view, new ResultFrame.Rect((width - span) / 2, height - 26, span, 20));
    }

    private TableRenderer renderer() { return screen.renderer; }

    private int drawerWidth() {
        return Math.max(72, Minecraft.getMinecraft().fontRenderer.getStringWidth(screen.drawerLabel()) + 12);
    }

    private void button(ResultFrame.Rect at, String text, MahjongUi.Style style, Runnable click) {
        screen.button(at.left(), at.top(), at.width(), at.height(), text, style, click);
    }

    /** Moves on to the next page, hand or the lobby. Outside Riichi, only the host can close final standings. */
    private void primary(TableView view, ResultFrame.Rect at) {
        if (view.viewer() < 0) return;
        if (view.standings() && view.riichi() == null) {
            for (var control : view.controls()) if (control.name().equals("return_to_lobby")) {
                boolean waiting = answered == view;
                button(at, format("action.mchjong.return_to_lobby"), waiting ? MahjongUi.Style.DISABLED : MahjongUi.Style.PRIMARY,
                    waiting ? () -> {} : () -> {
                        answered = view;
                        screen.choose(TableNetwork.Kind.ROOM, view.roomDecision(), control.index());
                    });
            }
            return;
        }
        var timing = view.settlementTiming();
        if (timing == null) return;
        boolean skipped = (timing.skipped() & 1 << view.viewer()) != 0, waiting = skipped || answered == view;
        button(at, SettlementPresentation.action(timing, view.finished(), skipped),
            waiting ? MahjongUi.Style.DISABLED : MahjongUi.Style.PRIMARY, waiting ? () -> {} : () -> {
                long now = now();
                if (revealUntil != 0) open(now);
                presentation.skip(now, this::finishReadout, () -> acknowledge(view), () -> vote(view));
            });
        if (!waiting && timing.stage() != SettlementTiming.Stage.PRESENTATION
            && screen.hovering(at.left(), at.top(), at.width(), at.height())) screen.hint(format("action.mchjong.skip_settlement"));
    }

    /** What each ready hand waits for, next to its revealed tiles and clear of everything else on the table. */
    private void drawWaits(TableView view) {
        if (view.riichi() == null || !view.riichi().exhaustiveDraw()
            || state.drawWaits().stream().allMatch(List::isEmpty)) return;
        var renderer = renderer();
        var occupied = renderer.occupied(true);
        occupied.addAll(screen.controlAreas());
        var revealed = new RiichiDrawReveal.Rect[state.seats().size()];
        for (int seat = 0; seat < revealed.length; seat++) {
            if (!state.seats().get(seat).exposed()) continue;
            revealed[seat] = renderer.handBounds(seat);
            if (revealed[seat] != null) occupied.add(revealed[seat]);
        }
        for (int seat = 0; seat < revealed.length; seat++) {
            var bounds = revealed[seat];
            if (bounds == null || seat >= state.drawWaits().size()) continue;
            RiichiDrawReveal.render(renderer.appearance(), state.drawWaits().get(seat),
                bounds.left() + bounds.width() / 2, bounds.top(), screen.width, screen.height, occupied);
        }
    }

    private void help(String title, String description, RuleHelp.Topic topic) {
        Runnable back = () -> screen.archive(null);
        screen.archive(new TableHelpPage(title, description, topic, back,
            target -> screen.archive(new ManualPage(back, target))));
    }
}
