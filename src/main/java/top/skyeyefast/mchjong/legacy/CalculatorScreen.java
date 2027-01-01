package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import top.skyeyefast.mchjong.engine.*;

/**
 * The mahjong calculator: a hand entered from a palette of tiles, the circumstances of the win, and the waits or the
 * score of that hand under one variant's rules. Clicking a tile of the hand takes it back. Scoring runs off the render
 * thread because a hand with many interpretations can take longer than a frame.
 */
final class CalculatorScreen extends GuiScreen {
    static final int INSET = 12;
    private static final int GAP = 6, PAD = 5, GRID_PAD = 2, HEADER_HEIGHT = 22, TOOL_HEIGHT = 18, SUMMARY_HEIGHT = 18,
        SCROLLBAR = 6, MIN_GRID_ROW = 16, MAX_GRID_ROW = 22, CHECK_INSET = 6, CAPTION_PADDING = 8, MIN_FULL_TILE = 16,
        MAX_PALETTE_TILE = 26, MIN_PALETTE_TILE = 10, THREE_COLUMNS_MIN = 190;
    /** The last calculation, restored when the calculator next opens away from a table. */
    private static CalculatorDraft.Snapshot last;

    /** A result with the Riichi details of a qualifying Riichi win, which are null otherwise. */
    private record Evaluation(CalculatorInput input, CalculatorResult result, NextHan next, FuBreakdown fu) {}
    private record Hit(int x, int y, int width, int height, Runnable action, String tooltip) {
        boolean contains(int px, int py) { return over(px, py, x, y, width, height); }
    }
    /** An active count row, which also answers the mouse wheel. */
    private record CountRow(int x, int y, int width, int height, CalculatorField field) {}
    private record BonusGroup(String caption, List<Integer> tiles, int capacity, CalculatorDraft.Target target) {}

    private final GuiScreen parent;
    /** The player's hand at the table the calculator was opened from, offered again by the load button; null elsewhere. */
    private Supplier<CalculatorInput> current;
    /** Seat points at the table the calculator was opened from, offered by the standings; null elsewhere. */
    private Supplier<List<Long>> tablePoints;
    /** Variant of the table supplying {@link #tablePoints}, so switching variants hides stale points. */
    private MahjongVariant tableVariant;
    /** Every seat's points in wind order as edited on the standings; null until they first open. */
    private List<Long> points;
    /** Rules of the table or match the calculator was opened from, offered before the presets; null otherwise. */
    private Object matchRules;
    private CalculatorDraft draft;
    /** The latest result, kept on the screen until the next one is ready. */
    private Evaluation evaluation;
    private CompletableFuture<Evaluation> pending;

    private final List<Hit> hits = new ArrayList<>();
    private final List<CountRow> countRows = new ArrayList<>();
    private Dropdown dropdown;
    private CalculatorStandingsPanel standings;
    private CalculatorReceipt receipt;
    private ReplayPage subpage;
    /** Active page in compact mode. */
    private boolean situationPage;
    private int situationFirst, maxSituationScroll, peekTop, resultsScroll, maxResultsScroll, resultsContentHeight;
    private boolean draggingResults, draggingSituation;
    private int mouseX, mouseY;
    private TileGui tiles;

    private int panelX, panelY, panelWidth, panelHeight, left, span, handTop, handHeight, handTile, bodyTop, areaTop,
        areaHeight, inputWidth, paletteTile, paletteGap, paletteHeight, gridX, gridY, gridWidth, gridHeight,
        situationHeight, summaryY, resultsX, resultsWidth, resultsBoxHeight;
    private boolean compact, bonusSecondLine;

    /** Opens the calculator from the item away from any table. */
    static void open() {
        var screen = new CalculatorScreen(null);
        if (last != null) screen.restore(last);
        else {
            var riichi = HandCalculators.get(MahjongVariant.RIICHI).orElseThrow();
            screen.draft = new CalculatorDraft(riichi, CalculatorDraft.presets(riichi).getFirst().rules());
        }
        screen.show();
    }

    /** Opens the calculator from the item with the player's hand, or only the situation, at their table. */
    static void open(CalculatorInput input, List<Long> points) {
        var screen = new CalculatorScreen(null);
        screen.load(CalculatorDraft.fromInput(input));
        if (points != null) screen.points(() -> points);
        screen.show();
    }

    private void show() {
        evaluate();
        Minecraft.getMinecraft().displayGuiScreen(this);
    }

    /** Opens the player's own hand at a table, or its situation when the hand cannot be read. */
    static CalculatorScreen live(TableScreen table) {
        var screen = new CalculatorScreen(table);
        screen.current = table::currentHand;
        var hand = table.currentHand();
        screen.load(hand == null ? table.blankHand() : CalculatorDraft.fromInput(hand));
        screen.points(table::calculatorPoints);
        screen.evaluate();
        return screen;
    }

    /** Opens a hand such as a winning position from a settlement or replay; closing returns to {@code parent}. */
    CalculatorScreen(GuiScreen parent, CalculatorInput input) {
        this(parent);
        load(CalculatorDraft.fromInput(input));
        evaluate();
    }

    private CalculatorScreen(GuiScreen parent) { this.parent = parent; }

    private void points(Supplier<List<Long>> source) {
        tablePoints = source;
        tableVariant = variant();
    }

    /** Replaces everything entered. */
    private void load(CalculatorDraft next) {
        if (draft != null && draft.calculator != next.calculator) points = null;
        draft = next;
        matchRules = next.presets().stream().anyMatch(p -> Objects.equals(p.rules(), next.rules())) ? null : next.rules();
        evaluation = null;
        situationFirst = resultsScroll = 0;
    }

    private void restore(CalculatorDraft.Snapshot snapshot) {
        draft = CalculatorDraft.fromSnapshot(snapshot);
        matchRules = snapshot.matchRules();
        points = snapshot.points() == null ? null : new ArrayList<>(snapshot.points());
    }

    void saveLast() { last = draft.snapshot(matchRules, points); }

    private MahjongVariant variant() { return draft.calculator.variant(); }
    private float ratio() { return TileDimensions.of(variant()).ratio(); }
    static TileGui tiles(MahjongVariant variant) { return new TileGui(TableAppearance.EMPTY, TileFaces.of(variant), _ -> false); }

    static String seatName(int seat) {
        return I18n.format("calculator.mchjong.seat", I18n.format("wind.mchjong." + CalculatorDraft.WINDS.get(seat)));
    }

    /**
     * A calculator text: the variant's own wording under {@code calculator.mchjong.<variant>.*} where its terms differ,
     * otherwise the shared key.
     */
    String text(String key, Object... args) {
        String specific = "calculator.mchjong." + variant().key() + "." + key;
        return I18n.format(I18n.hasKey(specific) ? specific : "calculator.mchjong." + key, args);
    }

    // Rules and evaluation.

    private void chooseVariant(int index) {
        var chosen = HandCalculators.all().get(index);
        if (chosen == draft.calculator) return;
        matchRules = null;
        points = null;
        draft.switchTo(chosen, CalculatorDraft.presets(chosen).getFirst().rules(), true);
        rulesChanged();
    }

    private void chooseRules(int index) {
        int offset = matchRules == null ? 0 : 1;
        draft.switchTo(draft.calculator, index < offset ? matchRules : draft.presets().get(index - offset).rules(), false);
        rulesChanged();
    }

    private void rulesChanged() {
        evaluation = null;
        situationFirst = resultsScroll = 0;
        evaluate();
    }

    private int ruleIndex() {
        if (matchRules != null && draft.rules() == matchRules) return 0;
        int offset = matchRules == null ? 0 : 1;
        var presets = draft.presets();
        for (int i = 0; i < presets.size(); i++) if (Objects.equals(presets.get(i).rules(), draft.rules())) return i + offset;
        return 0;
    }

    private void evaluate() {
        var input = draft.input();
        var calculator = draft.calculator;
        pending = CompletableFuture.supplyAsync(() -> {
            var value = calculator.evaluate(input);
            return value instanceof CalculatorResult.Complete complete && complete.score().qualifies()
                    && complete.score().nativeScore() instanceof HandScore
                ? new Evaluation(input, value, RiichiCalculatorDetails.nextHan(input), RiichiCalculatorDetails.fu(input))
                : new Evaluation(input, value, null, null);
        }).exceptionally(failure -> {
            LogManager.getLogger("mchjong").error("Cannot evaluate a calculator hand", failure);
            return new Evaluation(input, new CalculatorResult.Invalid("error"), null, null);
        });
    }

    private void takeResult() {
        if (pending == null || !pending.isDone()) return;
        var next = pending.join();
        pending = null;
        if (evaluation == null || evaluation.result().getClass() != next.result().getClass()) resultsScroll = 0;
        evaluation = next;
    }

    private CalculatorResult result() { return evaluation == null ? null : evaluation.result(); }

    // Pages over the calculator.

    void openHelp(String title, String description, RuleHelp.Topic topic) {
        Runnable back = () -> subpage = null;
        page(new TableHelpPage(title, description, topic, back, target -> page(new ManualPage(back, target))));
    }

    private void page(ReplayPage page) {
        subpage = page;
        page.setWorldAndResolution(mc, width, height);
    }

    private List<Long> livePoints() {
        if (tablePoints == null || tableVariant != variant()) return null;
        var live = tablePoints.get();
        return live != null && live.size() == draft.seats() ? live : null;
    }

    /** Opens the point differences, starting from the table's points or the rules' starting points the first time. */
    private void openStandings() {
        if (points == null || points.size() != draft.seats()) {
            var live = livePoints();
            points = new ArrayList<>(live != null ? live
                : Collections.nCopies(draft.seats(), CalculatorStandings.startingPoints(variant(), draft.rules())));
        }
        standings = new CalculatorStandingsPanel(this, draft.input(), points, draft.owner(), this::livePoints);
    }

    /** The button that leaves the standings or the receipt. */
    void back(int left, int span, int y) {
        String label = I18n.format("gui.back");
        int width = Math.max(80, width(label) + 24);
        button(left + span - width, y, width, 20, label, Style.PRIMARY, this::closePage);
    }

    private void closePage() {
        standings = null;
        receipt = null;
    }

    private void close() {
        saveLast();
        if (parent instanceof TableScreen table) table.closeCalculator();
        else mc.displayGuiScreen(parent);
    }

    @Override public void onGuiClosed() {
        saveLast();
        Keyboard.enableRepeatEvents(false);
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void setWorldAndResolution(Minecraft mc, int width, int height) {
        super.setWorldAndResolution(mc, width, height);
        Keyboard.enableRepeatEvents(true);
        dropdown = null;
        if (subpage != null) subpage.setWorldAndResolution(mc, width, height);
    }

    @Override public void updateScreen() {
        if (standings != null) standings.tick();
        if (subpage != null) subpage.updateScreen();
    }

    // Layout.

    private void layout() {
        ResultFrame.Rect panel = area(720, 420);
        panelX = panel.left();
        panelY = panel.top();
        panelWidth = panel.width();
        panelHeight = panel.height();
        left = panelX + INSET;
        span = panelWidth - 2 * INSET;
        int bottom = panel.bottom() - INSET;
        handTile = Math.clamp(span / 28, 16, 24);
        int tileHeight = Math.round(handTile * ratio()), depth = Math.max(2, handTile / 8);
        int small = smallTile(), smallHeight = Math.round(small * ratio());
        bonusSecondLine = !bonusGroupsFitBesideHand(small);
        handHeight = bonusSecondLine
            ? PAD + tileHeight + depth + 5 + smallHeight + Math.max(Math.max(2, small / 8), 3) + PAD - 1
            : Math.max(tileHeight + depth + 2 * PAD + 2, smallHeight + 14 + PAD + 2);
        handTop = panelY + INSET + HEADER_HEIGHT;
        bodyTop = handTop + handHeight + GAP;
        areaTop = bodyTop + TOOL_HEIGHT + GAP;
        areaHeight = bottom - areaTop;
        compact = !fitsFullMode();
        layoutInput();
        if (compact) {
            summaryY = bottom - SUMMARY_HEIGHT;
            gridX = left;
            gridY = bodyTop;
            gridWidth = span;
            gridHeight = summaryY - 4 - gridY;
        }
    }

    /** A panel in the middle of the window with at most {@code contentWidth} pixels inside its frame. */
    private ResultFrame.Rect area(int contentWidth, int maxHeight) {
        int w = Math.min(width - 2 * ResultFrame.PANEL_MARGIN, contentWidth + 2 * INSET);
        int h = Math.min(height - 2 * ResultFrame.PANEL_MARGIN, maxHeight);
        return new ResultFrame.Rect((width - w) / 2, (height - h) / 2, w, h);
    }

    private int smallTile() { return Math.max(9, handTile * 3 / 4); }

    /**
     * Full mode holds the tool row, the palette at tiles at least {@link #MIN_FULL_TILE} wide, and every situation field
     * of the variant in the input area. The layout depends only on the variant's fields, their labels and the available
     * size so editing a field never switches between full mode and compact mode.
     */
    private boolean fitsFullMode() {
        int input = fullInputWidth();
        return input >= 280 && span - input - GAP >= 150
            && paletteHeight(MIN_FULL_TILE) + GAP + minSituationHeight(input) <= areaHeight;
    }

    private int fullInputWidth() { return Math.max(paletteWidth(MIN_FULL_TILE, 2), span * 56 / 100); }

    private void layoutInput() {
        int columns = draft.hasRed() ? 10 : 9, redGap = draft.hasRed() ? 4 : 0;
        int target = compact ? span * 55 / 100 : fullInputWidth();
        int fromHeight = compact ? areaHeight : areaHeight - GAP - minSituationHeight(target);
        int fromWidth = (target - 2 * PAD - (columns - 1) * 2 - redGap) / columns;
        paletteTile = MAX_PALETTE_TILE;
        while (paletteTile > MIN_PALETTE_TILE && paletteHeight(paletteTile) > fromHeight) paletteTile--;
        paletteTile = Math.clamp(Math.min(paletteTile, fromWidth), compact ? MIN_PALETTE_TILE : MIN_FULL_TILE, MAX_PALETTE_TILE);
        if (compact) {
            paletteGap = 2;
            inputWidth = paletteWidth(paletteTile, paletteGap);
            paletteHeight = areaHeight;
        } else {
            inputWidth = Math.max(paletteWidth(paletteTile, 2), target);
            paletteGap = Math.clamp((inputWidth - 2 * PAD - columns * paletteTile - redGap) / Math.max(1, columns - 1), 2, 6);
            paletteHeight = paletteHeight(paletteTile);
            gridX = left;
            gridY = areaTop + paletteHeight + GAP;
            gridWidth = inputWidth;
            gridHeight = areaTop + areaHeight - gridY;
        }
        resultsX = left + inputWidth + GAP;
        resultsWidth = span - inputWidth - GAP;
    }

    private int paletteWidth(int tile, int gap) {
        int columns = draft.hasRed() ? 10 : 9;
        return 2 * PAD + columns * tile + (columns - 1) * gap + (draft.hasRed() ? 4 : 0);
    }

    private int paletteHeight(int tile) {
        return 2 * PAD + draft.palette.size() * (Math.round(tile * ratio()) + Math.max(2, tile / 8) + 2) - 2;
    }

    private static int gridColumns(int width) { return (width - 2 * GRID_PAD - 2 * GAP) / 3 >= THREE_COLUMNS_MIN ? 3 : 2; }

    private List<CalculatorField> fields(boolean toggles) {
        return draft.setup.fields().stream().filter(f -> f.type() == CalculatorField.Type.TOGGLE == toggles).toList();
    }

    private CheckFlow checks(List<CalculatorField> toggles, int areaWidth) {
        return CheckFlow.layout(toggles.stream().mapToInt(field -> 18 + width(toggleLabel(field))).toArray(),
            areaWidth - 2 * GRID_PAD - 2 * CHECK_INSET);
    }

    private int minSituationHeight(int width) {
        return Math.ceilDiv(fields(false).size(), gridColumns(width)) * MIN_GRID_ROW
            + checks(fields(true), width).lines() * CheckFlow.LINE_HEIGHT + 2 * GRID_PAD;
    }

    // Drawing.

    @Override public void drawScreen(int x, int y, float partialTicks) {
        if (subpage != null) {
            subpage.drawScreen(x, y, partialTicks);
            return;
        }
        if (parent == null) drawDefaultBackground();
        mouseX = dropdown == null ? x : Integer.MIN_VALUE;
        mouseY = dropdown == null ? y : Integer.MIN_VALUE;
        hits.clear();
        countRows.clear();
        takeResult();
        String tip = null;
        if (standings != null || receipt != null) {
            var panel = area(560, 360);
            panel(panel.left(), panel.top(), panel.width(), panel.height());
            if (standings != null) standings.draw(panel);
            else {
                receipt.draw(panel);
                tip = receipt.tooltip(mouseX, mouseY);
            }
        } else {
            layout();
            tiles = tiles(variant());
            panel(panelX, panelY, panelWidth, panelHeight);
            header();
            hand();
            if (!compact || !situationPage) {
                toolRow();
                palette();
                results();
            }
            maxSituationScroll = 0;
            if (!compact || situationPage) situation();
            if (compact && situationPage) summary();
        }
        if (dropdown != null) dropdown.draw(x, y);
        for (var hit : hits) if (tip == null && hit.tooltip() != null && hit.contains(mouseX, mouseY)) tip = hit.tooltip();
        if (tip != null) drawHoveringText(fontRenderer.listFormattedStringToWidth(tip, Math.max(120, width / 2)), x, y);
    }

    int width(String text) { return fontRenderer.getStringWidth(text); }

    private static boolean over(int px, int py, int x, int y, int width, int height) {
        return px >= x && px < x + width && py >= y && py < y + height;
    }

    private boolean hovered(int x, int y, int width, int height) { return over(mouseX, mouseY, x, y, width, height); }

    void tip(int x, int y, int width, int height, String tooltip) { hits.add(new Hit(x, y, width, height, null, tooltip)); }

    private void click(int x, int y, int width, int height, Runnable action, String tooltip) {
        hits.add(new Hit(x, y, width, height, action, tooltip));
    }

    /** A button, disabled without an action. A caption that had to be cut is shown in full on hover. */
    void button(int x, int y, int width, int height, String label, Style style, Runnable action) {
        button(x, y, width, height, label, label, style, action);
    }

    private void button(int x, int y, int width, int height, String label, String full, Style style, Runnable action) {
        if (action == null) style = style == Style.DOWN ? Style.DOWN_DISABLED : Style.DISABLED;
        MahjongUi.button(x, y, width, height, label, style, action != null && hovered(x, y, width, height));
        click(x, y, width, height, action, label.equals(full) && width(label) <= width - CAPTION_PADDING + 2 ? null : full);
    }

    /** A button that opens a list of choices. */
    private void dropdown(int x, int y, int width, int height, String label, List<String> labels, int selected, IntConsumer pick) {
        MahjongUi.button(x, y, width, height, "", Style.TILE, hovered(x, y, width, height));
        int room = width - CAPTION_PADDING - 16, shown = Math.min(room, width(label)), caption = faceCenter(y, height, Style.TILE);
        MahjongUi.text(label, x + (width - 16 - shown) / 2, caption, room, INK, false);
        (dropdown != null && dropdown.anchoredAt(x, y) ? Icon.UP : Icon.DROP).draw(x + width - 17, caption + 2, INK);
        click(x, y, width, height, () -> dropdown = new Dropdown(x, y, width, height, width, labels, selected, pick),
            shown < width(label) ? label : null);
    }

    private void line(String text, int x, int y, int color) { fontRenderer.drawStringWithShadow(text, x, y, color); }

    private void drawTile(int tile, int x, int y, int width, boolean marked, boolean dimmed, boolean hover) {
        tiles.tile(tile, x, y, width, Math.max(2, width / 8), marked, TileDimensions.of(variant()));
        int height = Math.round(width * ratio());
        if (dimmed) drawRect(x + 1, y + 1, x + width - 1, y + height - 1, 0x660b1418);
        if (hover) drawRect(x + 1, y + 1, x + width - 1, y + height - 1, 0x38ffffff);
    }

    /** An empty place for a tile: the deepest groove color, without an outline. */
    private void slot(int x, int y, int width, boolean hover) {
        int height = Math.round(width * ratio());
        drawRect(x, y, x + width, y + height, INPUT);
        if (hover) drawRect(x, y, x + width, y + height, 0x24ffffff);
    }

    private void focusBar(int x, int y, int width) { drawRect(x, y, x + width, y + 2, BRASS); }

    private String tileName(int tile) {
        return TileFaces.tileLabel(tile, false, tiles.faces().id());
    }

    private void header() {
        int y = panelY + INSET - 1, height = 18;
        var calculators = HandCalculators.all();
        var variants = calculators.stream().map(c -> I18n.format("variant.mchjong." + c.variant().key())).toList();
        var rules = new ArrayList<String>();
        if (matchRules != null) rules.add(I18n.format("calculator.mchjong.rules.table"));
        for (var preset : draft.presets()) rules.add(I18n.format(preset.translationKey()));
        int variantIndex = calculators.indexOf(draft.calculator), ruleIndex = ruleIndex();
        int variantWidth = width(variants.get(variantIndex)) + 26, rulesIdeal = width(rules.get(ruleIndex)) + 26;

        String title = I18n.format("item.mchjong.mahjong_calculator.name"), tilesLabel = text("page.tiles"), situationLabel = text("page.situation");
        int tilesWidth = width(tilesLabel) + 12, situationWidth = width(situationLabel) + 12;
        int tabs = compact ? tilesWidth + 4 + situationWidth : 0, gaps = compact ? 16 : 12;
        boolean bigTitle = panelHeight >= 300 && width(title) * 2 + tabs + variantWidth + rulesIdeal + gaps <= span;
        int titleRoom = bigTitle ? width(title) * 2 : width(title), rulesWidth = rulesIdeal;
        if (!bigTitle && titleRoom + rulesIdeal > span - tabs - variantWidth - gaps) {
            // Omit the title rather than truncating it, freeing its width and gap for the rest of the header.
            titleRoom = 0;
            rulesWidth = Math.min(rulesIdeal, Math.max(Math.min(rulesIdeal, 52), span - tabs - variantWidth - (compact ? 10 : 4)));
        }
        if (bigTitle) big(true, title, left, y, IVORY, 2, -1);
        else if (titleRoom > 0) line(title, left, y + 5, IVORY);
        if (compact) {
            int x = left + (titleRoom > 0 ? titleRoom + 6 : 0);
            button(x, y, tilesWidth, height, tilesLabel, situationPage ? Style.DOWN : Style.SELECTED, () -> situationPage = false);
            button(x + tilesWidth + 4, y, situationWidth, height, situationLabel, situationPage ? Style.SELECTED : Style.DOWN,
                () -> situationPage = true);
        }
        int rulesX = left + span - rulesWidth;
        variantWidth = Math.min(variantWidth, Math.max(26, rulesX - 4 - (compact ? left + tabs + 6 : left)));
        dropdown(rulesX - 4 - variantWidth, y, variantWidth, height, variants.get(variantIndex), variants, variantIndex, this::chooseVariant);
        dropdown(rulesX, y, rulesWidth, height, rules.get(ruleIndex), rules, ruleIndex, this::chooseRules);
    }

    private void toolRow() {
        String clear = text("clear"), load = text("import_hand");
        boolean offersLoad = current != null;
        int clearWidth = width(clear) + 14, loadWidth = offersLoad ? width(load) + 14 : 0;
        var melds = draft.targets.stream().filter(t -> t.meld != null).toList();
        int meldsWidth = -4;
        for (var meld : melds) meldsWidth += meldWidth(meld) + 4;
        boolean shortActions = meldsWidth + 8 + clearWidth + (offersLoad ? loadWidth + 4 : 0) > span;
        String clearShort = shortActions ? text("clear.short") : clear, loadShort = shortActions ? text("import_hand.short") : load;
        if (shortActions) {
            clearWidth = width(clearShort) + 14;
            if (offersLoad) loadWidth = width(loadShort) + 14;
        }
        int clearX = left + span - clearWidth, loadX = clearX - 4 - loadWidth, actions = offersLoad ? loadX : clearX;
        boolean canAddMeld = draft.needed() >= 3;
        if (left + meldsWidth + 8 <= actions) {
            int x = left;
            for (var meld : melds) {
                boolean chosen = draft.target == meld;
                button(x, bodyTop, meldWidth(meld), TOOL_HEIGHT, text("target." + meld.key), chosen ? Style.SELECTED : Style.DOWN,
                    chosen || canAddMeld ? () -> draft.target = chosen ? CalculatorDraft.Target.HAND : meld : null);
                x += meldWidth(meld) + 4;
            }
        } else {
            var offered = draft.targets.stream().filter(t -> t == CalculatorDraft.Target.HAND || t == draft.target
                || (t.meld != null ? canAddMeld : !draft.bonusFull(t))).toList();
            dropdown(left, bodyTop, Math.max(60, actions - 8 - left), TOOL_HEIGHT, text("target." + draft.target.key),
                offered.stream().map(t -> text("target." + t.key)).toList(), offered.indexOf(draft.target),
                chosen -> draft.target = offered.get(chosen));
        }
        if (offersLoad) button(loadX, bodyTop, loadWidth, TOOL_HEIGHT, loadShort, load, Style.TILE, () -> {
            var hand = current.get();
            if (hand == null) return;
            load(CalculatorDraft.fromInput(hand));
            evaluate();
        });
        button(clearX, bodyTop, clearWidth, TOOL_HEIGHT, clearShort, clear, Style.TILE, () -> {
            draft.clear();
            resultsScroll = 0;
            evaluate();
        });
    }

    private int meldWidth(CalculatorDraft.Target meld) { return Math.max(26, width(text("target." + meld.key)) + 12); }

    // The hand and its bonus tiles.

    private List<BonusGroup> bonusGroups(boolean fullCapacity) {
        var groups = new ArrayList<BonusGroup>();
        var setup = draft.setup;
        if (setup.maxDoraIndicators() > 0)
            groups.add(new BonusGroup(text("target.dora"), draft.dora, setup.maxDoraIndicators(), CalculatorDraft.Target.DORA));
        if (setup.maxUraIndicators() > 0) groups.add(new BonusGroup(text("target.ura"), draft.ura,
            fullCapacity ? setup.maxUraIndicators() : Math.min(setup.maxUraIndicators(), Math.max(1, draft.dora.size())), CalculatorDraft.Target.URA));
        if (setup.maxNorths() > 0)
            groups.add(new BonusGroup(text("target.north"), draft.norths, setup.maxNorths(), CalculatorDraft.Target.NORTH));
        if (setup.flowersAsTiles()) groups.add(new BonusGroup(I18n.format("calculator.mchjong.flowers"), draft.flowers, 8, null));
        return groups;
    }

    private int captionCap() { return span >= 500 ? 110 : 64; }

    private boolean bonusGroupsFitBesideHand(int small) {
        int bonus = 0;
        for (var group : bonusGroups(true))
            bonus += Math.max(group.capacity() * (small + 1) - 1, Math.min(width(group.caption()), captionCap())) + 10;
        return bonus == 0 || handWidth(Math.min(handTile, 13), draft.setup.handSize(), List.of(), 0) <= span - 2 * PAD - 2 - bonus;
    }

    private int handWidth(int tile, int places, List<MeldLayout> melds, int pendingMeld) {
        int separation = Math.max(3, tile / 3), width = places * tile + separation + tile;
        for (var meld : melds) width += separation + TileGui.meldWidth(meld, tile);
        return pendingMeld > 0 ? width + separation + pendingMeld * tile : width;
    }

    private static int places(BonusGroup group) { return Math.max(1, Math.min(group.capacity(), group.tiles().size() + 1)); }

    private void hand() {
        groove(left, handTop, span, handHeight, false, false);
        int small = smallTile(), smallHeight = Math.round(small * ratio()), right = left + span - PAD - 2;
        var groups = bonusGroups(false);
        if (!bonusSecondLine) {
            // Bonus tiles stand at the right in groups, each under its caption, with one empty place while there is room.
            for (var group : groups.reversed()) {
                int width = Math.max(places(group) * (small + 1) - 1, Math.min(width(group.caption()), captionCap()));
                int x = right - width;
                bonusCaption(group, x, handTop + 3, width, handTop + 2, 10);
                bonusPlaces(group, x, handTop + handHeight - PAD - 2 - smallHeight, small, smallHeight);
                right = x - 10;
            }
        } else if (!groups.isEmpty()) {
            int y = handTop + PAD + Math.round(handTile * ratio()) + Math.max(2, handTile / 8) + 5;
            bonusLine(groups, left + PAD + 1, y, right - left - PAD - 1, small, smallHeight);
        }

        // Concealed tiles in order with empty places, the winning tile apart, then the melds and any pending meld.
        int owner = draft.owner(), empty = Math.max(0, draft.needed());
        var melds = draft.builtMelds().stream().map(meld -> MeldLayout.of(meld, owner, variant(), true)).toList();
        var sorted = draft.hand.stream().sorted(Tile.ORDER).toList();
        int pendingMeld = draft.target.meld != null && empty >= 3 ? draft.target.tiles : 0;
        int concealedEmpty = pendingMeld > 0 ? empty - 3 : empty, tile = handTile;
        while (tile > 8 && handWidth(tile, sorted.size() + concealedEmpty, melds, pendingMeld) > right - left - PAD) tile--;
        int separation = Math.max(3, tile / 3), height = Math.round(tile * ratio()), depth = Math.max(2, tile / 8);
        int line = bonusSecondLine ? Math.round(handTile * ratio()) + Math.max(2, handTile / 8) + 2 : handHeight;
        int x = left + PAD + 1, y = handTop + (bonusSecondLine ? PAD : 0) + (line - height - depth - 2) / 2;
        for (int id : sorted) {
            drawTile(id, x, y, tile, false, false, hovered(x, y, tile, height));
            click(x, y, tile, height, () -> { draft.remove(id); evaluate(); }, tileName(id));
            x += tile;
        }
        for (int i = 0; i < concealedEmpty; i++, x += tile) handPlace(x + 1, y, tile - 2, height, i == 0);
        x += separation;
        if (draft.winning != null) {
            int id = draft.winning;
            drawTile(id, x, y, tile, true, false, hovered(x, y, tile, height));
            if (draft.target == CalculatorDraft.Target.HAND && empty == 0) focusBar(x + 1, y + height + depth + 1, tile - 2);
            click(x, y, tile, height, () -> { draft.removeWinning(); evaluate(); }, tileName(id));
        } else handPlace(x + 1, y, tile - 2, height, empty == 0);
        x += tile;
        for (int i = 0; i < melds.size(); i++) {
            int index = i, width = TileGui.meldWidth(melds.get(i), tile);
            x += separation;
            tiles.meld(melds.get(i), x, y, tile, depth);
            if (hovered(x, y, width, height)) drawRect(x + 1, y + 1, x + width - 1, y + height - 1, 0x38ffffff);
            click(x, y, width, height, () -> { draft.removeMeld(index); evaluate(); }, null);
            x += width;
        }
        if (pendingMeld > 0) {
            x += separation;
            int width = pendingMeld * tile;
            boolean hover = hovered(x, y, width, height);
            for (int i = 0; i < pendingMeld; i++) slot(x + i * tile + 1, y, tile - 2, hover);
            focusBar(x + 1, y + height + 1, width - 2);
            click(x, y, width, height, () -> {
                if (compact && situationPage) situationPage = false;
                else draft.target = CalculatorDraft.Target.HAND;
            }, null);
        }
    }

    /** An empty place of the concealed hand; {@code next} marks the one the next tile fills. */
    private void handPlace(int x, int y, int width, int height, boolean next) {
        boolean focusable = draft.target != CalculatorDraft.Target.HAND || compact && situationPage;
        slot(x, y, width, focusable && hovered(x, y, width, height));
        if (next && draft.target == CalculatorDraft.Target.HAND) focusBar(x, y + height + 1, width);
        if (focusable) click(x, y, width, height, () -> focus(CalculatorDraft.Target.HAND), null);
    }

    /** Directs the palette at {@code target}, or back at the hand, and shows the palette. */
    private void focus(CalculatorDraft.Target target) {
        boolean showing = !compact || !situationPage;
        draft.target = showing && draft.target == target ? CalculatorDraft.Target.HAND : target;
        situationPage = false;
    }

    private void bonusLine(List<BonusGroup> groups, int x, int y, int room, int small, int smallHeight) {
        int[] captions = groups.stream().mapToInt(group -> width(group.caption())).toArray();
        int excess = 10 * (groups.size() - 1) - room;
        for (int g = 0; g < captions.length; g++)
            excess += captions[g] + places(groups.get(g)) * (small + 1) - 1 + (captions[g] > 0 ? 4 : 0);
        // Shrink only the widest captions first so shorter captions remain full whenever possible.
        while (excess > 0) {
            int widest = 0;
            for (int g = 1; g < captions.length; g++) if (captions[g] > captions[widest]) widest = g;
            if (captions[widest] == 0) break;
            captions[widest]--;
            excess--;
        }
        for (int g = 0; g < captions.length; g++) {
            var group = groups.get(g);
            if (captions[g] > 0) {
                bonusCaption(group, x, y + (smallHeight - 8) / 2, captions[g], y, smallHeight);
                x += captions[g] + 4;
            }
            bonusPlaces(group, x, y, small, smallHeight);
            x += places(group) * (small + 1) - 1 + 10;
        }
    }

    private boolean canTarget(BonusGroup group) {
        return group.target() != null && (draft.target == group.target() || !draft.bonusFull(group.target()));
    }

    private void bonusCaption(BonusGroup group, int x, int textY, int width, int hitY, int hitHeight) {
        if (width <= 0) return;
        var target = group.target();
        boolean cut = width(group.caption()) > width;
        String caption = !cut || target == null ? group.caption() : switch (target) {
            case DORA -> I18n.format("ui.mchjong.dora.short");
            case URA -> I18n.format("ui.mchjong.ura.short");
            default -> group.caption();
        };
        MahjongUi.text(caption, x, textY, width, target != null && target == draft.target ? GOLD : MUTED, true);
        boolean active = canTarget(group);
        if (active || cut) click(x, hitY, width, hitHeight, active ? () -> focus(target) : null, cut ? group.caption() : null);
    }

    private void bonusPlaces(BonusGroup group, int x, int y, int small, int smallHeight) {
        for (int i = 0; i < places(group); i++, x += small + 1) {
            boolean hover = hovered(x, y, small, smallHeight);
            if (i < group.tiles().size()) {
                int tile = group.tiles().get(i);
                drawTile(tile, x, y, small, false, false, hover);
                click(x, y, small, smallHeight, () -> { draft.remove(tile); evaluate(); }, tileName(tile));
                continue;
            }
            boolean active = canTarget(group);
            slot(x, y, small, active && hover && (compact && situationPage || draft.target != group.target()));
            if (group.target() != null && group.target() == draft.target) focusBar(x, y + smallHeight + 1, small);
            if (active) click(x, y, small, smallHeight, () -> focus(group.target()), null);
        }
    }

    private void palette() {
        groove(left, areaTop, inputWidth, paletteHeight, false, false);
        int columns = draft.hasRed() ? 10 : 9, redGap = draft.hasRed() ? 4 : 0;
        int startX = left + (inputWidth - columns * paletteTile - (columns - 1) * paletteGap - redGap) / 2;
        int height = Math.round(paletteTile * ratio()), step = height + Math.max(2, paletteTile / 8) + 2;
        int y = areaTop + (paletteHeight - (draft.palette.size() * step - 2)) / 2;
        for (var row : draft.palette) {
            for (int c = 0; c < row.size(); c++) {
                int face = row.get(c), x = startX + c * (paletteTile + paletteGap) + (c == 9 ? redGap : 0);
                if (face == Tile.ABSENT) continue;
                boolean possible = !draft.selection(face).isEmpty();
                drawTile(face, x, y, paletteTile, false, !possible, possible && hovered(x, y, paletteTile, height));
                click(x, y, paletteTile, height, possible ? () -> { draft.add(draft.selection(face)); evaluate(); } : null, tileName(face));
            }
            y += step;
        }
    }

    // The circumstances of the win.

    private void situation() {
        groove(gridX, gridY, gridWidth, gridHeight, false, false);
        var cells = fields(false);
        var toggles = fields(true);
        int columns = gridColumns(gridWidth), rows = Math.ceilDiv(cells.size(), columns), rowHeight = MIN_GRID_ROW, scrollbar = 0;
        int inner = Math.max(1, gridHeight - 2 * GRID_PAD);
        var checks = checks(toggles, gridWidth);
        if (rows * MIN_GRID_ROW + checks.lines() * CheckFlow.LINE_HEIGHT <= inner) {
            if (rows > 0) rowHeight = Math.clamp((inner - checks.lines() * CheckFlow.LINE_HEIGHT) / rows, MIN_GRID_ROW, MAX_GRID_ROW);
        } else {
            scrollbar = SCROLLBAR;
            checks = checks(toggles, gridWidth - scrollbar);
            int first = rows + checks.lines(), sum = 0;
            while (first > 0 && (sum += first <= rows ? rowHeight : CheckFlow.LINE_HEIGHT) <= inner) first--;
            maxSituationScroll = Math.min(first, rows + checks.lines() - 1);
        }
        situationFirst = Math.clamp(situationFirst, 0, maxSituationScroll);
        situationHeight = rows * rowHeight + checks.lines() * CheckFlow.LINE_HEIGHT;

        int cellWidth = (gridWidth - 2 * GRID_PAD - scrollbar - (columns - 1) * GAP) / columns;
        int y = gridY + GRID_PAD, bottom = gridY + gridHeight - GRID_PAD;
        peekTop = Integer.MAX_VALUE;
        for (int line = situationFirst; line < rows + checks.lines() && y < bottom; line++) {
            int height = line < rows ? rowHeight : CheckFlow.LINE_HEIGHT;
            // The line cut off at the bottom shows that there is more; clicking it scrolls on.
            boolean peek = line > situationFirst && y + height > bottom;
            if (peek) {
                peekTop = y;
                scissor(gridX + 1, gridY + 1, gridX + gridWidth - SCROLLBAR - 1, gridY + gridHeight - 1);
            }
            if (line < rows) for (int i = line * columns; i < Math.min(cells.size(), (line + 1) * columns); i++) {
                int column = i - line * columns, x = gridX + GRID_PAD + column * (cellWidth + GAP);
                cell(cells.get(i), x, y, column == columns - 1 ? gridX + gridWidth - GRID_PAD - scrollbar - x : cellWidth, height, peek);
            }
            for (int i = 0; i < toggles.size(); i++) {
                var place = checks.items().get(i);
                if (place.line() == line - rows) check(toggles.get(i), gridX + GRID_PAD + CHECK_INSET + place.x(), y, place.width(), peek);
            }
            if (peek) endScissor();
            y += height;
        }
        if (maxSituationScroll > 0) {
            int track = Math.max(12, inner), thumb = situationThumb(track);
            scrollTrack(gridX + gridWidth - 4, gridY + GRID_PAD, track, situationFirst * (track - thumb) / maxSituationScroll, thumb);
        }
    }

    private int situationThumb(int track) {
        return Math.min(track, Math.max(12, track * Math.max(1, gridHeight - 2 * GRID_PAD) / Math.max(1, situationHeight)));
    }

    private static void scrollTrack(int x, int y, int height, int thumbTop, int thumb) {
        drawRect(x, y, x + 2, y + height, INPUT);
        drawRect(x, y + thumbTop, x + 2, y + thumbTop + thumb, BRASS);
    }

    /** The background of a list row, lit while it can be clicked and the mouse is on it. */
    private boolean row(int x, int y, int width, int height, boolean active, boolean underlined) {
        boolean lit = active && hovered(x, y, width, height);
        if (lit) {
            drawRect(x, y, x + width, y + height, HOVER);
            outline(x, y, width, height, 0xff457567);
        } else if (underlined) drawRect(x + 4, y + height - 1, x + width - 4, y + height, INPUT);
        return lit;
    }

    /** A win on the last tile is a single fact, but the name of its scoring pattern depends on the winning method. */
    private String toggleLabel(CalculatorField field) {
        boolean discard = field.id().equals("last_tile") && !"self_draw".equals(draft.situation.values().get("method"));
        return text("field." + field.id() + (discard ? ".discard" : ""));
    }

    private void check(CalculatorField field, int x, int y, int width, boolean peek) {
        boolean active = draft.applicable(field);
        String label = toggleLabel(field);
        if (!peek) {
            row(x, y, width, CheckFlow.LINE_HEIGHT, active, false);
            click(x, y, width, CheckFlow.LINE_HEIGHT, active ? () -> { draft.toggle(field); evaluate(); } : null,
                width(label) + 18 > width ? label : null);
        }
        checkbox(x + 2, y + (CheckFlow.LINE_HEIGHT - 10) / 2, "true".equals(draft.value(field)), active);
        MahjongUi.text(label, x + 16, y + (CheckFlow.LINE_HEIGHT - 8) / 2, width - 18, !active ? DISABLED : peek ? MUTED : IVORY, true);
    }

    private String option(CalculatorField field, String option) {
        return CalculatorDraft.WINDS.contains(option) ? I18n.format("wind.mchjong." + option)
            : text("field." + field.id() + "." + option);
    }

    private int optionWidth(CalculatorField field, String option) {
        // The seats of one row share the width of the widest, so they stay in place when the winner's seat changes.
        boolean seat = CalculatorDraft.seatChoiceField(field.id()) && CalculatorDraft.WINDS.contains(option);
        int widest = seat ? CalculatorDraft.WINDS.stream().mapToInt(wind -> width(option(field, wind))).max().getAsInt()
            : width(option(field, option));
        return Math.max(18, widest + CAPTION_PADDING + 2);
    }

    private void cell(CalculatorField field, int x, int y, int width, int height, boolean peek) {
        String label = text("field." + field.id()), value = draft.value(field);
        boolean count = field.type() == CalculatorField.Type.COUNT;
        var options = count ? List.<String>of() : draft.choiceOptions(field);
        var valid = options.stream().filter(option -> draft.isChoiceApplicable(field, option)).toList();
        boolean active = count ? draft.applicable(field) : valid.size() >= 2;
        int textY = y + (height - 8) / 2, buttonHeight = Math.clamp(height - 2, 14, 18);
        if (peek) {
            MahjongUi.text(label, x + 8, textY, width - 8, active ? MUTED : DISABLED, true);
            return;
        }
        int labelWidth;
        if (count) {
            int max = draft.effectiveMax(field), number = draft.count(field, max), step = isShiftKeyDown() ? 10 : 1;
            String shown = Integer.toString(number);
            int button = Math.max(15, buttonHeight), buttonY = y + (height - buttonHeight) / 2, valueWidth = Math.max(18, width(shown) + 8);
            int plus = x + width - 2 - button, valueX = plus - valueWidth, minus = valueX - button;
            row(x, y, width, height, false, true);
            button(minus, buttonY, button, buttonHeight, "-", Style.TILE,
                active && number > field.min() ? () -> step(field, -step) : null);
            button(plus, buttonY, button, buttonHeight, "+", Style.TILE, active && number < max ? () -> step(field, step) : null);
            line(shown, valueX + (valueWidth - width(shown)) / 2, textY, active ? IVORY : DISABLED);
            if (active) countRows.add(new CountRow(minus, buttonY, plus + button - minus, buttonHeight, field));
            labelWidth = minus - x - 12;
        } else {
            int choices = -2;
            for (var option : options) choices += optionWidth(field, option) + 2;
            if (options.size() < 2 || options.size() > 4 || 8 + width(label) + 6 + choices + 2 > width) {
                choiceRow(field, label, value, options.stream().filter(o -> valid.contains(o) || o.equals(value)).toList(),
                    active, x, y, width, height);
                return;
            }
            row(x, y, width, height, false, true);
            int buttonX = x + width - 2 - choices, buttonY = y + Math.max(2, (height - buttonHeight) / 2 + 1);
            for (var option : options) {
                int span = optionWidth(field, option);
                button(buttonX, buttonY, span, buttonHeight, option(field, option), option.equals(value) ? Style.SELECTED : Style.DOWN,
                    active && valid.contains(option) ? () -> { draft.set(field, option); evaluate(); } : null);
                buttonX += span + 2;
            }
            labelWidth = width - choices - 14;
        }
        MahjongUi.text(label, x + 8, textY, labelWidth, active ? IVORY : DISABLED, true);
        if (width(label) > labelWidth) tip(x + 8, y, labelWidth, height, label);
    }

    private void step(CalculatorField field, int delta) { if (draft.step(field, delta)) evaluate(); }

    /** A choice with too many or too long options for buttons: its value opens the list of those that apply. */
    private void choiceRow(CalculatorField field, String label, String value, List<String> options, boolean active,
                           int x, int y, int width, int height) {
        String shown = "none".equals(value) && !options.contains(value) ? I18n.format("settings.mchjong.none") : option(field, value);
        int valueWidth = Math.min(width / 2, width(shown)), room = width - valueWidth - 38, textY = y + (height - 8) / 2;
        boolean open = dropdown != null && dropdown.anchoredAt(x, y), lit = row(x, y, width, height, active, true);
        int color = !active ? DISABLED : lit || open ? IVORY : MUTED;
        MahjongUi.text(label, x + 8, textY, room, active ? IVORY : DISABLED, true);
        MahjongUi.text(shown, x + width - valueWidth - 22, textY, valueWidth, color, true);
        (open ? Icon.UP : Icon.DROP).draw(x + width - 17, y + (height - 5) / 2, color);
        click(x, y, width, height, !active ? null : () -> dropdown = new Dropdown(x, y, width, height, 0,
            options.stream().map(option -> option(field, option)).toList(), options.indexOf(value), chosen -> {
                draft.set(field, options.get(chosen));
                evaluate();
            }), width(label) > room || width(shown) > valueWidth ? label + ": " + shown : null);
    }

    // The result.

    private record Part(String text, int color) {}

    /** The result in one line under the circumstances in compact mode. */
    private void summary() {
        groove(left, summaryY, span, SUMMARY_HEIGHT, false, false);
        var parts = summaryParts();
        int x = left + 6, right = left + span - 6;
        boolean cut = false;
        for (var part : parts) {
            int room = right - x;
            MahjongUi.text(part.text(), x, summaryY + (SUMMARY_HEIGHT - 8) / 2, room, part.color(), true);
            cut |= width(part.text()) > room;
            x += width(part.text()) + 8;
        }
        if (cut) tip(left, summaryY, span, SUMMARY_HEIGHT, String.join("  ", parts.stream().map(Part::text).toList()));
    }

    private List<Part> summaryParts() {
        return switch (result()) {
            case null -> List.of();
            case CalculatorResult.Invalid invalid -> List.of(new Part(invalidText(invalid), NEGATIVE));
            case CalculatorResult.Incomplete _ -> List.of(new Part(incomplete(), MUTED));
            case CalculatorResult.NotReady progress ->
                List.of(new Part(state(progress.shanten()), GOLD), new Part(effective(progress.effective()), MUTED));
            case CalculatorResult.NotWinning choices when choices.discards().isEmpty() ->
                List.of(new Part(text("not_winning"), NEGATIVE));
            case CalculatorResult.NotWinning choices -> List.of(new Part(text("discards"), GOLD),
                new Part(text("discards.best", state(choices.discards().getFirst().shanten())), MUTED));
            case CalculatorResult.Ready ready -> List.of(new Part(waits(ready), GOLD));
            case CalculatorResult.Complete complete -> {
                var score = complete.score();
                var parts = new ArrayList<Part>();
                String headline = CalculatorReceipt.headline(score.nativeScore()), grade = grade(score);
                if (score.qualifies()) parts.add(new Part(signed(score.winnerGain()), deltaColor(score.winnerGain())));
                if (headline != null) parts.add(new Part(headline, score.qualifies() ? IVORY : MUTED));
                if (!score.qualifies()) parts.add(new Part(text("unqualified"), NEGATIVE));
                else if (!grade.isEmpty()) parts.add(new Part(grade, GOLD));
                yield parts;
            }
        };
    }

    private static String signed(long value) { return value > 0 ? "+" + value : Long.toString(value); }

    private String grade(CalculatorScore score) {
        return score.nativeScore() instanceof HandScore riichi ? TableResultState.riichiGrade(riichi, draft.owner() == 0) : "";
    }

    private String invalidText(CalculatorResult.Invalid invalid) {
        return text(switch (invalid.reason()) {
            case "void_suit", "flower_event" -> "invalid." + invalid.reason();
            default -> "invalid";
        });
    }

    private String incomplete() { return text("incomplete", Math.max(1, draft.needed())); }

    /** A ready hand or the distance from one, in the variant's words. */
    private String state(int shanten) { return shanten == 0 ? text("ready") : text("shanten." + (shanten == 1 ? "one" : "other"), shanten); }

    private String waits(CalculatorResult.Ready ready) {
        return waits(ready.waits().size(), ready.waits().stream().mapToInt(CalculatorResult.Wait::remaining).sum());
    }

    private String waits(int kinds, int remaining) { return text("waits." + (kinds == 1 ? "one" : "other"), kinds, remaining); }

    private String effective(List<CalculatorResult.Effective> tiles) {
        return text("effective." + (tiles.size() == 1 ? "one" : "other"), tiles.size(),
            tiles.stream().mapToInt(CalculatorResult.Effective::remaining).sum());
    }

    private void results() {
        int buttonHeight = areaHeight >= 180 ? 20 : 18, bottom = areaTop + areaHeight, footer = bottom - buttonHeight;
        String points = text("standings"), details = I18n.format("calculator.mchjong.details");
        if (evaluation != null && result() instanceof CalculatorResult.Complete complete && complete.score().qualifies()) {
            var shown = evaluation;
            Runnable open = () -> receipt = new CalculatorReceipt(this, shown.input(), complete.score(), shown.fu());
            int pointsNeed = width(points) + CAPTION_PADDING + 4, detailsNeed = width(details) + CAPTION_PADDING + 4;
            int extra = resultsWidth - 4 - pointsNeed - detailsNeed;
            if (extra >= 0) {
                int first = pointsNeed + extra / 2;
                button(resultsX, footer, first, buttonHeight, points, Style.TILE, this::openStandings);
                button(resultsX + first + 4, footer, resultsWidth - 4 - first, buttonHeight, details, Style.TILE, open);
            } else {
                button(resultsX, footer, resultsWidth, buttonHeight, points, Style.TILE, this::openStandings);
                footer -= buttonHeight + 4;
                button(resultsX, footer, resultsWidth, buttonHeight, details, Style.TILE, open);
            }
        } else button(resultsX, footer, resultsWidth, buttonHeight, points, Style.TILE, this::openStandings);
        resultsBoxHeight = Math.max(24, footer - 4 - areaTop);

        groove(resultsX, areaTop, resultsWidth, resultsBoxHeight, false, false);
        int inner = Math.max(1, resultsBoxHeight - 2 * PAD), width = Math.max(1, resultsWidth - 2 * PAD);
        resultsContentHeight = content(false, 0, width, inner);
        if (resultsContentHeight > inner) {
            width = Math.max(1, width - SCROLLBAR);
            resultsContentHeight = content(false, 0, width, inner);
        }
        maxResultsScroll = Math.max(0, resultsContentHeight - inner);
        resultsScroll = Math.clamp(resultsScroll, 0, maxResultsScroll);
        scissor(resultsX + 1, areaTop + 1, resultsX + resultsWidth - (maxResultsScroll > 0 ? SCROLLBAR : 1), areaTop + resultsBoxHeight - 1);
        content(true, areaTop + PAD - resultsScroll, width, inner);
        endScissor();
        if (maxResultsScroll > 0) {
            int track = Math.max(12, resultsBoxHeight - 6), thumb = Math.max(12, track * inner / resultsContentHeight);
            scrollTrack(resultsX + resultsWidth - 4, areaTop + 3, track, resultsScroll * (track - thumb) / maxResultsScroll, thumb);
        }
    }

    /** Draws the result from {@code top} when {@code paint}; returns its height. */
    private int content(boolean paint, int top, int width, int viewport) {
        int x = resultsX + PAD;
        return switch (result()) {
            case null -> 0;
            case CalculatorResult.Invalid invalid -> wrapped(paint, invalidText(invalid), x, top, width, NEGATIVE);
            case CalculatorResult.Incomplete _ -> wrapped(paint, incomplete(), x, top, width, MUTED);
            case CalculatorResult.NotReady progress -> notReady(paint, progress, x, top, width);
            case CalculatorResult.NotWinning choices when choices.discards().isEmpty() ->
                wrapped(paint, text("not_winning"), x, top, width, NEGATIVE);
            case CalculatorResult.NotWinning choices -> discards(paint, choices.discards(), x, top, width);
            case CalculatorResult.Ready ready -> waits(paint, ready, x, top, width);
            case CalculatorResult.Complete complete -> score(paint, complete.score(), x, top, width, viewport);
        } - top;
    }

    /** Returns the bottom of the wrapped text. */
    private int wrapped(boolean paint, String text, int x, int y, int width, int color) {
        for (var line : wrap(text, Math.max(20, width))) {
            if (paint) line(line, x, y, color);
            y += 10;
        }
        return y;
    }

    /** The font breaks a line of Chinese or Japanese text anywhere; a number stays in one piece here. */
    private List<String> wrap(String text, int width) {
        var lines = new ArrayList<String>();
        while (!text.isEmpty()) {
            int end = fontRenderer.listFormattedStringToWidth(text, width).getFirst().length();
            if (end > 0 && end < text.length() && numeric(text.charAt(end - 1)) && numeric(text.charAt(end))) {
                int from = end - 1, to = end + 1;
                while (from > 0 && numeric(text.charAt(from - 1))) from--;
                while (to < text.length() && numeric(text.charAt(to))) to++;
                if (text.substring(from, to).chars().anyMatch(Character::isDigit)) end = from > 0 ? from : to;
            }
            lines.add(text.substring(0, end));
            text = text.substring(end);
            if (text.startsWith(" ") || text.startsWith("\n")) text = text.substring(1);
        }
        return lines;
    }

    private static boolean numeric(char c) { return Character.isDigit(c) || "+-,.".indexOf(c) >= 0; }

    private int clipTop() { return areaTop + 1; }
    private int clipBottom() { return areaTop + resultsBoxHeight - 1; }

    private boolean hoveredResult(int x, int y, int width, int height) {
        return mouseY >= clipTop() && mouseY < clipBottom() && hovered(x, y, width, height);
    }

    /** A clickable part of the results, as far as it is scrolled into view. */
    private void clickResult(int x, int y, int width, int height, Runnable action, String tooltip) {
        int top = Math.max(y, clipTop()), bottom = Math.min(y + height, clipBottom());
        if (bottom > top) click(x, top, width, bottom - top, action, tooltip);
    }

    private void win(int kind) { if (draft.setWinningKind(kind)) evaluate(); }

    private int waits(boolean paint, CalculatorResult.Ready ready, int x, int y, int width) {
        y = wrapped(paint, waits(ready), x, y, width, GOLD) + 2;
        int tile = width >= 180 ? 16 : 14, tileHeight = Math.round(tile * ratio()) + Math.max(2, tile / 8);
        int height = Math.max(tileHeight + 4, 24);
        String discard = StatisticsUi.discardWin(variant()), selfDraw = StatisticsUi.selfDraw(variant());
        for (var wait : ready.waits()) {
            if (paint) {
                var copies = draft.freeOfKind(wait.kind());
                int shown = copies.isEmpty() ? wait.kind() * 4 : copies.getFirst();
                boolean hover = !copies.isEmpty() && hoveredResult(x, y, width, height);
                if (hover) drawRect(x, y, x + width, y + height - 1, HOVER);
                drawRect(x + 2, y + height - 1, x + width - 2, y + height, INPUT);
                drawTile(shown, x + 2, y + (height - tileHeight) / 2, tile, false, wait.remaining() == 0, hover);
                int countX = x + tile + 5, textX = countX + width("4") + 5, room = Math.max(0, x + width - textX - 2);
                line(Integer.toString(wait.remaining()), countX, y + (height - 8) / 2, wait.remaining() == 0 ? NEGATIVE : IVORY);
                String discardValue = waitValue(wait.discardWin()), selfDrawValue = waitValue(wait.selfDraw());
                boolean cut = waitLine(discard, discardValue, textX, y + (height - 18) / 2, room, wait.discardWin() != null)
                    | waitLine(selfDraw, selfDrawValue, textX, y + (height - 18) / 2 + 10, room, wait.selfDraw() != null);
                clickResult(x, y, width, height, copies.isEmpty() ? null : () -> win(wait.kind()), !cut ? tileName(shown)
                    : tileName(shown) + "\n" + text("wait.line", discard, discardValue) + "\n" + text("wait.line", selfDraw, selfDrawValue));
            }
            y += height;
        }
        return y;
    }

    /** The winner's gain as a bare signed number, as the seat rows under the score show it. */
    private String waitValue(CalculatorScore score) { return score == null ? text("wait.no_win") : signed(score.winnerGain()); }

    private boolean waitLine(String method, String value, int x, int y, int width, boolean wins) {
        int valueWidth = Math.min(width, width(value)), methodWidth = Math.max(0, width - valueWidth - 4), color = wins ? IVORY : MUTED;
        MahjongUi.text(method, x, y, methodWidth, color, true);
        MahjongUi.text(value, x + width - valueWidth, y, valueWidth, color, true);
        return width(method) > methodWidth || width(value) > valueWidth;
    }

    private int notReady(boolean paint, CalculatorResult.NotReady progress, int x, int y, int width) {
        y = wrapped(paint, state(progress.shanten()), x, y, width, GOLD);
        y = wrapped(paint, effective(progress.effective()), x, y, width, MUTED) + 4;
        int tile = 14, face = Math.round(tile * ratio()), height = face + Math.max(2, tile / 8), cell = tile + 9 + width("4");
        int perRow = Math.max(1, (width + 4) / cell);
        for (int i = 0; paint && i < progress.effective().size(); i++) {
            var effective = progress.effective().get(i);
            int cx = x + i % perRow * cell, cy = y + i / perRow * (height + 4);
            var copies = draft.freeOfKind(effective.kind());
            int shown = copies.isEmpty() ? effective.kind() * 4 : copies.getFirst();
            boolean none = effective.remaining() == 0;
            drawTile(shown, cx, cy, tile, false, none, !copies.isEmpty() && hoveredResult(cx, cy, cell - 4, height));
            line(Integer.toString(effective.remaining()), cx + tile + 2, cy + face - 8, none ? NEGATIVE : IVORY);
            clickResult(cx, cy, cell - 4, height, copies.isEmpty() ? null : () -> win(effective.kind()), tileName(shown));
        }
        return y + Math.ceilDiv(progress.effective().size(), perRow) * (height + 4);
    }

    private int discards(boolean paint, List<CalculatorResult.Discard> choices, int x, int y, int width) {
        int best = choices.getFirst().shanten();
        y = wrapped(paint, text("discards"), x, y, width, GOLD);
        y = wrapped(paint, text("discards.best", state(best)), x, y, width, MUTED) + 2;
        var held = new ArrayList<>(evaluation.input().concealed());
        if (evaluation.input().winningTile() != null) held.add(evaluation.input().winningTile());
        int size = width >= 180 ? 16 : 14, tileHeight = Math.round(size * ratio()) + Math.max(2, size / 8);
        int height = Math.max(tileHeight + 4, 24), textX = x + size + 7, room = Math.max(0, x + width - textX - 2);
        for (var choice : choices) {
            if (paint) {
                int tile = held.stream().filter(t -> Tile.kind(t) == choice.kind()).min(Comparator.comparing(Tile::red)).orElseThrow();
                boolean dimmed = choice.shanten() > best, hover = hoveredResult(x, y, width, height);
                String state = state(choice.shanten()), effective = choice.shanten() != 0 ? effective(choice.effective())
                    : waits(choice.effective().size(), choice.effective().stream().mapToInt(CalculatorResult.Effective::remaining).sum());
                if (hover) drawRect(x, y, x + width, y + height - 1, HOVER);
                drawRect(x + 2, y + height - 1, x + width - 2, y + height, INPUT);
                drawTile(tile, x + 2, y + (height - tileHeight) / 2, size, false, dimmed, hover);
                MahjongUi.text(state, textX, y + (height - 18) / 2, room, dimmed ? MUTED : GOLD, true);
                MahjongUi.text(effective, textX, y + (height - 18) / 2 + 10, room, dimmed ? DISABLED : IVORY, true);
                String tip = text("discard", tileName(tile));
                if (width(state) > room || width(effective) > room) tip += "\n" + state + "\n" + effective;
                clickResult(x, y, width, height, () -> { if (draft.discard(tile)) evaluate(); }, tip);
            }
            y += height;
        }
        return y;
    }

    private int score(boolean paint, CalculatorScore score, int x, int y, int width, int viewport) {
        String headline = CalculatorReceipt.headline(score.nativeScore()), grade = grade(score);
        if (score.qualifies()) {
            String gain = signed(score.winnerGain());
            int scale = width(gain) * 2 <= width && viewport >= 96 ? 2 : 1;
            big(paint, gain, x, y, deltaColor(score.winnerGain()), scale, -1);
            y += scale * 8 + 4;
        }
        if (headline != null) {
            int color = score.qualifies() ? IVORY : MUTED;
            if (width(headline) > width) y = wrapped(paint, headline, x, y, width, color) + 2;
            else {
                int scale = width(headline) * 2 <= width ? 2 : 1, used = big(paint, headline, x, y, color, scale, -1) + 8;
                if (score.qualifies() && !grade.isEmpty() && used + width(grade) <= width) {
                    if (paint) line(grade, x + used, y + (scale == 2 ? 6 : 0), GOLD);
                    grade = "";
                }
                y += scale * 8 + 4;
            }
        }
        if (!score.qualifies()) return wrapped(paint, text("unqualified"), x, y, width, NEGATIVE);
        if (!grade.isEmpty()) y = wrapped(paint, grade, x, y, width, GOLD) + 2;
        var next = evaluation.next();
        if (next != null) y = wrapped(paint, I18n.format("calculator.mchjong.next_han",
            next.limit() == null ? I18n.format("ui.mchjong.han_fu", next.han(), next.fu())
                : I18n.format(ScoreAnnouncements.SUBTITLES.get(next.limit())), next.gain()), x, y, width, MUTED) + 2;
        if (paint) drawRect(x, y, x + width, y + 1, INPUT);
        y += 5;
        int owner = draft.owner(), step = viewport >= 110 ? 12 : 10;
        for (int seat = 0; seat < score.deltas().size(); seat++) {
            if (paint) {
                long delta = score.deltas().get(seat);
                String name = seatName(seat), amount = signed(delta);
                int room = Math.max(0, width - width(amount) - 4);
                MahjongUi.text(name, x, y, room, seat == owner ? GOLD : MUTED, true);
                if (width(name) > room && room > 0) clickResult(x, y, room, 10, null, name);
                line(amount, x + width - width(amount), y, deltaColor(delta));
            }
            y += seat == score.deltas().size() - 1 ? 9 : step;
        }
        return y;
    }

    // Input.

    @Override protected void keyTyped(char character, int key) {
        if (subpage != null) {
            try { subpage.type(character, key); }
            catch (IOException impossible) { throw new java.io.UncheckedIOException(impossible); }
        } else if (dropdown != null) dropdown.keyTyped(key);
        else if (standings != null || receipt != null) {
            if (key == Keyboard.KEY_ESCAPE) closePage();
            else if (standings != null) standings.keyTyped(character, key);
            else if (key == Keyboard.KEY_TAB) receipt.tab();
        } else if (key == Keyboard.KEY_ESCAPE) close();
        else if (key == Keyboard.KEY_BACK && draft.backspace()) evaluate();
    }

    private void scrollResultsAt(int y) {
        int inner = Math.max(1, resultsBoxHeight - 2 * PAD), track = Math.max(12, resultsBoxHeight - 6);
        int thumb = Math.max(12, track * inner / Math.max(1, resultsContentHeight));
        resultsScroll = scrollAt(y - areaTop - 3, track, thumb, maxResultsScroll);
    }

    private void scrollSituationAt(int y) {
        int track = Math.max(12, gridHeight - 2 * GRID_PAD);
        situationFirst = scrollAt(y - gridY - GRID_PAD, track, situationThumb(track), maxSituationScroll);
    }

    private static int scrollAt(int y, int track, int thumb, int max) {
        return track <= thumb ? 0 : Math.clamp(Math.round((y - thumb / 2f) * max / (track - thumb)), 0, max);
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        if (subpage != null) {
            try { subpage.click(x, y, button); }
            catch (IOException impossible) { throw new java.io.UncheckedIOException(impossible); }
            return;
        }
        if (dropdown != null) {
            dropdown.mouseClicked(x, y, button);
            return;
        }
        if (standings != null) standings.mouseClicked(x, y, button);
        if (button != 0 || receipt != null && receipt.click(x, y)) return;
        if (standings == null && receipt == null) {
            if ((!compact || !situationPage) && maxResultsScroll > 0
                && over(x, y, resultsX + resultsWidth - SCROLLBAR, areaTop, SCROLLBAR, resultsBoxHeight)) {
                draggingResults = true;
                scrollResultsAt(y);
                return;
            }
            if (maxSituationScroll > 0 && over(x, y, gridX, gridY, gridWidth, gridHeight)) {
                if (x >= gridX + gridWidth - SCROLLBAR) {
                    draggingSituation = true;
                    scrollSituationAt(y);
                    return;
                }
                if (y >= peekTop) {
                    situationFirst++;
                    return;
                }
            }
        }
        for (var hit : List.copyOf(hits)) if (hit.action() != null && hit.contains(x, y)) {
            playClick();
            hit.action().run();
            return;
        }
    }

    void mouseDrag(int x, int y, int button, long elapsed) {
        if (subpage != null) subpage.drag(x, y, button, elapsed);
        else if (button != 0) return;
        else if (dropdown != null) dropdown.drag(y);
        else if (draggingResults) scrollResultsAt(y);
        else if (draggingSituation) scrollSituationAt(y);
    }

    void mouseRelease(int x, int y, int button) {
        if (subpage != null) subpage.release(x, y, button);
        draggingResults = draggingSituation = false;
        if (dropdown != null) dropdown.dragging = false;
    }

    @Override protected void mouseClickMove(int x, int y, int button, long elapsed) { mouseDrag(x, y, button, elapsed); }
    @Override protected void mouseReleased(int x, int y, int button) { mouseRelease(x, y, button); }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scroll(wheel);
    }

    void scroll(int wheel) {
        int direction = Integer.signum(wheel);
        if (subpage != null) subpage.scroll(wheel);
        else if (dropdown != null) dropdown.scroll(direction);
        else if (standings == null && receipt == null) {
            for (var row : countRows) if (hovered(row.x(), row.y(), row.width(), row.height())
                && draft.step(row.field(), direction * (isShiftKeyDown() ? 10 : 1))) {
                evaluate();
                return;
            }
            if (compact && situationPage || !hovered(resultsX, areaTop, resultsWidth, resultsBoxHeight)) {
                if (hovered(gridX, gridY, gridWidth, gridHeight))
                    situationFirst = Math.clamp(situationFirst - direction, 0, maxSituationScroll);
            } else resultsScroll = Math.clamp(resultsScroll - direction * 18, 0, maxResultsScroll);
        }
    }

    /**
     * A list of choices below the button or row that opens it, or above it when there is more room there, scrolling when
     * the choices do not fit. The current choice carries a check mark. Clicking outside the list closes it.
     */
    private final class Dropdown {
        private static final int ROW = 20, INSET = 2;
        private final int anchorX, anchorY, x, y, width, rows;
        private final List<String> labels;
        private final int selected;
        private final IntConsumer pick;
        private int first, focused;
        private boolean dragging;

        Dropdown(int anchorX, int anchorY, int anchorWidth, int anchorHeight, int minimum, List<String> labels, int selected, IntConsumer pick) {
            this.anchorX = anchorX;
            this.anchorY = anchorY;
            this.labels = labels;
            this.selected = selected;
            this.pick = pick;
            int top = panelY + ResultFrame.PANEL_MARGIN, bottom = panelY + panelHeight - ResultFrame.PANEL_MARGIN;
            int above = anchorY - 2 - top, below = bottom - anchorY - anchorHeight - 2;
            boolean upwards = below < labels.size() * ROW + 2 * INSET && above > below;
            rows = Math.clamp(((upwards ? above : below) - 2 * INSET) / ROW, 1, labels.size());
            int widest = labels.stream().mapToInt(CalculatorScreen.this::width).max().orElse(0);
            int right = anchorX + anchorWidth;
            width = Math.clamp(widest + 32 + 2 * INSET + (scrolls() ? SCROLLBAR : 0), minimum, right - left);
            x = right - width;
            y = upwards ? anchorY - 2 - height() : anchorY + anchorHeight + 2;
            focus(Math.max(0, selected));
        }

        private boolean scrolls() { return rows < labels.size(); }
        private int height() { return rows * ROW + 2 * INSET; }
        private int rowWidth() { return width - 2 * INSET - (scrolls() ? SCROLLBAR : 0); }
        private int thumb() { return Math.max(12, rows * ROW * rows / labels.size()); }
        boolean anchoredAt(int x, int y) { return anchorX == x && anchorY == y; }

        private void focus(int index) {
            focused = Math.clamp(index, 0, labels.size() - 1);
            first = Math.clamp(first, Math.max(0, focused - rows + 1), Math.min(focused, labels.size() - rows));
        }

        void scroll(int direction) { first = Math.clamp(first - direction, 0, labels.size() - rows); }
        void drag(int y) { if (dragging) first = scrollAt(y - this.y - INSET, rows * ROW, thumb(), labels.size() - rows); }

        void draw(int mouseX, int mouseY) {
            menuSurface(x, y, width, height());
            for (int i = first; i < first + rows; i++) {
                int rowY = y + INSET + (i - first) * ROW, rowX = x + INSET;
                boolean hover = over(mouseX, mouseY, rowX, rowY, rowWidth(), ROW);
                if (hover) drawRect(rowX, rowY, rowX + rowWidth(), rowY + ROW, HOVER);
                else drawRect(rowX + 4, rowY + ROW - 1, rowX + rowWidth() - 4, rowY + ROW, INPUT);
                if (i == focused) outline(rowX, rowY, rowWidth(), ROW, BRASS);
                MahjongUi.text(labels.get(i), rowX + 8, rowY + 6, rowWidth() - 26, IVORY, true);
                if (i == selected) Icon.CHECK.draw(rowX + rowWidth() - 15, rowY + 7, GOLD);
            }
            if (scrolls()) scrollTrack(x + width - INSET - 2, y + INSET, rows * ROW,
                first * (rows * ROW - thumb()) / (labels.size() - rows), thumb());
        }

        private void choose(int index) {
            playClick();
            dropdown = null;
            pick.accept(index);
        }

        void mouseClicked(int px, int py, int button) {
            if (!over(px, py, x, y, width, height())) dropdown = null;
            else if (button == 0 && scrolls() && px >= x + width - INSET - SCROLLBAR) {
                dragging = true;
                drag(py);
            } else if (button == 0 && over(px, py, x + INSET, y + INSET, rowWidth(), rows * ROW)) choose(first + (py - y - INSET) / ROW);
        }

        void keyTyped(int key) {
            switch (key) {
                case Keyboard.KEY_ESCAPE -> dropdown = null;
                case Keyboard.KEY_UP -> focus(focused - 1);
                case Keyboard.KEY_DOWN -> focus(focused + 1);
                case Keyboard.KEY_TAB -> focus(Math.floorMod(focused + (isShiftKeyDown() ? -1 : 1), labels.size()));
                case Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER, Keyboard.KEY_SPACE -> choose(focused);
            }
        }
    }
}
