package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.*;

/** Interactive calculator matching the main mod: live variant/rule switching, clickable waits/discards, and receipt help. */
final class CalculatorScreen extends GuiScreen {
    private static final int GAP = 6, PAD = 5, HEADER_H = 19, TOOL_H = 18, SUMMARY_H = 19, SCROLLBAR = 5;
    private static CalculatorDraft.Snapshot last;

    private record Evaluation(CalculatorResult result, NextHan next, FuBreakdown fu) {}
    private record Hit(int x, int y, int width, int height, IntConsumer click) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + width && my >= y && my < y + height; }
    }
    private record CountHit(int x, int y, int width, int height, CalculatorField field) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + width && my >= y && my < y + height; }
    }
    private record Dropdown(int x, int y, int width, List<String> labels, int selected, IntConsumer pick, int rows, int first) {}

    private final List<Hit> hits = new ArrayList<>();
    private final List<CountHit> countHits = new ArrayList<>();
    private final GuiScreen parent;
    private final List<CalculatorInput> wins;
    private Object matchRules;
    private List<Long> importedPoints;
    private List<HandCalculator.Preset> presets;
    private int winner;
    private List<String> tooltip = List.of();
    private CalculatorDraft draft;
    private boolean invalidArrangement;
    private CompletableFuture<Evaluation> result;
    private List<Long> points;
    private CalculatorStandingsPanel standings;
    private CalculatorReceipt receipt;
    private ReplayPage subpage;
    private Dropdown dropdown;
    private int variant, preset;
    private boolean situationPage;
    private int resultsScroll, maxResultsScroll, resultsContentH;
    private int situationScroll, maxSituationScroll, situationContentH;
    private boolean dragResults, dragSituation;
    private int left, span, panelX, panelY, panelW, panelH, mouseX, mouseY;
    private int resBoxX, resBoxY, resBoxW, resBoxH;
    private int sitBoxX, sitBoxY, sitBoxW, sitBoxH;

    static void open() { Minecraft.getMinecraft().displayGuiScreen(new CalculatorScreen((GuiScreen) null, List.of())); }

    static void open(CalculatorInput input, List<Long> points) {
        Minecraft.getMinecraft().displayGuiScreen(new CalculatorScreen(input, points));
    }

    private CalculatorScreen(CalculatorInput input, List<Long> points) {
        parent = null;
        wins = List.of();
        importedPoints = points == null ? null : List.copyOf(points);
        load(input);
        syncPresetSelection(input.rules());
    }

    /** Opens the player's own hand at a table, or its situation when the hand cannot be read. */
    static CalculatorScreen live(TableScreen table) { return new CalculatorScreen(table, List.of()); }

    /** Opens a hand such as a winning position from a settlement or replay; closing returns to {@code parent}. */
    CalculatorScreen(GuiScreen parent, CalculatorInput input) { this(parent, List.of(input)); }

    private CalculatorScreen(GuiScreen parent, List<CalculatorInput> wins) {
        this.parent = parent;
        this.wins = wins;
        if (!wins.isEmpty()) loadWinner(0);
        else if (parent instanceof TableScreen table) loadCurrent(table);
        else if (last != null) restoreLast();
        else select(0, 0, false);
    }

    private void restoreLast() {
        draft = CalculatorDraft.fromSnapshot(last);
        matchRules = last.matchRules();
        points = last.points() == null ? null : new ArrayList<>(last.points());
        variant = HandCalculators.all().indexOf(draft.calculator);
        presets = buildPresets(draft.calculator);
        preset = findPresetIndex(draft.rules());
        evaluate();
    }

    void saveLast() {
        if (draft != null) last = draft.snapshot(matchRules, points);
    }

    private List<HandCalculator.Preset> buildPresets(HandCalculator calculator) {
        var options = calculator.presets();
        if (matchRules == null || options.stream().anyMatch(p -> p.rules().equals(matchRules))) return options;
        if (draft != null && draft.calculator.variant() != calculator.variant()) return options;
        var expanded = new ArrayList<>(options);
        expanded.addFirst(new HandCalculator.Preset("table", "calculator.mchjong.rules.table", matchRules));
        return expanded;
    }

    private int findPresetIndex(Object rules) {
        for (int i = 0; i < presets.size(); i++) {
            if (presets.get(i).rules().equals(rules)) return i;
        }
        return 0;
    }

    private void syncPresetSelection(Object rules) {
        variant = HandCalculators.all().indexOf(draft.calculator);
        var builtIn = draft.calculator.presets();
        matchRules = builtIn.stream().anyMatch(p -> p.rules().equals(rules)) ? null : rules;
        presets = buildPresets(draft.calculator);
        preset = findPresetIndex(rules);
    }

    private void loadWinner(int index) {
        winner = Math.floorMod(index, wins.size());
        load(wins.get(winner));
    }

    private void load(CalculatorInput input) {
        hits.clear();
        dropdown = null;
        if (draft != null && input.variant() != draft.calculator.variant()) points = null;
        draft = CalculatorDraft.fromInput(input);
        syncPresetSelection(input.rules());
        situationPage = false;
        resultsScroll = situationScroll = 0;
        evaluate();
    }

    private void loadCurrent(TableScreen table) {
        var input = table.currentHand();
        invalidArrangement = input == null;
        if (input == null) {
            hits.clear();
            dropdown = null;
            situationPage = false;
            resultsScroll = situationScroll = 0;
            draft = table.blankHand();
            syncPresetSelection(draft.rules());
            evaluate();
        } else {
            load(input);
        }
    }

    private void select(int game, int rulesIndex, boolean keepHand) {
        hits.clear();
        dropdown = null;
        var calculators = HandCalculators.all();
        int nextVariant = Math.floorMod(game, calculators.size());
        var calculator = calculators.get(nextVariant);
        boolean variantChanged = draft == null || calculator.variant() != draft.calculator.variant();
        if (variantChanged) {
            points = null;
            matchRules = null;
        }
        variant = nextVariant;
        presets = buildPresets(calculator);
        preset = Math.floorMod(rulesIndex, presets.size());
        Object chosenRules = presets.get(preset).rules();
        if (keepHand && draft != null) draft.switchTo(calculator, chosenRules, variantChanged);
        else draft = new CalculatorDraft(calculator, chosenRules);
        resultsScroll = situationScroll = 0;
        evaluate();
    }

    private void switchVariant(int index) {
        var calculators = HandCalculators.all();
        if (index < 0 || index >= calculators.size() || index == variant) return;
        select(index, 0, true);
    }

    private void switchRules(int index) {
        if (index < 0 || index >= presets.size() || index == preset) return;
        preset = index;
        draft.switchTo(draft.calculator, presets.get(preset).rules(), false);
        resultsScroll = situationScroll = 0;
        evaluate();
    }

    private void close() {
        saveLast();
        if (parent instanceof TableScreen table) table.closeCalculator();
        else mc.displayGuiScreen(parent);
    }

    @Override public void onGuiClosed() {
        saveLast();
        super.onGuiClosed();
    }

    boolean showExplanationMarks() {
        return TableSettings.get().show(TableSettings.Information.EXPLANATION_MARKS);
    }

    void openHelp(String title, String description, RuleHelp.Topic topic) {
        final TableHelpPage[] holder = new TableHelpPage[1];
        Runnable backToReceipt = () -> { subpage = null; hits.clear(); };
        holder[0] = new TableHelpPage(title, description, topic, backToReceipt,
            target -> {
                var manual = new ManualPage(() -> { subpage = holder[0]; subpage.setWorldAndResolution(mc, width, height); }, target);
                manual.setWorldAndResolution(mc, width, height);
                subpage = manual;
            });
        holder[0].setWorldAndResolution(mc, width, height);
        subpage = holder[0];
        hits.clear();
    }

    @Override public void setWorldAndResolution(Minecraft mc, int width, int height) {
        super.setWorldAndResolution(mc, width, height);
        if (subpage != null) subpage.setWorldAndResolution(mc, width, height);
    }

    @Override protected void keyTyped(char character, int key) {
        if (subpage != null) {
            try { subpage.type(character, key); } catch (IOException ignored) {}
            return;
        }
        if (dropdown != null) {
            if (key == Keyboard.KEY_ESCAPE) dropdown = null;
            return;
        }
        if (standings != null || receipt != null) {
            if (key == Keyboard.KEY_ESCAPE) closePage();
            else if (standings != null) standings.keyTyped(character, key);
            else receipt.keyTyped(key);
            return;
        }
        if (key == Keyboard.KEY_ESCAPE) {
            if (situationPage) situationPage = false;
            else close();
        } else if (key == Keyboard.KEY_BACK && !situationPage) {
            if (draft.backspace()) evaluate();
        }
    }

    @Override public void updateScreen() {
        if (standings != null) standings.tick();
    }

    void closePage() {
        standings = null;
        receipt = null;
        subpage = null;
        hits.clear();
    }

    private void openStandings() {
        var input = draft.input();
        int count = input.rules() instanceof RiichiRules rules ? rules.players() : 4;
        Supplier<List<Long>> source = parent instanceof TableScreen t ? t::calculatorPoints
            : importedPoints != null ? () -> importedPoints : null;
        var live = source == null ? null : source.get();
        if (live == null || live.size() != count) source = null;
        if (points == null || points.size() != count) points = new ArrayList<>(source == null
            ? Collections.nCopies(count, CalculatorStandings.startingPoints(input.variant(), input.rules())) : live);
        hits.clear();
        standings = new CalculatorStandingsPanel(this, input, points, source);
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    private void evaluate() {
        var input = draft.input();
        var calculator = draft.calculator;
        result = CompletableFuture.supplyAsync(() -> {
            var value = calculator.evaluate(input);
            return input.variant() == MahjongVariant.RIICHI && value instanceof CalculatorResult.Complete complete
                    && complete.score().qualifies()
                ? new Evaluation(value, RiichiCalculatorDetails.nextHan(input), RiichiCalculatorDetails.fu(input))
                : new Evaluation(value, null, null);
        }).exceptionally(error -> {
            LogManager.getLogger("mchjong").error("Could not evaluate mahjong hand", error);
            return new Evaluation(new CalculatorResult.Invalid("score"), null, null);
        });
    }

    String text(String key, Object... args) {
        String specific = "calculator.mchjong." + draft.calculator.variant().key() + "." + key;
        return I18n.format(I18n.hasKey(specific) ? specific : "calculator.mchjong." + key, args);
    }

    private String tileLabel(int tile) {
        String facePreset = switch (draft.calculator.variant().key()) {
            case "riichi" -> "kanto";
            case "hong_kong", "zung_jung" -> "hong_kong";
            case "sichuan" -> "sichuan";
            case "taiwan" -> "taiwan";
            default -> "kanto";
        };
        return TileFaces.tileLabel(tile, false, facePreset);
    }

    @Override public void drawScreen(int x, int y, float ticks) {
        if (subpage != null) {
            subpage.drawScreen(x, y, ticks);
            return;
        }
        mouseX = dropdown == null ? x : -1;
        mouseY = dropdown == null ? y : -1;
        hits.clear();
        countHits.clear();
        tooltip = List.of();
        panelW = Math.min(width - 16, 560);
        panelH = Math.min(height - 16, 360);
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;
        left = panelX + 8;
        span = panelW - 16;
        panel(panelX, panelY, panelW, panelH);

        if (standings != null || receipt != null) {
            if (standings != null) standings.draw(left, span);
            else receipt.draw(left, span);
            if (!tooltip.isEmpty()) drawHoveringText(tooltip, x, y);
            return;
        }

        var evaluation = result == null ? null : result.getNow(null);
        drawHeader();
        int handTop = panelY + 8 + HEADER_H + 4;
        int handH = drawHand(handTop);
        int bodyTop = handTop + handH + GAP;
        int bottom = panelY + panelH - 8;
        if (situationPage) {
            drawSituationPage(bodyTop, bottom, evaluation);
        } else {
            drawTilesPage(bodyTop, bottom, evaluation);
        }
        if (dropdown != null) drawDropdown(x, y);
        if (!tooltip.isEmpty() && dropdown == null) drawHoveringText(tooltip, x, y);
    }

    private void drawHeader() {
        int y = panelY + 8;
        String tilesLabel = text("page.tiles");
        String sitLabel = text("page.situation");
        int tilesW = fontRenderer.getStringWidth(tilesLabel) + 12;
        int sitW = fontRenderer.getStringWidth(sitLabel) + 12;
        buttonH(left, y, tilesW, HEADER_H, tilesLabel, situationPage ? Style.DOWN : Style.SELECTED,
            _ -> { situationPage = false; dropdown = null; });
        buttonH(left + tilesW + 3, y, sitW, HEADER_H, sitLabel, situationPage ? Style.SELECTED : Style.DOWN,
            _ -> { situationPage = true; dropdown = null; });

        int tabsEnd = left + tilesW + 3 + sitW + 6;
        int avail = left + span - tabsEnd;
        var calculators = HandCalculators.all();
        var variantLabels = calculators.stream().map(c -> I18n.format("variant.mchjong." + c.variant().key())).toList();
        var ruleLabels = presets.stream().map(p -> I18n.format(p.translationKey())).toList();
        String vLabel = variantLabels.get(variant);
        String rLabel = ruleLabels.get(preset);
        int vW = Math.min(Math.max(52, avail / 2 - 2), fontRenderer.getStringWidth(vLabel) + 22);
        int rW = Math.min(Math.max(52, avail - vW - 4), fontRenderer.getStringWidth(rLabel) + 22);
        int rX = left + span - rW;
        int vX = rX - 4 - vW;
        dropdownButton(vX, y, vW, HEADER_H, vLabel, variantLabels, variant, this::switchVariant);
        tip(vX, y, vW, HEADER_H, List.of(I18n.format("calculator.mchjong.variant")));
        dropdownButton(rX, y, rW, HEADER_H, rLabel, ruleLabels, preset, this::switchRules);
        tip(rX, y, rW, HEADER_H, List.of(I18n.format("calculator.mchjong.rules")));
    }

    private record BonusGroup(String caption, List<Integer> tiles, int capacity, CalculatorDraft.Target target) {}

    private List<BonusGroup> bonusGroups() {
        var groups = new ArrayList<BonusGroup>();
        if (draft.setup.maxDoraIndicators() > 0)
            groups.add(new BonusGroup(text("target.dora"), draft.dora, draft.setup.maxDoraIndicators(), CalculatorDraft.Target.DORA));
        if (draft.setup.maxUraIndicators() > 0)
            groups.add(new BonusGroup(text("target.ura"), draft.ura,
                Math.min(draft.setup.maxUraIndicators(), Math.max(1, draft.dora.size())), CalculatorDraft.Target.URA));
        if (draft.setup.maxNorths() > 0)
            groups.add(new BonusGroup(text("target.north"), draft.norths, draft.setup.maxNorths(), CalculatorDraft.Target.NORTH));
        if (draft.setup.flowersAsTiles())
            groups.add(new BonusGroup(text("flowers"), draft.flowers, 8, null));
        return groups;
    }

    private int drawHand(int top) {
        var groups = bonusGroups();
        int tile = Math.clamp(span / 28, 12, 18);
        int tileH = tile * 3 / 2;
        int small = Math.max(9, tile * 2 / 3);
        int smallH = small * 3 / 2;
        int bonusRowH = groups.isEmpty() ? 0 : smallH + 13;
        int handH = 4 + tileH + 5 + bonusRowH + (bonusRowH > 0 ? 2 : 0);
        groove(left, top, span, handH, false, false);

        var variantEnum = draft.calculator.variant();
        int owner = draft.owner();
        var built = draft.builtMelds();
        var def = ClientVariantDefinitions.get(variantEnum);
        var sorted = draft.hand.stream().sorted(Tile.ORDER).toList();
        int empty = Math.max(0, draft.needed());
        int pendingMeld = draft.target.meld != null && empty >= 3 ? draft.target.tiles : 0;
        int concealedEmpty = pendingMeld > 0 ? empty - 3 : empty;
        int maxHandW = span - 12;
        while (tile > 8 && calcHandWidth(tile, sorted.size() + concealedEmpty, built, def, owner, pendingMeld) > maxHandW) {
            tile--;
        }
        tileH = tile * 3 / 2;
        int sep = Math.max(3, tile / 3);
        int hx = left + 6;
        int hy = top + 4;

        for (int t : sorted) {
            boolean hover = hit(hx, hy, tile, tileH, _ -> { draft.remove(t); evaluate(); });
            TableScreen.tile(t, hx, hover ? hy - 2 : hy, tile, variantEnum);
            if (hover) tooltip = List.of(tileLabel(t));
            hx += tile;
        }
        boolean canFocusHand = draft.target != CalculatorDraft.Target.HAND || situationPage;
        for (int i = 0; i < concealedEmpty; i++, hx += tile) {
            drawRect(hx + 1, hy, hx + tile - 1, hy + tileH, INPUT);
            if (canFocusHand && mouseX >= hx + 1 && mouseX < hx + tile - 1 && mouseY >= hy && mouseY < hy + tileH)
                drawRect(hx + 1, hy, hx + tile - 1, hy + tileH, 0x24ffffff);
            if (draft.target == CalculatorDraft.Target.HAND && i == 0)
                drawRect(hx + 1, hy + tileH + 1, hx + tile - 1, hy + tileH + 3, BRASS);
            if (canFocusHand) hit(hx + 1, hy, tile - 2, tileH, _ -> {
                draft.target = CalculatorDraft.Target.HAND;
                situationPage = false;
            });
        }
        hx += sep;
        if (draft.winning != null) {
            int wt = draft.winning;
            boolean hover = hit(hx, hy, tile, tileH, _ -> { draft.removeWinning(); evaluate(); });
            TableScreen.tile(wt, hx, hover ? hy - 2 : hy, tile, variantEnum);
            drawRect(hx, hy + tileH + 1, hx + tile - 1, hy + tileH + 3, GOLD);
            if (hover) tooltip = List.of(tileLabel(wt));
        } else {
            drawRect(hx + 1, hy, hx + tile - 1, hy + tileH, INPUT);
            if (canFocusHand && mouseX >= hx + 1 && mouseX < hx + tile - 1 && mouseY >= hy && mouseY < hy + tileH)
                drawRect(hx + 1, hy, hx + tile - 1, hy + tileH, 0x24ffffff);
            if (draft.target == CalculatorDraft.Target.HAND && empty == 0)
                drawRect(hx + 1, hy + tileH + 1, hx + tile - 1, hy + tileH + 3, BRASS);
            if (canFocusHand) hit(hx + 1, hy, tile - 2, tileH, _ -> {
                draft.target = CalculatorDraft.Target.HAND;
                situationPage = false;
            });
        }
        hx += tile;
        for (int i = 0; i < built.size(); i++) {
            hx += sep;
            var layout = def.meldLayout(built.get(i), owner, true);
            int mw = SeatTiles.meldWidth(layout, tile);
            int idx = i;
            boolean hover = hit(hx, hy, mw, tileH, _ -> { draft.removeMeld(idx); evaluate(); });
            SeatTiles.drawMeld(layout, hx, hover ? hy - 1 : hy, tile, variantEnum);
            if (hover) drawRect(hx, hy, hx + mw, hy + tileH, 0x28ffffff);
            hx += mw;
        }
        if (pendingMeld > 0) {
            hx += sep;
            int pw = pendingMeld * tile;
            for (int p = 0; p < pendingMeld; p++) {
                drawRect(hx + p * tile + 1, hy, hx + (p + 1) * tile - 1, hy + tileH, INPUT);
            }
            drawRect(hx + 1, hy + tileH + 1, hx + pw - 1, hy + tileH + 3, BRASS);
            hit(hx, hy, pw, tileH, _ -> {
                draft.target = CalculatorDraft.Target.HAND;
                situationPage = false;
            });
        }

        if (!groups.isEmpty()) {
            int gy = hy + tileH + 5;
            int gx = left + 6;
            for (var group : groups) {
                int places = Math.max(1, Math.min(group.capacity(), group.tiles().size() + 1));
                int capW = Math.min(fontRenderer.getStringWidth(group.caption()), 90);
                int gw = Math.max(capW, places * (small + 1) - 1);
                boolean active = group.target() != null && group.target() == draft.target;
                fontRenderer.drawString(fontRenderer.trimStringToWidth(group.caption(), gw), gx, gy, active ? GOLD : MUTED);
                if (group.target() != null && (active || !draft.bonusFull(group.target()))) {
                    var tgt = group.target();
                    hit(gx, gy, gw, 9, _ -> {
                        draft.target = draft.target == tgt && !situationPage ? CalculatorDraft.Target.HAND : tgt;
                        situationPage = false;
                    });
                }
                int ty = gy + 10;
                for (int i = 0; i < places; i++) {
                    int tx = gx + i * (small + 1);
                    if (i < group.tiles().size()) {
                        int t = group.tiles().get(i);
                        boolean hover = hit(tx, ty, small, smallH, _ -> { draft.remove(t); evaluate(); });
                        TableScreen.tile(t, tx, hover ? ty - 1 : ty, small, variantEnum);
                        if (hover) tooltip = List.of(tileLabel(t));
                    } else {
                        drawRect(tx, ty, tx + small, ty + smallH, INPUT);
                        if (group.target() != null && (active || !draft.bonusFull(group.target()))) {
                            var tgt = group.target();
                            if (active && i == group.tiles().size()) drawRect(tx, ty + smallH + 1, tx + small, ty + smallH + 2, BRASS);
                            hit(tx, ty, small, smallH, _ -> {
                                draft.target = draft.target == tgt && !situationPage ? CalculatorDraft.Target.HAND : tgt;
                                situationPage = false;
                            });
                        }
                    }
                }
                gx += gw + 10;
            }
        }
        return handH;
    }

    private int calcHandWidth(int tile, int places, List<Meld> built, ClientVariantDefinitions def, int owner, int pendingMeld) {
        int sep = Math.max(3, tile / 3);
        int w = places * tile + sep + tile;
        for (var meld : built) w += sep + SeatTiles.meldWidth(def.meldLayout(meld, owner, true), tile);
        if (pendingMeld > 0) w += sep + pendingMeld * tile;
        return w;
    }

    private void drawTilesPage(int top, int bottom, Evaluation evaluation) {
        drawToolRow(top);
        int areaTop = top + TOOL_H + GAP;
        int areaH = Math.max(60, bottom - areaTop);
        boolean hasRed = draft.setup.tiles().stream().anyMatch(Tile::red);
        int cols = hasRed ? 10 : 9;
        int rows = 4 + (draft.setup.flowersAsTiles() ? 1 : 0);
        int inputW = Math.min(span * 54 / 100, 290);
        int twFromW = (inputW - 10 - (cols - 1) * 2 - (hasRed ? 4 : 0)) / cols;
        int twFromH = Math.max(10, (areaH - 10 - (rows - 1) * 2) / rows * 2 / 3);
        int tw = Math.clamp(Math.min(twFromW, twFromH), 10, 22);
        int th = tw * 3 / 2;
        int pGap = Math.clamp((inputW - 10 - cols * tw - (hasRed ? 4 : 0)) / Math.max(1, cols - 1), 2, 5);
        int palW = 10 + cols * tw + (cols - 1) * pGap + (hasRed ? 4 : 0);
        groove(left, areaTop, palW, areaH, false, false);
        int sx = left + 5;
        int sy = areaTop + Math.max(4, (areaH - rows * (th + 2) + 2) / 2);
        for (int face : draft.faces) {
            int r, c;
            if (Tile.isFlower(face)) {
                r = 4;
                c = face - 136;
            } else {
                r = Tile.kind(face) / 9;
                c = Tile.red(face) ? 9 : Tile.kind(face) % 9;
            }
            int x = sx + c * (tw + pGap) + (c == 9 ? 4 : 0);
            int y = sy + r * (th + 2);
            var tiles = draft.selection(face);
            boolean hover = !tiles.isEmpty() && hit(x, y, tw, th, _ -> {
                invalidArrangement = false;
                draft.add(draft.selection(face));
                evaluate();
            });
            TableScreen.tile(face, x, hover ? y - 2 : y, tw, draft.calculator.variant());
            if (tiles.isEmpty()) drawRect(x, y, x + tw, y + th, 0x99091e1b);
            if (mouseX >= x && mouseX < x + tw && mouseY >= y && mouseY < y + th) tooltip = List.of(tileLabel(face));
        }

        resBoxX = left + palW + GAP;
        resBoxW = left + span - resBoxX;
        boolean hasDetails = evaluation != null && evaluation.result() instanceof CalculatorResult.Complete c && c.score().qualifies();
        int footerH = 19;
        resBoxY = areaTop;
        resBoxH = Math.max(40, areaH - footerH - 4);
        drawResultsBox(evaluation);
        int fy = resBoxY + resBoxH + 4;
        if (hasDetails) {
            int sw = (resBoxW - 4) / 2;
            buttonH(resBoxX, fy, sw, footerH, text("standings"), Style.TILE, _ -> openStandings());
            var complete = (CalculatorResult.Complete) evaluation.result();
            buttonH(resBoxX + sw + 4, fy, resBoxW - sw - 4, footerH, text("details"), Style.PRIMARY, _ -> {
                hits.clear();
                receipt = new CalculatorReceipt(this, draft.input(), complete.score(), evaluation.fu(), evaluation.next());
            });
        } else {
            buttonH(resBoxX, fy, resBoxW, footerH, text("standings"), Style.TILE, _ -> openStandings());
        }
    }

    private void drawToolRow(int y) {
        String clearLabel = text("clear");
        if (fontRenderer.getStringWidth(clearLabel) > 48) clearLabel = text("clear.short");
        String doneLabel = I18n.format("gui.done");
        int doneW = Math.max(36, fontRenderer.getStringWidth(doneLabel) + 12);
        int clearW = Math.max(34, fontRenderer.getStringWidth(clearLabel) + 12);
        int right = left + span;
        buttonH(right - doneW, y, doneW, TOOL_H, doneLabel, Style.TILE, _ -> close());
        right -= doneW + 4;
        buttonH(right - clearW, y, clearW, TOOL_H, clearLabel, Style.TILE, _ -> { draft.clear(); evaluate(); });
        right -= clearW + 4;

        if (!wins.isEmpty() && wins.size() > 1) {
            String wind = wins.get(winner).situation().get("seat_wind");
            String label = text("seat", I18n.format("wind.mchjong." + wind)) + " " + (winner + 1) + "/" + wins.size();
            int ww = Math.min(110, fontRenderer.getStringWidth(label) + 14);
            buttonH(right - ww, y, ww, TOOL_H, label, Style.TILE, step -> loadWinner(winner + step));
            right -= ww + 4;
        } else if (wins.isEmpty() && parent instanceof TableScreen table) {
            String imp = text("import_hand");
            if (fontRenderer.getStringWidth(imp) > 74) imp = text("import_hand.short");
            int iw = Math.min(82, fontRenderer.getStringWidth(imp) + 12);
            buttonH(right - iw, y, iw, TOOL_H, imp, Style.TILE, _ -> loadCurrent(table));
            right -= iw + 4;
        }

        var melds = draft.targets.stream().filter(t -> t.meld != null).toList();
        boolean canAddMeld = draft.needed() >= 3;
        int totalW = 0;
        for (var m : melds) totalW += Math.max(24, fontRenderer.getStringWidth(text("target." + m.key)) + 10) + 3;
        if (left + totalW <= right - 4) {
            int mx = left;
            for (var m : melds) {
                String lbl = text("target." + m.key);
                int mw = Math.max(24, fontRenderer.getStringWidth(lbl) + 10);
                boolean active = draft.target == m;
                boolean enabled = canAddMeld || active;
                buttonH(mx, y, mw, TOOL_H, lbl, active ? Style.SELECTED : enabled ? Style.TILE : Style.DISABLED,
                    enabled ? _ -> draft.target = active ? CalculatorDraft.Target.HAND : m : null);
                mx += mw + 3;
            }
        } else {
            var labels = draft.targets.stream().map(t -> text("target." + t.key)).toList();
            int dw = Math.max(54, right - left - 4);
            dropdownButton(left, y, dw, TOOL_H, text("target." + draft.target.key), labels,
                draft.targets.indexOf(draft.target), idx -> draft.target = draft.targets.get(idx));
            tip(left, y, dw, TOOL_H, List.of(I18n.format("calculator.mchjong.target")));
        }
    }

    private void drawResultsBox(Evaluation evaluation) {
        groove(resBoxX, resBoxY, resBoxW, resBoxH, false, false);
        int innerX = resBoxX + PAD, innerY = resBoxY + PAD;
        int innerH = Math.max(10, resBoxH - 2 * PAD);
        int innerW = Math.max(20, resBoxW - 2 * PAD);
        int measured = renderResultsContent(evaluation, innerX, innerY, innerW, innerH, false);
        if (measured > innerH) {
            innerW = Math.max(20, resBoxW - 2 * PAD - SCROLLBAR - 2);
            measured = renderResultsContent(evaluation, innerX, innerY, innerW, innerH, false);
        }
        resultsContentH = measured;
        maxResultsScroll = Math.max(0, resultsContentH - innerH);
        resultsScroll = Math.clamp(resultsScroll, 0, maxResultsScroll);

        scissor(resBoxX + 1, resBoxY + 1, resBoxW - (maxResultsScroll > 0 ? SCROLLBAR + 2 : 2), resBoxH - 2);
        renderResultsContent(evaluation, innerX, innerY - resultsScroll, innerW, innerH, true);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);

        if (maxResultsScroll > 0) {
            int trackY = resBoxY + 3, trackH = Math.max(12, resBoxH - 6);
            int thumbH = Math.max(12, trackH * innerH / Math.max(1, resultsContentH));
            int thumbY = trackY + resultsScroll * (trackH - thumbH) / maxResultsScroll;
            drawRect(resBoxX + resBoxW - 4, trackY, resBoxX + resBoxW - 2, trackY + trackH, INPUT);
            drawRect(resBoxX + resBoxW - 4, thumbY, resBoxX + resBoxW - 2, thumbY + thumbH, BRASS);
        }
    }

    private int renderResultsContent(Evaluation evaluation, int x, int startY, int w, int viewportH, boolean draw) {
        var value = evaluation == null ? null : evaluation.result();
        int y = startY;
        var variantEnum = draft.calculator.variant();
        switch (value) {
            case null -> {
                if (draw) fontRenderer.drawString("...", x, y, MUTED);
                y += 10;
            }
            case CalculatorResult.Invalid invalid -> {
                String msg = text(switch (invalid.reason()) {
                    case "void_suit", "flower_event" -> "invalid." + invalid.reason();
                    default -> "invalid";
                });
                y = drawWrapped(msg, x, y, w, NEGATIVE, draw);
            }
            case CalculatorResult.Incomplete _ -> {
                y = drawWrapped(text("incomplete", Math.max(1, draft.needed())), x, y, w, GOLD, draw);
                if (invalidArrangement) y = drawWrapped(I18n.format("legacy.mchjong.manual_entry"), x, y + 2, w, MUTED, draw);
            }
            case CalculatorResult.NotReady progress -> {
                y = drawWrapped(shanten(progress.shanten()), x, y, w, GOLD, draw);
                y = drawWrapped(effective(progress.effective()), x, y, w, MUTED, draw) + 4;
                int tw = 14, th = 21, countW = fontRenderer.getStringWidth("4") + 3;
                int cellW = tw + 2 + countW + 4, cellH = th + 4;
                int perRow = Math.max(1, (w + 4) / cellW);
                int col = 0;
                boolean inClip = mouseY >= resBoxY + 1 && mouseY < resBoxY + resBoxH - 1;
                for (var eff : progress.effective()) {
                    if (col >= perRow) { col = 0; y += cellH; }
                    int cx = x + col * cellW;
                    var copies = draft.freeOfKind(eff.kind());
                    int shown = copies.isEmpty() ? eff.kind() * 4 : copies.getFirst();
                    if (draw) {
                        boolean hover = !copies.isEmpty() && inClip && mouseX >= cx && mouseX < cx + cellW - 4 && mouseY >= y && mouseY < y + th;
                        TableScreen.tile(shown, cx, hover ? y - 1 : y, tw, variantEnum);
                        if (eff.remaining() == 0) drawRect(cx, y, cx + tw, y + th, 0x99091e1b);
                        fontRenderer.drawString(Integer.toString(eff.remaining()), cx + tw + 2, y + th - 8,
                            eff.remaining() == 0 ? NEGATIVE : IVORY);
                        if (!copies.isEmpty()) addClippedHit(cx, y, cellW - 4, th, resBoxY + 1, resBoxY + resBoxH - 1,
                            _ -> { if (draft.setWinningKind(eff.kind())) evaluate(); });
                        if (hover) tooltip = List.of(tileLabel(shown));
                    }
                    col++;
                }
                if (!progress.effective().isEmpty()) y += cellH;
            }
            case CalculatorResult.Ready ready -> {
                var waits = ready.waits();
                int total = waits.stream().mapToInt(CalculatorResult.Wait::remaining).sum();
                y = drawWrapped(waitsText(waits.size(), total), x, y, w, GOLD, draw) + 2;
                int tw = 14, th = 21, rowH = Math.max(th + 4, 24);
                int countW = fontRenderer.getStringWidth("4") + 5;
                String dMethod = text("field.method.discard");
                String sMethod = text("field.method.self_draw");
                boolean inClip = mouseY >= resBoxY + 1 && mouseY < resBoxY + resBoxH - 1;
                for (var wait : waits) {
                    var copies = draft.freeOfKind(wait.kind());
                    int shown = copies.isEmpty() ? wait.kind() * 4 : copies.getFirst();
                    if (draw) {
                        boolean hover = !copies.isEmpty() && inClip && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + rowH;
                        if (hover) drawRect(x, y, x + w, y + rowH - 1, HOVER);
                        drawRect(x + 2, y + rowH - 1, x + w - 2, y + rowH, INPUT);
                        TableScreen.tile(shown, x + 2, y + (rowH - th) / 2, tw, variantEnum);
                        if (wait.remaining() == 0) drawRect(x + 2, y + (rowH - th) / 2, x + 2 + tw, y + (rowH - th) / 2 + th, 0x99091e1b);
                        int countX = x + 2 + tw + 3;
                        fontRenderer.drawString(Integer.toString(wait.remaining()), countX, y + (rowH - 8) / 2,
                            wait.remaining() == 0 ? NEGATIVE : IVORY);
                        int tx = countX + countW;
                        int twAvail = Math.max(0, x + w - tx - 2);
                        String dLine = text("wait.line", dMethod, waitValue(wait.discardWin()));
                        String sLine = text("wait.line", sMethod, waitValue(wait.selfDraw()));
                        fontRenderer.drawString(fontRenderer.trimStringToWidth(dLine, twAvail), tx, y + (rowH - 18) / 2,
                            wait.discardWin() != null ? IVORY : MUTED);
                        fontRenderer.drawString(fontRenderer.trimStringToWidth(sLine, twAvail), tx, y + (rowH - 18) / 2 + 10,
                            wait.selfDraw() != null ? IVORY : MUTED);
                        if (!copies.isEmpty()) addClippedHit(x, y, w, rowH, resBoxY + 1, resBoxY + resBoxH - 1,
                            _ -> { if (draft.setWinningKind(wait.kind())) evaluate(); });
                        if (hover) tooltip = List.of(tileLabel(shown), dLine, sLine);
                    }
                    y += rowH;
                }
            }
            case CalculatorResult.NotWinning miss -> {
                var discards = miss.discards();
                if (discards.isEmpty()) {
                    y = drawWrapped(text("not_winning"), x, y, w, NEGATIVE, draw);
                } else {
                    int best = discards.getFirst().shanten();
                    y = drawWrapped(text("discards"), x, y, w, GOLD, draw);
                    y = drawWrapped(text("discards.best", shanten(best)), x, y, w, MUTED, draw) + 2;
                    var held = new ArrayList<>(draft.hand);
                    if (draft.winning != null) held.add(draft.winning);
                    int tw = 14, th = 21, rowH = Math.max(th + 4, 24);
                    boolean inClip = mouseY >= resBoxY + 1 && mouseY < resBoxY + resBoxH - 1;
                    for (var choice : discards) {
                        int tile = held.stream().filter(t -> Tile.kind(t) == choice.kind())
                            .min(Comparator.comparing(Tile::red)).orElse(choice.kind() * 4);
                        boolean dimmed = choice.shanten() > best;
                        if (draw) {
                            boolean hover = inClip && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + rowH;
                            if (hover) drawRect(x, y, x + w, y + rowH - 1, HOVER);
                            drawRect(x + 2, y + rowH - 1, x + w - 2, y + rowH, INPUT);
                            TableScreen.tile(tile, x + 2, y + (rowH - th) / 2, tw, variantEnum);
                            if (dimmed) drawRect(x + 2, y + (rowH - th) / 2, x + 2 + tw, y + (rowH - th) / 2 + th, 0x88091e1b);
                            int tx = x + 2 + tw + 4;
                            int twAvail = Math.max(0, x + w - tx - 2);
                            String stateLine = shanten(choice.shanten());
                            int total = choice.effective().stream().mapToInt(CalculatorResult.Effective::remaining).sum();
                            String summaryLine = choice.shanten() == 0
                                ? waitsText(choice.effective().size(), total) : effective(choice.effective());
                            fontRenderer.drawString(fontRenderer.trimStringToWidth(stateLine, twAvail), tx, y + (rowH - 18) / 2,
                                dimmed ? MUTED : GOLD);
                            fontRenderer.drawString(fontRenderer.trimStringToWidth(summaryLine, twAvail), tx, y + (rowH - 18) / 2 + 10,
                                dimmed ? DISABLED : IVORY);
                            addClippedHit(x, y, w, rowH, resBoxY + 1, resBoxY + resBoxH - 1,
                                _ -> { if (draft.discard(tile)) evaluate(); });
                            if (hover) tooltip = List.of(text("discard", tileLabel(tile)), stateLine, summaryLine);
                        }
                        y += rowH;
                    }
                }
            }
            case CalculatorResult.Complete complete -> {
                var score = complete.score();
                String headline = resultHeadline(score);
                if (!score.qualifies()) {
                    if (!headline.isEmpty()) y = drawWrapped(headline, x, y, w, MUTED, draw) + 2;
                    y = drawWrapped(text("unqualified"), x, y, w, NEGATIVE, draw);
                } else {
                    long gain = score.winnerGain();
                    String gainText = (gain > 0 ? "+" : "") + gain;
                    int gainScale = fontRenderer.getStringWidth(gainText) * 2 <= w && viewportH >= 84 ? 2 : 1;
                    if (draw) MahjongUi.big(true, gainText, x, y, deltaColor(gain), gainScale, -1);
                    y += gainScale * 8 + 4;
                    String grade = score.nativeScore() instanceof HandScore riichi
                        ? CalculatorReceipt.riichiGrade(riichi, draft.owner() == 0) : null;
                    if (!headline.isEmpty()) y = drawWrapped(headline, x, y, w, IVORY, draw) + 2;
                    if (grade != null && !grade.isEmpty()) y = drawWrapped(grade, x, y, w, GOLD, draw) + 2;
                    if (evaluation.next() != null) y = drawWrapped(CalculatorReceipt.next(evaluation.next()), x, y, w, MUTED, draw) + 2;
                    if (draw) drawRect(x, y, x + w, y + 1, INPUT);
                    y += 5;
                    int owner = draft.owner();
                    for (int seat = 0; seat < score.deltas().size(); seat++) {
                        String seatName = text("seat", I18n.format("wind.mchjong." + CalculatorDraft.WINDS.get(seat)));
                        long delta = score.deltas().get(seat);
                        String deltaText = (delta > 0 ? "+" : "") + delta;
                        if (draw) {
                            int dw = fontRenderer.getStringWidth(deltaText);
                            fontRenderer.drawString(fontRenderer.trimStringToWidth(seatName, Math.max(10, w - dw - 4)),
                                x, y, seat == owner ? GOLD : MUTED);
                            fontRenderer.drawString(deltaText, x + w - dw, y, deltaColor(delta));
                        }
                        y += 11;
                    }
                }
            }
        }
        return y - startY;
    }

    private void drawSituationPage(int top, int bottom, Evaluation evaluation) {
        int summaryY = bottom - SUMMARY_H;
        sitBoxX = left;
        sitBoxY = top;
        sitBoxW = span;
        sitBoxH = Math.max(40, summaryY - 4 - top);
        groove(sitBoxX, sitBoxY, sitBoxW, sitBoxH, false, false);

        var fields = draft.setup.fields();
        int cols = span >= 380 ? 3 : 2;
        int rowH = 22;
        int rows = Math.ceilDiv(fields.size(), cols);
        situationContentH = rows * rowH + 8;
        int innerH = sitBoxH - 4;
        maxSituationScroll = Math.max(0, situationContentH - innerH);
        situationScroll = Math.clamp(situationScroll, 0, maxSituationScroll);

        int colW = (sitBoxW - 12 - (maxSituationScroll > 0 ? SCROLLBAR : 0) - (cols - 1) * GAP) / cols;
        scissor(sitBoxX + 1, sitBoxY + 1, sitBoxW - (maxSituationScroll > 0 ? SCROLLBAR + 2 : 2), sitBoxH - 2);
        int clipTop = sitBoxY + 1, clipBottom = sitBoxY + sitBoxH - 1;
        for (int i = 0; i < fields.size(); i++) {
            var field = fields.get(i);
            int r = i / cols, c = i % cols;
            int fx = sitBoxX + 6 + c * (colW + GAP);
            int fy = sitBoxY + 4 + r * rowH - situationScroll;
            if (fy + rowH < clipTop || fy > clipBottom) continue;
            drawSituationField(field, fx, fy, colW, rowH - 2, clipTop, clipBottom);
        }
        GL11.glDisable(GL11.GL_SCISSOR_TEST);

        if (maxSituationScroll > 0) {
            int trackY = sitBoxY + 3, trackH = Math.max(12, sitBoxH - 6);
            int thumbH = Math.max(12, trackH * innerH / Math.max(1, situationContentH));
            int thumbY = trackY + situationScroll * (trackH - thumbH) / maxSituationScroll;
            drawRect(sitBoxX + sitBoxW - 4, trackY, sitBoxX + sitBoxW - 2, trackY + trackH, INPUT);
            drawRect(sitBoxX + sitBoxW - 4, thumbY, sitBoxX + sitBoxW - 2, thumbY + thumbH, BRASS);
        }

        drawSummaryBar(summaryY, evaluation);
    }

    private void drawSituationField(CalculatorField field, int x, int y, int w, int h, int clipTop, int clipBottom) {
        boolean active = !draft.situation.inapplicable().contains(field.id());
        String value = draft.situation.values().get(field.id());
        String caption = field.id().equals("last_tile") && !"self_draw".equals(draft.situation.values().get("method"))
            ? text("field.last_tile.discard") : text("field." + field.id());
        if (field.type() == CalculatorField.Type.TOGGLE) {
            boolean on = "true".equals(value);
            boolean hover = active && mouseX >= x && mouseX < x + w && mouseY >= Math.max(y, clipTop) && mouseY < Math.min(y + h, clipBottom);
            if (hover) drawRect(x, y, x + w, y + h, HOVER);
            checkbox(x + 2, y + (h - 10) / 2, on, active);
            fontRenderer.drawString(fontRenderer.trimStringToWidth(caption, w - 18), x + 16, y + (h - 8) / 2, active ? IVORY : DISABLED);
            if (active) addClippedHit(x, y, w, h, clipTop, clipBottom, _ -> { draft.change(field, 1); evaluate(); });
            return;
        }
        if (field.type() == CalculatorField.Type.COUNT) {
            int btnW = 16;
            int valW = Math.max(18, fontRenderer.getStringWidth(value) + 6);
            int plusX = x + w - btnW;
            int valX = plusX - valW;
            int minusX = valX - btnW;
            fontRenderer.drawString(fontRenderer.trimStringToWidth(caption, Math.max(10, minusX - x - 4)),
                x + 2, y + (h - 8) / 2, active ? IVORY : DISABLED);
            centered(value, valX + valW / 2, y + (h - 8) / 2, valW, active ? GOLD : DISABLED);
            if (active) {
                countHits.add(new CountHit(x, Math.max(y, clipTop), w, Math.max(0, Math.min(y + h, clipBottom) - Math.max(y, clipTop)), field));
                int step = isShiftKeyDown() ? 10 : 1;
                boolean mH = mouseX >= minusX && mouseX < minusX + btnW && mouseY >= Math.max(y, clipTop) && mouseY < Math.min(y + h, clipBottom);
                boolean pH = mouseX >= plusX && mouseX < plusX + btnW && mouseY >= Math.max(y, clipTop) && mouseY < Math.min(y + h, clipBottom);
                MahjongUi.button(minusX, y, btnW, h, "-", Style.TILE, mH);
                MahjongUi.button(plusX, y, btnW, h, "+", Style.TILE, pH);
                addClippedHit(minusX, y, btnW, h, clipTop, clipBottom, _ -> { if (draft.stepCount(field, -step)) evaluate(); });
                addClippedHit(plusX, y, btnW, h, clipTop, clipBottom, _ -> { if (draft.stepCount(field, step)) evaluate(); });
            } else {
                MahjongUi.button(minusX, y, btnW, h, "-", Style.DISABLED, false);
                MahjongUi.button(plusX, y, btnW, h, "+", Style.DISABLED, false);
            }
            return;
        }
        var options = draft.choiceOptions(field);
        String valLabel = CalculatorDraft.WINDS.contains(value) ? I18n.format("wind.mchjong." + value)
            : "none".equals(value) && !active ? "-" : text("field." + field.id() + "." + value);
        String combined = caption + ": " + valLabel;
        boolean hover = active && mouseX >= x && mouseX < x + w && mouseY >= Math.max(y, clipTop) && mouseY < Math.min(y + h, clipBottom);
        MahjongUi.button(x, y, w, h, "", active ? Style.TILE : Style.DISABLED, hover);
        fontRenderer.drawString(fontRenderer.trimStringToWidth(combined, w - 16), x + 5, y + (h - 8) / 2, active ? INK : DISABLED);
        Icon.DROP.draw(x + w - 12, y + (h - 5) / 2, active ? INK : DISABLED);
        if (active && !options.isEmpty()) {
            var labels = options.stream().map(opt -> CalculatorDraft.WINDS.contains(opt)
                ? I18n.format("wind.mchjong." + opt) : text("field." + field.id() + "." + opt)).toList();
            addClippedHit(x, y, w, h, clipTop, clipBottom, _ -> {
                openDropdown(x, y, w, h, labels, options.indexOf(value), idx -> {
                    draft.setChoice(field, options.get(idx));
                    evaluate();
                });
            });
        }
    }

    private void drawSummaryBar(int y, Evaluation evaluation) {
        groove(left, y, span, SUMMARY_H, false, false);
        var value = evaluation == null ? null : evaluation.result();
        int room = span - 12;
        if (evaluation != null && value instanceof CalculatorResult.Complete c && c.score().qualifies()) {
            int dw = Math.min(72, fontRenderer.getStringWidth(text("details")) + 14);
            room -= dw + 4;
            buttonH(left + span - dw - 1, y + 1, dw, SUMMARY_H - 2, text("details"), Style.PRIMARY, _ -> {
                hits.clear();
                receipt = new CalculatorReceipt(this, draft.input(), c.score(), evaluation.fu(), evaluation.next());
            });
        }
        String summary;
        int color = GOLD;
        switch (value) {
            case null -> summary = "...";
            case CalculatorResult.Invalid invalid -> {
                summary = text(switch (invalid.reason()) {
                    case "void_suit", "flower_event" -> "invalid." + invalid.reason();
                    default -> "invalid";
                });
                color = NEGATIVE;
            }
            case CalculatorResult.Incomplete _ -> {
                summary = text("incomplete", Math.max(1, draft.needed()));
                color = MUTED;
            }
            case CalculatorResult.NotReady p -> summary = shanten(p.shanten()) + "   " + effective(p.effective());
            case CalculatorResult.NotWinning m -> {
                summary = m.discards().isEmpty() ? text("not_winning")
                    : text("discards") + "   " + text("discards.best", shanten(m.discards().getFirst().shanten()));
                color = m.discards().isEmpty() ? NEGATIVE : GOLD;
            }
            case CalculatorResult.Ready r -> summary = waitsText(r.waits().size(),
                r.waits().stream().mapToInt(CalculatorResult.Wait::remaining).sum());
            case CalculatorResult.Complete c -> {
                var score = c.score();
                String headline = resultHeadline(score);
                if (!score.qualifies()) {
                    summary = (headline.isEmpty() ? "" : headline + "   ") + text("unqualified");
                    color = NEGATIVE;
                } else {
                    String grade = score.nativeScore() instanceof HandScore riichi
                        ? CalculatorReceipt.riichiGrade(riichi, draft.owner() == 0) : null;
                    long gain = score.winnerGain();
                    summary = (gain > 0 ? "+" : "") + gain + "   " + headline
                        + (grade == null || grade.isEmpty() ? "" : "   " + grade);
                    color = deltaColor(gain);
                }
            }
        }
        fontRenderer.drawString(fontRenderer.trimStringToWidth(summary, Math.max(10, room)), left + 6, y + 6, color);
    }

    private void dropdownButton(int x, int y, int w, int h, String label, List<String> labels, int selected, IntConsumer pick) {
        boolean hover = hit(x, y, w, h, _ -> openDropdown(x, y, w, h, labels, selected, pick));
        MahjongUi.button(x, y, w, h, "", Style.TILE, hover);
        fontRenderer.drawString(fontRenderer.trimStringToWidth(label, Math.max(8, w - 20)), x + 5, y + (h - 8) / 2, INK);
        Icon.DROP.draw(x + w - 12, y + (h - 5) / 2, INK);
    }

    private void openDropdown(int x, int y, int w, int h, List<String> labels, int selected, IntConsumer pick) {
        int menuW = Math.min(width - 16, Math.max(w, labels.stream().mapToInt(fontRenderer::getStringWidth).max().orElse(0) + 26));
        int below = height - (y + h) - 8;
        int above = y - 8;
        int rows = Math.min(labels.size(), Math.max(1, (Math.max(above, below) - 6) / 19));
        int menuH = rows * 19 + 6;
        int mx = Math.clamp(x + w - menuW, 8, width - menuW - 8);
        int my = below >= menuH ? y + h + 2 : y - menuH - 2;
        int first = Math.clamp(Math.max(0, selected - rows + 1), 0, Math.max(0, labels.size() - rows));
        dropdown = new Dropdown(mx, my, menuW, labels, selected, pick, rows, first);
    }

    private void drawDropdown(int mx, int my) {
        var d = dropdown;
        menuSurface(d.x(), d.y(), d.width(), d.rows() * 19 + 6);
        int rw = d.width() - 6 - (d.rows() < d.labels().size() ? 5 : 0);
        for (int i = 0; i < d.rows(); i++) {
            int idx = d.first() + i;
            int ry = d.y() + 3 + i * 19;
            boolean hover = mx >= d.x() + 3 && mx < d.x() + 3 + rw && my >= ry && my < ry + 19;
            if (hover) drawRect(d.x() + 3, ry, d.x() + 3 + rw, ry + 19, HOVER);
            fontRenderer.drawString(fontRenderer.trimStringToWidth(d.labels().get(idx), rw - 18), d.x() + 7, ry + 5, IVORY);
            if (idx == d.selected()) Icon.CHECK.draw(d.x() + rw - 8, ry + 6, GOLD);
        }
        scrollThumb(d.x() + d.width() - 5, d.y() + 3, d.rows() * 19, d.first(), d.rows(), d.labels().size());
    }

    private void scissor(int x, int y, int w, int h) {
        var sr = new ScaledResolution(mc);
        int f = sr.getScaleFactor();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(x * f, (sr.getScaledHeight() - (y + h)) * f, Math.max(0, w * f), Math.max(0, h * f));
    }

    private int drawWrapped(String text, int x, int y, int w, int color, boolean draw) {
        var lines = fontRenderer.listFormattedStringToWidth(text, Math.max(20, w));
        for (var line : lines) {
            if (draw) fontRenderer.drawString(line, x, y, color);
            y += 10;
        }
        return y;
    }

    private String shanten(int n) { return n == 0 ? text("ready") : text("shanten." + (n == 1 ? "one" : "other"), n); }

    private String waitsText(int kinds, int remaining) {
        return text("waits." + (kinds == 1 ? "one" : "other"), kinds, remaining);
    }

    private String effective(List<CalculatorResult.Effective> tiles) {
        int kinds = tiles.size();
        return text("effective." + (kinds == 1 ? "one" : "other"), kinds,
            tiles.stream().mapToInt(CalculatorResult.Effective::remaining).sum());
    }

    private String waitValue(CalculatorScore score) {
        if (score == null) return text("wait.no_win");
        long gain = score.winnerGain();
        return (gain > 0 ? "+" : "") + gain;
    }

    private String resultHeadline(CalculatorScore score) {
        if (score.nativeScore() instanceof HandScore riichi && riichi.yakuman() > 0) return "";
        return scoreText(score);
    }

    String scoreText(CalculatorScore score) {
        return switch (score.nativeScore()) {
            case HandScore s -> s.yakuman() > 0 ? CalculatorReceipt.naturalGrade(s.yakuman())
                : I18n.format("ui.mchjong.han_fu", s.han(), s.fu());
            case McrHandScore s -> I18n.format("mcr.mchjong.total_fan", s.totalFan());
            case SichuanSettlement.Score s -> I18n.format("sichuan.mchjong.fan_value", s.fan(), s.value());
            case TaiwanHandAnalyzer.Score s -> I18n.format("taiwan.mchjong.tai", s.getTai());
            case TaiwanHandAnalyzer.FlowerScore s -> I18n.format("taiwan.mchjong.tai", s.getTai());
            case HongKongHandScore s -> I18n.format("hong_kong.mchjong.faan", s.faan());
            case ZungJungHandScore s -> I18n.format("zung_jung.mchjong.points." + (s.points() == 1 ? "one" : "other"), s.points());
            default -> "";
        };
    }

    void button(int x, int y, int w, String label, Style style, IntConsumer click) {
        buttonH(x, y, w, 19, label, style, click);
    }

    private void buttonH(int x, int y, int w, int h, String label, Style style, IntConsumer click) {
        boolean hover = click != null && hit(x, y, w, h, click);
        MahjongUi.button(x, y, w, h, label, style, hover);
    }

    void tip(int x, int y, int w, int h, List<String> lines) {
        if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h) tooltip = lines;
    }

    void tipLines(List<String> lines) { tooltip = lines; }

    boolean hit(int x, int y, int w, int h, IntConsumer click) {
        var hit = new Hit(x, y, w, h, click);
        hits.add(hit);
        return hit.contains(mouseX, mouseY);
    }

    private void addClippedHit(int x, int y, int w, int h, int clipTop, int clipBottom, IntConsumer click) {
        int top = Math.max(y, clipTop), bottom = Math.min(y + h, clipBottom);
        if (bottom > top) hits.add(new Hit(x, top, w, bottom - top, click));
    }

    void scroll(int wheel) {
        if (wheel == 0) return;
        if (subpage instanceof TableHelpPage help) { help.scroll(wheel); return; }
        if (subpage instanceof ManualPage manual) { manual.scroll(wheel); return; }
        if (dropdown != null) {
            var d = dropdown;
            int max = Math.max(0, d.labels().size() - d.rows());
            dropdown = new Dropdown(d.x(), d.y(), d.width(), d.labels(), d.selected(), d.pick(), d.rows(),
                Math.clamp(d.first() - Integer.signum(wheel), 0, max));
            return;
        }
        if (standings != null || receipt != null) return;
        if (situationPage) {
            for (var ch : countHits) {
                if (ch.contains(mouseX, mouseY)) {
                    int step = (wheel > 0 ? 1 : -1) * (isShiftKeyDown() ? 10 : 1);
                    if (draft.stepCount(ch.field(), step)) evaluate();
                    return;
                }
            }
            if (maxSituationScroll > 0) {
                situationScroll = Math.clamp(situationScroll - Integer.signum(wheel) * 18, 0, maxSituationScroll);
            }
        } else if (maxResultsScroll > 0 && mouseX >= resBoxX && mouseX < resBoxX + resBoxW
                && mouseY >= resBoxY && mouseY < resBoxY + resBoxH) {
            resultsScroll = Math.clamp(resultsScroll - Integer.signum(wheel) * 18, 0, maxResultsScroll);
        }
    }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        scroll(Mouse.getEventDWheel());
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        if (subpage != null) {
            try { subpage.click(x, y, button); } catch (IOException ignored) {}
            return;
        }
        if (button > 1) return;
        if (dropdown != null) {
            var d = dropdown;
            int rw = d.width() - 6 - (d.rows() < d.labels().size() ? 5 : 0);
            if (button == 0 && x >= d.x() + 3 && x < d.x() + 3 + rw && y >= d.y() + 3 && y < d.y() + 3 + d.rows() * 19) {
                int idx = d.first() + (y - d.y() - 3) / 19;
                if (idx >= 0 && idx < d.labels().size()) {
                    MahjongUi.playClick();
                    dropdown = null;
                    d.pick().accept(idx);
                    return;
                }
            }
            dropdown = null;
            return;
        }
        if (standings != null) standings.mouseClicked(x, y, button);
        if (button == 0 && standings == null && receipt == null) {
            if (!situationPage && maxResultsScroll > 0 && x >= resBoxX + resBoxW - SCROLLBAR && x < resBoxX + resBoxW
                && y >= resBoxY && y < resBoxY + resBoxH) {
                dragResults = true;
                return;
            }
            if (situationPage && maxSituationScroll > 0 && x >= sitBoxX + sitBoxW - SCROLLBAR && x < sitBoxX + sitBoxW
                && y >= sitBoxY && y < sitBoxY + sitBoxH) {
                dragSituation = true;
                return;
            }
        }
        for (var hit : List.copyOf(hits)) {
            if (hit.contains(x, y)) {
                MahjongUi.playClick();
                hit.click().accept(button == 0 ? 1 : -1);
                return;
            }
        }
    }

    void mouseDrag(int x, int y, int button, long elapsed) {
        if (button != 0) return;
        if (dragResults && maxResultsScroll > 0) {
            resultsScroll = Math.clamp((y - resBoxY) * maxResultsScroll / Math.max(1, resBoxH), 0, maxResultsScroll);
        } else if (dragSituation && maxSituationScroll > 0) {
            situationScroll = Math.clamp((y - sitBoxY) * maxSituationScroll / Math.max(1, sitBoxH), 0, maxSituationScroll);
        }
    }

    void mouseRelease(int x, int y, int button) {
        if (button == 0) dragResults = dragSituation = false;
    }

    @Override protected void mouseClickMove(int x, int y, int button, long timeSinceLastClick) {
        mouseDrag(x, y, button, timeSinceLastClick);
    }

    @Override protected void mouseReleased(int x, int y, int button) {
        mouseRelease(x, y, button);
        super.mouseReleased(x, y, button);
    }
}
