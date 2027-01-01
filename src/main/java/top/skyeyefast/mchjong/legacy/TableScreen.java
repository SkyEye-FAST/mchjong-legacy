package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.Tile;

import static top.skyeyefast.mchjong.legacy.TableNetwork.Kind.*;

public final class TableScreen extends GuiContainer {
    private static final ItemStack CALCULATOR = new ItemStack(MchjongLegacy.CALCULATOR);

    /** The controls of the frame being drawn, and those of the last whole one. The first that contains a point wins. */
    private final List<Target> targets = new ArrayList<>();
    private List<Target> shown = List.of();
    /** The control the keyboard uses. A frame finds it again by its place, or by its number after it moved. */
    private Target focus;
    private int focusIndex, focusCount;
    private final TableEntity table;
    private TableView view;
    TableView currentView() { return view; }
    TableEntity table() { return table; }
    net.minecraft.util.math.BlockPos tablePos() { return table.getPos(); }
    /** Opened by a player who cannot act at this table. */
    boolean readOnly() { return !(inventorySlots instanceof TableContainer container) || container.readOnly(); }
    final AdvicePanel advice = new AdvicePanel(this);
    private CalculatorScreen calculator;
    private ReplayPage archive;
    private final FreePlayPanel freePlay = new FreePlayPanel(this);
    private final SettlementPanel settlement = new SettlementPanel(this);
    private final TableAutomation automation = new TableAutomation(this);
    private final WaitHintsPanel waitHints = new WaitHintsPanel(this);
    private final TableExitPanel exitPanel = new TableExitPanel(this);
    private final ActionStrip actionStrip = new ActionStrip(this);
    final ChineseHandOrder chineseOrder;
    final FreePlayHandOrder freePlayOrder;
    private record HandDrag(int tile, int x, int y, int previous, long decision) {}
    private record FreePlayDrag(int index, int tile, int x, int y, long sequence) {}
    private HandDrag drag;
    private FreePlayDrag fpDrag;
    private boolean moved;
    private boolean fpMoved;
    /** Input that arrives between a new view and the next frame waits for the controls of that frame. */
    private final List<Input> waiting = new ArrayList<>();
    private boolean stale;
    private interface Input { void run() throws IOException; }
    private String tooltip;
    private int selectedTile = Tile.ABSENT;
    private RoomLobby lobby;
    private int mouseX;
    private int mouseY;
    final TableRenderer renderer;
    private int lastClick = Tile.ABSENT;
    private long lastClickAt;

    TableScreen(TableContainer container) {
        super(container);
        table = container.table();
        renderer = new TableRenderer(this, container.table());
        chineseOrder = ChineseHandOrder.of(container.table().getPos());
        freePlayOrder = FreePlayHandOrder.of(container.table().getPos());
    }

    static void receive(int window, TableView update) {
        Minecraft client = Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.currentScreen instanceof TableScreen screen && screen.inventorySlots.windowId == window) {
                boolean changed = screen.actionStrip.receive(update);
                if (changed || screen.view == null || !screen.view.incarnation().equals(update.incarnation())
                        || (screen.view.lobby() == null) != (update.lobby() == null)
                        || (screen.view.freePlay() == null) != (update.freePlay() == null)
                        || screen.view.settlement() != update.settlement()) screen.resetInput();
                else if (update.exitVote() != null) screen.drag = null;
                if (update.freePlay() != null) {
                    screen.freePlay.sync(update);
                    var held = screen.fpDrag;
                    if (held != null && (update.exitVote() != null || !screen.freePlay.holds(held.index(), held.tile())))
                        screen.fpDrag = null;
                }
                screen.exitPanel.sync(update);
                if (screen.calculator != null && !screen.canKeepCalculator(update)) screen.closeCalculator();
                if (screen.preferencesOpen()) {
                    if (screen.view == null || !screen.view.incarnation().equals(update.incarnation())
                            || (screen.view.lobby() == null) != (update.lobby() == null)
                            || update.settlement() != screen.view.settlement() || update.exitVote() != null) screen.archive(null);
                } else if (screen.archive != null && update.lobby() == null) screen.archive(null);
                if (update.lobby() == null) screen.lobby = null;
                else {
                    if (screen.lobby == null) screen.lobby = new RoomLobby(screen);
                    screen.lobby.receive(update);
                }
                screen.automation.received();
                screen.view = update;
                screen.advice.sync(update);
                ClientTable.of(screen.table).accept(screen.table, update);
                screen.renderer.update(update);
                screen.targets.clear();
                screen.stale = true;
            }
        });
    }

    private void resetInput() {
        clearSelection();
        drag = null;
        fpDrag = null;
        focus = null;
    }

    @Override public void initGui() {
        drag = null;
        fpDrag = null;
        focus = null;
        xSize = width;
        ySize = height;
        super.initGui();
        if (lobby != null) lobby.dismiss();
        if (archive != null) archive.setWorldAndResolution(mc, width, height);
        if (calculator != null) calculator.setWorldAndResolution(mc, width, height);
        Keyboard.enableRepeatEvents(true);
    }

    private boolean canKeepCalculator(TableView next) {
        if (!next.incarnation().equals(view.incarnation())) return false;
        if (archive != null) return next.lobby() != null;
        if (view.freePlay() != null) return next.freeCalculator() && (!view.freePlay().opened() || next.freePlay().opened());
        return next.game() != null && next.settlement() == view.settlement();
    }

    /** The own hand as it stands now, or null while there is none to calculate. */
    CalculatorInput currentHand() {
        if (view.freePlay() != null) return FreePlayCalculator.load(view.freePlay());
        return view.game() == null || view.game().calculations().isEmpty() ? null : view.game().calculations().getFirst().input();
    }

    List<Long> calculatorPoints() {
        return archive != null || view == null ? null : view.calculatorPoints();
    }

    CalculatorDraft blankHand() {
        var table = view.freePlay();
        var ctx = FreePlayCalculator.contextInput(table);
        if (ctx != null) return CalculatorDraft.fromInput(ctx);
        var profile = VariantDefinitions.freePlayProfile(table.profileId()).orElseThrow();
        return new CalculatorDraft(HandCalculators.get(profile.variant()).orElseThrow(),
            FreePlayCalculator.rules(profile, table.tileSet()));
    }

    // Keep the server container open while editing a local copy of the hand.
    void openCalculator() { openCalculator(0); }

    void openCalculator(int winnerIndex) {
        // The button belongs to the last frame; an update since then may have taken the hand away.
        if (view.freePlay() == null && currentHand() == null) return;
        selectedTile = Tile.ABSENT;
        var wins = view.settlement() ? view.game().calculations() : List.<LiveHand>of();
        openCalculator(wins.isEmpty() ? CalculatorScreen.live(this)
            : new CalculatorScreen(this, wins.get(winnerIndex < wins.size() ? winnerIndex : 0).input()));
        targets.clear();
    }

    void openCalculator(CalculatorScreen next) {
        calculator = next;
        calculator.setWorldAndResolution(mc, width, height);
    }

    void closeCalculator() {
        if (calculator != null) calculator.saveLast();
        calculator = null;
    }

    boolean acceptsReplay(int window) { return inventorySlots.windowId == window && acceptsPage(); }

    /** Whether the lobby is open and free to show a page the server sent. */
    boolean acceptsPage() { return lobby != null && calculator == null && !preferencesOpen(); }

    private boolean preferencesOpen() {
        return archive instanceof PersonalSettings || archive instanceof ManualPage
            || archive instanceof PresetsPage || archive instanceof KeybindsPage
            || archive instanceof TableHelpPage;
    }

    ReplayPage archive() { return archive; }

    void archive(ReplayPage page) {
        drag = null;
        fpDrag = null;
        focus = null;
        TablePointDisplay.release(renderer.controller.pos);
        if (archive != null) archive.onGuiClosed();
        archive = page;
        targets.clear();
        if (archive != null) archive.setWorldAndResolution(mc, width, height);
    }

    @Override public void updateScreen() {
        super.updateScreen();
        ClientTable.held(table);
        if (view != null) settlement.tick(view);
        if (renderer.live()) renderer.controller.sync();
        if (calculator != null) calculator.updateScreen();
        if (archive != null && calculator == null) archive.updateScreen();
    }

    @Override public void onGuiClosed() {
        if (calculator != null) calculator.saveLast();
        TablePointDisplay.release(renderer.controller.pos);
        renderer.controller.restore();
        if (archive != null) archive.onGuiClosed();
        Keyboard.enableRepeatEvents(false);
        super.onGuiClosed();
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void drawScreen(int x, int y, float partialTicks) {
        stale = false;
        if (!renderer.live() || calculator != null) drawDefaultBackground();
        if (calculator != null) calculator.drawScreen(x, y, partialTicks);
        else if (archive != null) {
            if (renderer.live()) renderer.draw();
            archive.drawScreen(x, y, partialTicks);
        }
        else super.drawScreen(x, y, partialTicks);
        if (waiting.isEmpty()) return;
        var inputs = List.copyOf(waiting);
        waiting.clear();
        try {
            for (var input : inputs) if (mc.currentScreen == this) input.run();
        } catch (IOException error) {
            throw new java.io.UncheckedIOException(error);
        }
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int x, int y) {
        mouseX = x;
        mouseY = y;
        tooltip = null;
        targets.clear();
        if (lobby != null) lobby.draw(x, y);
        else if (!renderer.live()) {
            panel(0, 0, width, height);
            if (view != null) fontRenderer.drawStringWithShadow(I18n.format("variant.mchjong." + view.variant()), 13, 13, GOLD);
        } else if (view.settlement()) {
            renderer.draw();
            renderer.hud.clear();
            settlement.draw(view);
            if (view.exitVote() != null) vote();
        } else {
            match(x, y);
            return;
        }
        if (exitPanel.confirming()) confirm();
        finishTargets();
        if (lobby == null && tooltip != null) tooltip(tooltip, x, y);
    }

    private void vote() {
        targets.clear();
        tooltip = null;
        exitPanel.drawVote(view);
    }

    private void confirm() {
        targets.clear();
        tooltip = null;
        exitPanel.drawConfirm();
    }

    /** Finds the control with the keyboard focus among those of this frame and marks it. */
    private void finishTargets() {
        shown = List.copyOf(targets);
        if (focus != null) {
            int index = -1;
            for (int i = 0; i < targets.size() && index < 0; i++) {
                var target = targets.get(i);
                if (target.focusable() && target.at(focus.x(), focus.y(), focus.w(), focus.h())) index = i;
            }
            if (index < 0 && targets.size() == focusCount && targets.get(focusIndex).focusable()
                && targets.get(focusIndex).w() == focus.w() && targets.get(focusIndex).h() == focus.h()) index = focusIndex;
            focus = index < 0 ? null : targets.get(index);
            focusIndex = index;
        }
        focusCount = targets.size();
        if (focus != null && !exitPanel.confirming() && (lobby == null || !lobby.menuOpen()))
            outline(focus.x() - 1, focus.y() - 1, focus.w() + 2, focus.h() + 2, GOLD);
    }

    private void tooltip(String text, int x, int y) {
        drawHoveringText(fontRenderer.listFormattedStringToWidth(text, width / 2), x, y);
    }

    private void match(int x, int y) {
        boolean immersive = renderer.controller.immersive(), vote = view.exitVote() != null, riichi = view.riichi() != null;
        long now = Minecraft.getSystemTime();
        boolean dealing = renderer.controller.settings.animations && renderer.animator.dealing(now);
        int dragged = drag != null && moved ? drag.tile() : fpDrag != null && fpMoved ? fpDrag.tile() : Tile.ABSENT;
        var hud = renderer.hud;
        point(x, y, dealing);
        renderer.draw(vote ? HandMarks.NONE : marks(), dragged);
        int toolbarLeft = toolbar(false);
        if (!vote || immersive && !riichi) renderer.hud(toolbarLeft);
        else hud.clear();
        if (vote) {
            vote();
            if (exitPanel.confirming()) confirm();
            finishTargets();
            return;
        }
        var clock = ClientTable.of(table).clock();
        renderer.renderHandling(x, y, TableTurnClock.active(clock));
        int automationBottom = view.freePlay() != null && freePlay.modal() ? 0 : automation.draw(view);
        int automationWidth = automation.occupiedWidth(view);
        int left = immersive ? Math.max(automation.immersiveRight(view), hud.ownRight()) : 0;
        var hand = renderer.privateHand();
        int hints = height - renderer.top() - 16;
        if (view.freePlay() != null) {
            var grid = freePlay.draw(automationWidth, automationBottom, left);
            if (!immersive) hints = (grid == null ? height - 24 : grid.top()) - 22;
        } else if (immersive) immersiveActions(clock, automationWidth, left);
        else hints = actions(clock, automationWidth, hand);
        int tools = width - 30 - (immersive ? renderer.margin() : 0);
        if (!dealing && !freePlay.modal() && (view.freePlay() != null ? view.freeCalculator() : !view.game().calculations().isEmpty())) {
            calculatorButton(view.freePlay() == null ? tools : freePlay.clearOfMarkers(tools, hints - 4), hints - 4);
            tools -= 24;
        }
        if (view.freePlay() == null && !actionStrip.busy(view)) waits(tools, hints, hand);
        else waitHints.clear();

        var occupied = new ArrayList<>(controlAreas());
        if (hand != null) occupied.add(hand);
        if (waitHints.popupBounds() != null) occupied.add(waitHints.popupBounds());
        occupied.addAll(renderer.occupied(false));
        if (!immersive && !riichi && hud.cardsVisible()) occupied.add(TableHud.cardsBand(width));
        hud.focus(view, occupied);
        renderer.renderStatuses(occupied);
        if (view.freePlay() != null) freePlay.drawProposal();
        if (exitPanel.confirming()) {
            confirm();
            finishTargets();
            return;
        }
        finishTargets();
        waitHints.drawPopup(tableVariant());
        if (dragged >= 0) {
            var size = TileDimensions.of(tableVariant());
            int w = immersive ? renderer.handTileWidth() : riichi ? Math.clamp(width / 14, 16, 32) : 28;
            renderer.tileGui(tableVariant()).tile(dragged, x - w / 2, y - Math.round(w * size.ratio()) / 2, w,
                Math.max(2, Math.round(w / (riichi ? 8f : 12f))), false, size);
        } else if (tooltip != null) tooltip(tooltip, x, y);
        else if (renderer.hovered() >= 0) tooltip(tileLabel(renderer.hovered()), x, y);
        else if (view.freePlay() != null && freePlay.tooltip() != null) tooltip(freePlay.tooltip(), x, y);
        else if (!immersive && !covers(x, y)) renderer.dice.renderOverlay(x, y,
            view.freePlay() != null ? freePlay.canPickUpDice() : !actionStrip.busy(view) && action("pick_up_dice") >= 0);
    }

    /** Whether a control or a plate of the last frame lies over the table here. */
    private boolean covers(int x, int y) {
        return shown.stream().anyMatch(target -> target.contains(x, y)) || renderer.overPlate(x, y);
    }

    /** Points at the own tile, or in Free Play at any piece, a click would use. */
    private void point(int x, int y, boolean dealing) {
        boolean free = view.exitVote() == null && !exitPanel.confirming() && !dealing && !covers(x, y)
            && !(drag != null && moved) && !(fpDrag != null && fpMoved) && !renderer.handlingDrag.dragging();
        if (view.freePlay() == null) {
            renderer.hover(free ? pick(x, y) : Tile.ABSENT);
            return;
        }
        free &= freePlay.handVisible();
        if (renderer.controller.immersive()) {
            renderer.hover(free ? renderer.pick(x, y) : Tile.ABSENT);
            freePlay.hover(null, free && renderer.hovered() < 0 ? freePlay.ownMeld(x, y) : -1);
        } else {
            var piece = free ? freePiece(x, y) : null;
            freePlay.hover(piece, -1);
            renderer.hover(piece != null && piece.area() == ChineseTableScene.Area.HAND ? piece.tile() : Tile.ABSENT);
        }
    }

    /** The own tile under the pointer; while a riichi tile is chosen, only those that can declare it. */
    private int pick(int x, int y) {
        int tile = renderer.pick(x, y);
        return actionStrip.choosingRiichi() && tileAction(view.game(), "riichi", tile) < 0 ? Tile.ABSENT : tile;
    }

    private ChineseTableScene.Piece freePiece(int x, int y) {
        return renderer.controller.pickPiece(renderer.board(), freePlay::pickable, x, y, width, height);
    }

    /** How the own tiles stand out this frame. */
    private HandMarks marks() {
        int pointed = renderer.hovered();
        if (view.freePlay() != null) return freePlay.marks(pointed);
        boolean highlight = renderer.controller.settings.highlightTiles;
        var raised = selectedTile >= 0 ? Set.of(selectedTile) : Set.<Integer>of();
        var used = actionStrip.consumed();
        if (view.riichi() == null) {
            if (renderer.controller.immersive()) return new HandMarks(raised, raised, used);
            var green = new HashSet<>(used);
            if (highlight && pointed >= 0) green.add(pointed);
            return new HandMarks(raised, highlight ? raised : Set.of(), green);
        }
        var brass = new HashSet<>(raised);
        brass.addAll(advice.tiles());
        if (highlight && pointed >= 0) brass.add(pointed);
        var green = new HashSet<>(used);
        if (highlight && actionStrip.choosingRiichi()) for (var action : view.game().actions())
            if (action.name().equals("riichi")) green.addAll(action.tiles());
        return new HandMarks(raised, brass, green);
    }

    int freePlayMark(TableAnimator.Sample sample) { return freePlay.mark(sample); }

    /** Draws the seated actions and the clock around the hand on the table. Returns the row of the wait display. */
    private int actions(top.skyeyefast.mchjong.engine.TimeControl.Clock clock, int automationWidth, RiichiDrawReveal.Rect hand) {
        var grid = actionStrip.layout(view, automationWidth, 0);
        var riichi = view.riichi();
        var lanes = riichi != null ? TableLanes.riichi(hand, renderer.hud.bottom(), actionStrip.empty() ? 0 : grid.span(),
                riichi.washizu() != null, ActionStrip.washizuCalls(view), height)
            : TableLanes.chinese(hand, TableHud.contentTop(renderer.controller.settings) - 4, grid.span(),
                TableTurnClock.active(clock), height);
        actionStrip.draw(view, lanes.actions());
        TableTurnClock.draw(this, clock, width - 16, lanes.clock());
        return lanes.hints();
    }

    private void immersiveActions(top.skyeyefast.mchjong.engine.TimeControl.Clock clock, int automationWidth, int left) {
        var game = view.game();
        var grid = actionStrip.layout(view, automationWidth, left);
        int first = actionStrip.empty() ? width - renderer.margin() - 12 : actionStrip.draw(view, grid.top());
        TableTurnClock.drawImmersive(this, clock, grid, first, left);
        var dice = game.handling();
        if (dice != null && dice.diceOne() > 0 && game.seats().get(view.viewer()).hand().size() < 13
                && game.indicators().isEmpty() && game.focus() < 0 && left + 52 < first - 60) {
            int x = left + 4;
            for (int value : new int[] { dice.diceOne(), dice.diceTwo(), dice.diceThree() }) {
                if (value == 0) continue;
                die(value, x, grid.top() + 2);
                x += 16;
            }
        }
    }

    private void calculatorButton(int x, int y) {
        boolean hover = target(x, y, 20, 20, this::openCalculator);
        MahjongUi.button(x, y, 20, 20, "", Style.TILE, hover);
        GlStateManager.enableRescaleNormal();
        RenderHelper.enableGUIStandardItemLighting();
        GlStateManager.enableDepth();
        itemRender.renderItemAndEffectIntoGUI(CALCULATOR, x + 2, faceCenter(y, 20, Style.TILE) - 4);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        // Whatever is drawn later lies on top of the item.
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.disableDepth();
        GlStateManager.color(1, 1, 1, 1);
        if (hover) hint(CALCULATOR.getDisplayName());
    }

    /** The mark of the wait display, and its place above the middle of the hand between the controls and plates. */
    private void waits(int x, int y, RiichiDrawReveal.Rect hand) {
        boolean immersive = renderer.controller.immersive();
        int center = renderer.handCenterX(), bottom = hand == null ? height - 52 : hand.top();
        int half = Math.min(center - 8, width - 8 - center);
        var beside = new ArrayList<>(controlAreas());
        if (view.riichi() != null) beside.addAll(renderer.hud.areas);
        for (var area : beside) {
            if (area.top() >= bottom || area.bottom() <= bottom - 57) continue;
            if (area.left() > center) half = Math.min(half, area.left() - center - 4);
            else if (area.right() < center) half = Math.min(half, center - area.right() - 4);
        }
        int top = immersive ? renderer.top() + (int) (38 * renderer.scale()) : view.riichi() != null ? renderer.hud.bottom() + 4 : 38;
        waitHints.draw(view.waits(), x, y, center - half, center + half, bottom, top);
    }

    /** The action with a name, or -1. */
    private int action(String name) {
        var actions = view.game().actions();
        for (int i = 0; i < actions.size(); i++) if (actions.get(i).name().equals(name)) return i;
        return -1;
    }

    int mouseXPosition() { return mouseX; }
    int mouseYPosition() { return mouseY; }

    void toggleAutoSort() {
        if (view == null || view.viewer() < 0) return;
        if (view.freePlay() != null) {
            freePlayOrder.toggleAutoSort(view.freePlay(), view.incarnation());
            renderer.reorder();
            return;
        }
        if (view.scored() == null) return;
        chineseOrder.toggleAutoSort();
        renderer.reorder();
    }

    void hint(String text) { tooltip = text; }

    boolean hovering(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    int selectedTile() { return selectedTile; }
    void clearSelection() { selectedTile = Tile.ABSENT; lastClick = Tile.ABSENT; }
    void clearFocus() { focus = null; }
    void requestExit() { if (view != null) exitPanel.request(view); }

    boolean acceptsKeys() { return showsPlay() && !view.paused(); }

    /** Whether the hand is in play, also while the match waits for a missing player. */
    boolean showsPlay() {
        return renderer.live() && archive == null && calculator == null && !exitPanel.confirming()
            && view != null && view.exitVote() == null && !view.settlement()
            && (view.freePlay() == null || !freePlay.modal());
    }

    boolean acceptsViewKey() { return acceptsKeys() || atSettlement(); }

    private boolean atSettlement() {
        return renderer.live() && archive == null && calculator == null && !exitPanel.confirming()
            && view != null && view.exitVote() == null && view.settlement();
    }

    /** The camera moves during play and whenever a settlement lies open in front of it. */
    private boolean movesCamera() { return acceptsKeys() || atSettlement(); }


    /** Where this frame's controls are, for hints drawn around them. */
    List<RiichiDrawReveal.Rect> controlAreas() {
        return targets.stream().map(t -> new RiichiDrawReveal.Rect(t.x(), t.y(), t.w(), t.h())).toList();
    }

    static void die(int value, int x, int y) {
        GlStateManager.color(1, 1, 1, 1);
        Minecraft.getMinecraft().getTextureManager().bindTexture(new ResourceLocation("mchjong:textures/item/dice_" + value + ".png"));
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, 14, 14, 14, 14);
    }

    String actionLabel(TableView.Game game, TableView.Action action) {
        if (action.suit() >= 0) {
            return I18n.format("sichuan.mchjong.void_choice",
                I18n.format("sichuan.mchjong.suit." + action.suit()));
        }
        String key;
        if (action.name().equals("win") && "TURN".equals(game.phase())) {
            key = view.variant() + ".mchjong.action.self_drawn";
        } else if ("hong_kong".equals(view.variant()) && action.name().equals("win")
            && !"TURN".equals(game.phase()) && game.robbableKong()) {
            key = "hong_kong.mchjong.action.rob_kong";
        } else if (view.variant().equals("mcr") && action.name().equals("melded_kong") && "TURN".equals(game.phase())) {
            key = "mcr.mchjong.action.added_kong";
        } else {
            key = view.variant() + ".mchjong.action." + action.name();
        }
        return I18n.hasKey(key) ? I18n.format(key) : I18n.format("action.mchjong." + action.name());
    }

    private MahjongVariant gameVariant() {
        return MahjongVariant.valueOf(view.variant().toUpperCase(java.util.Locale.ROOT));
    }

    String tileLabel(int id) {
        return TileFaces.tileLabel(id, renderer.controller.settings.notation, faces(tableVariant()).id());
    }

    private MahjongVariant tableVariant() { return view.freePlay() == null ? gameVariant() : freePlay.variant(); }

    String name(int seat) {
        var member = view.members().get(seat);
        if (member.externalBotId() != null) return view.botName(member);
        return member.bot() ? I18n.format("ui.mchjong.bot", seat + 1) : RoomMembers.name(member.name());
    }

    private static int discard(TableView.Game game, int id) {
        return tileAction(game, "discard", id);
    }

    private static int tileAction(TableView.Game game, String name, int id) {
        for (int index = 0; index < game.actions().size(); index++) {
            var action = game.actions().get(index);
            if (action.name().equals(name) && action.tiles().contains(id)) return index;
        }
        return -1;
    }

    static void line(List<Integer> tiles, int x, int y, int space, int size, MahjongVariant variant) {
        if (tiles.isEmpty()) return;
        int step = Math.min(size, space / tiles.size());
        for (int tile : tiles) {
            tile(tile, x, y, step, variant);
            x += step;
        }
    }

    static void tile(int id, int x, int y, int w, MahjongVariant variant) {
        if (w < 3) return;
        int h = w * 3 / 2;
        drawRect(x, y + 1, x + w - 1, y + h, 0xffa48e67);
        if (id < 0) {
            tileBack(x, y, w - 1, h - 2);
            return;
        }
        faces(variant).draw(id, x, y, w - 1, h - 2);
    }

    private static TileFaces faces(MahjongVariant variant) {
        var screen = Minecraft.getMinecraft().currentScreen;
        if (screen instanceof ReplayScreen replay) return replay.faces();
        if (screen instanceof TableScreen table) {
            if (table.archive instanceof ReplayScreen replay) return replay.faces();
            if (table.lobby == null) return TileFaces.of(variant, table.renderer.appearance());
        }
        return TileFaces.of(variant);
    }

    private void label(String key, int x, int y, int color) {
        fontRenderer.drawStringWithShadow(I18n.format(key), x, y, color);
    }

    void button(int x, int y, int w, String text, Style style, Runnable click) { button(x, y, w, 19, text, style, click); }

    void button(int x, int y, int w, int h, String text, Style style, Runnable click) {
        int top = style == Style.SELECTED ? y - 2 : y;
        boolean disabled = style == Style.DISABLED, hover = disabled ? cover(x, top, w, h) : target(x, top, w, h, click);
        MahjongUi.button(x, y, w, h, text, style, hover && !disabled);
        if (hover && fontRenderer.getStringWidth(text) > w - 6) hint(text);
    }

    void arrow(int x, int y, int w, Icon icon, Runnable click) {
        iconButton(x, y, w, 19, icon, Style.TILE, target(x, y, w, 19, click));
    }

    boolean target(int x, int y, int w, int h, Runnable click) {
        return add(new Target(x, y, w, h, click, true, true, false));
    }

    /** A control that keeps the keyboard focus after it was used, to be used again. */
    boolean toggle(int x, int y, int w, int h, Runnable click) {
        return add(new Target(x, y, w, h, click, true, true, true));
    }

    boolean backdropTarget(int x, int y, int w, int h, Runnable click) {
        return add(new Target(x, y, w, h, click, false, false, false));
    }

    /** Something that takes the pointer from what lies below without doing anything itself, such as a disabled button. */
    boolean cover(int x, int y, int w, int h) {
        return add(new Target(x, y, w, h, () -> { }, false, false, false));
    }

    /** Something that only shows more under the pointer or the keyboard focus. Returns whether it has either. */
    boolean hintTarget(int x, int y, int w, int h) {
        return add(new Target(x, y, w, h, () -> { }, true, false, true)) || focusedOn(x, y, w, h);
    }

    private boolean add(Target target) {
        targets.add(target);
        return target.contains(mouseX, mouseY);
    }

    boolean focusedOn(int x, int y, int w, int h) { return focus != null && focus.at(x, y, w, h); }

    /** Draws a panel over everything so far, whose controls therefore come first. */
    void onTop(Runnable panel) {
        var below = List.copyOf(targets);
        targets.clear();
        panel.run();
        targets.addAll(below);
    }

    boolean clickTarget(int x, int y) {
        for (var target : targets) {
            if (target.contains(x, y)) {
                if (target.sound()) MahjongUi.playClick();
                target.click().run();
                return true;
            }
        }
        return false;
    }

    void clearTargets() { targets.clear(); }

    private void toggleView() {
        freePlay.clearFlip();
        drag = null;
        fpDrag = null;
        focus = null;
        renderer.controller.toggle();
        targets.clear();
    }

    boolean canPay() {
        return view != null && view.drawers() != null && view.viewer() >= 0
            && view.exitVote() == null && !view.paused() && view.dealWaitTicks() == 0;
    }

    String drawerLabel() {
        boolean cards = view != null && view.drawers() != null
            && view.drawers().medium() == top.skyeyefast.mchjong.engine.PaymentMedium.SCORING_CARDS;
        return I18n.format(cards ? "cards.mchjong.drawer" : "ui.mchjong.drawer");
    }

    void openDrawer() {
        if (!canPay()) return;
        renderer.controller.release();
        choose(OPEN_DRAWER, view.roomDecision(), view.viewer());
    }

    /** The table menu along the top right, or {@code framed} in the tab row of an open settlement. Returns its left edge. */
    int toolbar(boolean framed) {
        boolean immersive = renderer.controller.immersive();
        int y = framed ? ResultFrame.CONTENT : immersive ? renderer.top() + 4 : 8;
        int right = width - (framed ? ResultFrame.CONTENT : immersive ? renderer.margin() + 4 : 8);
        // A vote leaves only the place of the menu, which the plates beside it keep to.
        boolean vote = view.exitVote() != null, canExit = !view.finished();
        boolean showDrawer = !view.settlement() && (canPay() || vote && view.drawers() != null);
        // Reserve the framed status area before fitting translated toolbar labels.
        int available = right - (framed ? 130 : immersive ? renderer.margin() + 112 : 120);
        int controls = 2 + (canExit ? 1 : 0) + (showDrawer ? 1 : 0);
        int maxWidth = Math.max(30, (available - (controls - 1) * 4) / controls);
        if (canExit) {
            String end = I18n.format("ui.mchjong.exit");
            int span = Math.min(maxWidth, fontRenderer.getStringWidth(end) + 14);
            if (!vote) button(right - span, y, span, end, Style.TILE, this::requestExit);
            right -= span + 4;
        }
        if (showDrawer) {
            String label = drawerLabel();
            int w = Math.min(maxWidth, fontRenderer.getStringWidth(label) + 14);
            if (!vote) button(right - w, y, w, label, Style.TILE, this::openDrawer);
            right -= w + 4;
        }
        String settings = I18n.format("settings.mchjong.scopes");
        int settingsWidth = Math.min(maxWidth, fontRenderer.getStringWidth(settings) + 14);
        if (!vote) button(right - settingsWidth, y, settingsWidth, settings, Style.TILE, this::openSettings);
        right -= settingsWidth + 4;
        String mode = I18n.format(immersive ? "ui.mchjong.view_seated" : "ui.mchjong.view_immersive");
        int span = Math.min(maxWidth, fontRenderer.getStringWidth(mode) + 14);
        if (vote) return right - span;
        button(right - span, y, span, mode, Style.TILE, this::toggleView);
        if (TableKeys.VIEW.getKeyCode() != 0 && hovering(right - span, y, span, 19)) {
            hint(mode + "\n" + I18n.format("ui.mchjong.shortcut", TableKeys.VIEW.getDisplayName()));
        }
        return right - span;
    }

    void openSettings() {
        renderer.controller.release();
        archive(new PersonalSettings(this));
    }

    void choose(TableNetwork.Kind kind, long token, int index) {
        TableNetwork.choose(inventorySlots.windowId, view.incarnation(), kind, token, index);
    }

    @Override protected void keyTyped(char character, int key) throws IOException {
        keyTyped(character, key, Keyboard.isRepeatEvent());
    }

    private void keyTyped(char character, int key, boolean held) throws IOException {
        if (calculator != null) {
            calculator.keyTyped(character, key);
            return;
        }
        if (archive != null) {
            archive.type(character, key);
            return;
        }
        // At the table, a key held down only moves the selection on.
        if (held && key != Keyboard.KEY_LEFT && key != Keyboard.KEY_RIGHT && (lobby == null || !lobby.typing())) return;
        if (stale) {
            waiting.add(() -> keyTyped(character, key, held));
            return;
        }
        if (exitPanel.keyTyped(key)) return;
        if (lobby != null && lobby.keyTyped(character, key)) return;
        if (key == Keyboard.KEY_ESCAPE && renderer.handlingDrag.dragging()) {
            renderer.handlingDrag.clearDrag();
            renderer.invalidate();
            return;
        }
        if (key == Keyboard.KEY_ESCAPE && drag != null) {
            drag = null;
            moved = false;
            selectedTile = Tile.ABSENT;
            renderer.invalidate();
            return;
        }
        if (key == Keyboard.KEY_ESCAPE && fpDrag != null) {
            fpDrag = null;
            fpMoved = false;
            renderer.invalidate();
            return;
        }
        if (key == Keyboard.KEY_ESCAPE && cancelSelection()) return;
        if (key == Keyboard.KEY_TAB && !targets.isEmpty()) {
            cycleFocus(isShiftKeyDown() ? -1 : 1);
            return;
        }
        if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER || key == Keyboard.KEY_SPACE) && focus != null) {
            var target = focus;
            if (!target.keep()) focus = null;
            if (target.sound()) MahjongUi.playClick();
            target.click().run();
            return;
        }
        if (shortcut(key)) return;
        renderer.invalidate();
        if (view != null && view.exitVote() == null && !view.paused() && !view.settlement()) {
            if (view.freePlay() != null && freePlay.keyTyped(key)) return;
            if (view.game() != null && playKey(view.game(), key)) return;
        }
        // Only ESC closes the table screen; the inventory key must not accidentally leave a match.
        if (key == Keyboard.KEY_ESCAPE) mc.player.closeScreen();
    }

    /** Drops the advice, the choice of a riichi tile and the selected tiles. Returns whether there were any. */
    private boolean cancelSelection() {
        if (view == null || lobby != null || view.settlement()) return false;
        boolean any = view.freePlay() != null ? freePlay.cancel()
            : actionStrip.choosingRiichi() || selectedTile != Tile.ABSENT || advice.showing() || advice.failed();
        if (!any) return false;
        advice.clear();
        actionStrip.cancelRiichi();
        clearSelection();
        focus = null;
        renderer.invalidate();
        return true;
    }

    private void cycleFocus(int dir) {
        var indices = new ArrayList<Integer>();
        for (int i = 0; i < targets.size(); i++) if (targets.get(i).focusable()) indices.add(i);
        if (indices.isEmpty()) { focus = null; return; }
        int current = focus == null ? -1 : indices.indexOf(focusIndex);
        focusIndex = current < 0 ? (dir > 0 ? indices.getFirst() : indices.getLast())
            : indices.get(Math.floorMod(current + dir, indices.size()));
        focus = targets.get(focusIndex);
        focusCount = targets.size();
    }

    private boolean shortcut(int key) {
        if (drag != null || !acceptsViewKey()) return false;
        if (TableKeys.VIEW.isActiveAndMatches(key)) {
            toggleView();
            return true;
        }
        if (!acceptsKeys()) return false;
        if (TableKeys.PASS.isActiveAndMatches(key) && view.game() != null) {
            var game = view.game();
            for (int i = 0; i < game.actions().size(); i++) {
                if (!game.actions().get(i).name().equals("pass")) continue;
                selectedTile = Tile.ABSENT;
                actionStrip.submit(view, i);
                return true;
            }
        }
        return automation.shortcut(view, key);
    }

    private boolean playKey(TableView.Game game, int key) {
        String declared = actionStrip.choosingRiichi() ? "riichi" : "discard";
        if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) {
            var choices = renderer.board().state.seats().get(view.viewer()).hand();
            if (choices.stream().anyMatch(id -> id < 0)) return false;
            if (actionStrip.choosingRiichi()) choices = choices.stream().filter(id -> tileAction(game, declared, id) >= 0).toList();
            if (choices.isEmpty()) return false;
            advice.clear();
            focus = null;
            selectedTile = cycle(choices, selectedTile, key);
            renderer.invalidate();
            return true;
        }
        if (key != Keyboard.KEY_RETURN && key != Keyboard.KEY_NUMPADENTER || selectedTile == Tile.ABSENT) return false;
        // The suit to void is confirmed with its button.
        if ("sichuan".equals(view.variant()) && "VOIDING".equals(game.phase())) return true;
        int index = tileAction(game, declared, selectedTile);
        if (index < 0) return false;
        clearSelection();
        actionStrip.submit(view, index);
        return true;
    }

    static int cycle(List<Integer> choices, int selected, int key) {
        int current = choices.indexOf(selected);
        if (key == Keyboard.KEY_RIGHT) return choices.get((current + 1) % choices.size());
        return choices.get(current <= 0 ? choices.size() - 1 : current - 1);
    }

    @Override public void handleMouseInput() throws IOException {
        if (archive instanceof KeybindsPage kb) {
            kb.forwardMouseInput();
            return;
        }
        super.handleMouseInput();
        int delta = Mouse.getEventDWheel();
        if (calculator != null && delta != 0) {
            calculator.scroll(delta);
            return;
        }
        if (archive != null) {
            if (delta != 0) archive.scroll(delta);
            return;
        }
        if (delta == 0) return;
        int x = Mouse.getEventX() * width / mc.displayWidth, y = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        if (movesCamera() && !settlement.scroll(view, delta) && shown.stream().noneMatch(target -> target.contains(x, y)))
            renderer.controller.scroll(Integer.signum(delta), isShiftKeyDown());
        if (lobby != null) lobby.scroll(x, y, -Integer.signum(delta));
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        if (calculator != null) {
            calculator.mouseClicked(x, y, button);
            return;
        }
        if (archive != null) {
            archive.click(x, y, button);
            return;
        }
        if (stale) {
            waiting.add(() -> mouseClicked(x, y, button));
            return;
        }
        if (button != 0) {
            if (shortcut(button - 100) || button != 1 || targets.stream().anyMatch(target -> target.contains(x, y))) return;
            // With a camera to turn, only a click without dragging cancels.
            if (!movesCamera() || !renderer.controller.press(x, y)) cancelSelection();
            return;
        }
        renderer.invalidate();
        if (lobby != null) lobby.focus(x, y);
        focus = null;
        for (var target : List.copyOf(targets)) {
            if (!target.contains(x, y)) continue;
            if (target.focusable() && !target.sound()) {
                focus = target;
                focusIndex = targets.indexOf(target);
            }
            if (target.sound()) MahjongUi.playClick();
            if (lobby != null) targets.clear();
            target.click().run();
            return;
        }
        if (renderer.live() && renderer.overPlate(x, y) || shortcut(button - 100)) return;
        if (view != null && settlement.showsTable(view)) {
            if (!(canPay() && openDrawerAt(x, y))) TablePointDisplay.hold(renderer.controller.pos);
            return;
        }
        if (!acceptsKeys()) return;
        if (view.freePlay() != null ? clickFreePlay(x, y) : clickTable(x, y)) return;
        if (canPay() && openDrawerAt(x, y)) return;
        TablePointDisplay.hold(renderer.controller.pos);
        renderer.invalidate();
    }

    private boolean clickFreePlay(int x, int y) {
        long sequence = view.freePlay().sequence();
        if (renderer.controller.immersive()) {
            int tile = renderer.pick(x, y), index = freePlay.handIndexOfTile(tile), meld = index < 0 ? freePlay.ownMeld(x, y) : -1;
            if (meld >= 0) freePlay.addToMeld(meld);
            if (index < 0) return meld >= 0;
            fpDrag = new FreePlayDrag(index, tile, x, y, sequence);
            fpMoved = false;
            return true;
        }
        if (freePlay.canPickUpDice() && renderer.dice.hit(x, y)) {
            freePlay.pickUpDice();
            return true;
        }
        var piece = freePiece(x, y);
        if (piece == null) return false;
        if (piece.area() == ChineseTableScene.Area.HAND) {
            fpDrag = new FreePlayDrag(piece.index(), piece.tile(), x, y, sequence);
            fpMoved = false;
        } else freePlay.use(piece);
        return true;
    }

    /** A click on the dice, the tiles to take or an own tile. */
    private boolean clickTable(int x, int y) {
        var game = view.game();
        boolean busy = actionStrip.busy(view);
        if (!renderer.controller.immersive()) {
            int dice = action("pick_up_dice");
            if (dice >= 0 && !busy && renderer.dice.hit(x, y)) {
                actionStrip.submit(view, dice);
                return true;
            }
            if (!busy && !(view.riichi() != null
                    && renderer.animator.moving(Minecraft.getSystemTime(), renderer.controller.settings.animations)) && takesTiles(x, y)) {
                var felt = renderer.controller.tablePoint(x, y, width, height);
                if (felt != null) {
                    renderer.handlingDrag.begin(felt);
                    focus = null;
                    return true;
                }
            }
        }
        int id = pick(x, y);
        // A click beside the tiles that can declare riichi does nothing to the hand.
        if (id < 0) return actionStrip.choosingRiichi() && renderer.pick(x, y) >= 0;
        advice.clear();
        if (actionStrip.choosingRiichi()) {
            clearSelection();
            actionStrip.submit(view, tileAction(game, "riichi", id));
        } else if ("sichuan".equals(view.variant()) && "VOIDING".equals(game.phase())) {
            if (ActionStrip.voidAction(game, id) >= 0) selectedTile = id;
        } else if (canHandDrag(id)) {
            drag = new HandDrag(id, x, y, selectedTile, game.decision());
            if (canReorder()) selectedTile = id;
            moved = false;
        } else discardClick(id, selectedTile, false);
        return true;
    }

    /** Whether the pointer touches the tiles a manual table wants moved next. */
    private boolean takesTiles(int x, int y) {
        var handling = renderer.handlingDrag;
        if (!handling.available()) return false;
        var board = renderer.board();
        if (renderer.controller.pickPiece(board, handling::isSource, x, y, width, height) != null) return true;
        if (renderer.tileBag() && (handling.type().equals("take_packet") || handling.type().equals("draw"))) {
            var bag = new net.minecraft.util.math.AxisAlignedBB(
                -RiichiTableScene.BAG_HALF, TableGeometry.FELT_Y, -RiichiTableScene.BAG_HALF,
                RiichiTableScene.BAG_HALF, TableGeometry.FELT_Y + renderer.currentBagHeight(), RiichiTableScene.BAG_HALF);
            if (renderer.controller.hitsBox(bag, x, y, width, height)) return true;
        }
        var wall = renderer.controller.pickPiece(board, p -> p.area() == ChineseTableScene.Area.WALL, x, y, width, height);
        return wall != null && board.pieces.stream().anyMatch(p -> handling.isSource(p)
            && p.position().squareDistanceTo(wall.position()) < 0.03);
    }

    /** The drawer the pointer touches at the table itself. */
    private boolean openDrawerAt(int x, int y) {
        int side = renderer.controller.immersive() ? -1 : renderer.controller.pickDrawer(x, y, width, height);
        if (side < 0) return false;
        renderer.controller.release();
        choose(OPEN_DRAWER, view.roomDecision(), side);
        return true;
    }

    private void discardClick(int id, int previous, boolean dragged) {
        var game = view.game();
        int index = discard(game, id);
        if (index < 0) return;
        long now = Minecraft.getSystemTime();
        if (dragged || !renderer.controller.settings.doubleClick || previous == id && lastClick == id && now - lastClickAt <= 450) {
            lastClick = Tile.ABSENT;
            actionStrip.submit(view, index);
        } else {
            selectedTile = lastClick = id;
            lastClickAt = now;
        }
    }

    private boolean canReorder() {
        if (!acceptsKeys()) return false;
        if (view.riichi() != null && view.riichi().autoPlay() != null) return !view.riichi().autoPlay().sort();
        return view.scored() != null && !chineseOrder.autoSort();
    }

    private boolean canHandDrag(int id) {
        return acceptsKeys() && view != null && view.game() != null
            && (canReorder() || discard(view.game(), id) >= 0);
    }

    private boolean moved(int x, int y) {
        return Math.hypot(x - drag.x(), y - drag.y()) > 4 * (renderer.controller.immersive() ? renderer.scale() : 1);
    }

    private boolean fpMovedCheck(int x, int y) {
        return Math.hypot(x - fpDrag.x(), y - fpDrag.y()) > 4 * (renderer.controller.immersive() ? renderer.scale() : 1);
    }

    private void releaseFreePlayTile(int x, int y) {
        var start = fpDrag;
        boolean dragged = fpMoved || fpMovedCheck(x, y);
        fpDrag = null;
        fpMoved = false;
        renderer.invalidate();
        if (view == null || view.freePlay() == null || view.exitVote() != null || view.paused()) return;
        if (!dragged) {
            freePlay.click(start.index(), start.sequence());
            return;
        }
        if (y <= start.y() - (renderer.controller.immersive() ? 96 * renderer.scale() : 48)) {
            freePlay.discard(start.index(), false, start.sequence());
            return;
        }
        if (freePlayOrder.autoSort() || targets.stream().anyMatch(t -> t.contains(x, y))) return;
        int target = -1, tile = -1;
        if (renderer.controller.immersive()) {
            tile = renderer.pick(x, y);
            target = freePlay.handIndexOfTile(tile);
        } else {
            var piece = freePiece(x, y);
            if (piece != null && piece.area() == ChineseTableScene.Area.HAND) {
                target = piece.index();
                tile = piece.tile();
            }
        }
        if (target < 0 || target == start.index()) return;
        double center = tile >= 0 ? renderer.handCenter(tile) : width / 2.0;
        if (freePlayOrder.move(start.index(), target, x > center)) renderer.reorder();
    }

    private void releaseTile(int x, int y) {
        var start = drag;
        boolean dragged = moved || moved(x, y);
        drag = null;
        selectedTile = Tile.ABSENT;
        renderer.invalidate();
        if (view.game() == null || view.game().decision() != start.decision()
                || targets.stream().anyMatch(t -> t.contains(x, y))) return;
        if (!dragged || y <= start.y() - (renderer.controller.immersive() ? 96 * renderer.scale() : 48)) {
            discardClick(start.tile(), start.previous(), dragged);
            return;
        }
        if (!canReorder()) return;
        int target = renderer.pick(x, y);
        if (target < 0 || target == start.tile()) return;
        if (view.riichi() != null) {
            TableNetwork.choose(inventorySlots.windowId, view.incarnation(), RIICHI_REORDER, start.decision(), 0,
                List.of(start.tile(), target, x > renderer.handCenter(target) ? 1 : 0));
        } else if (chineseOrder.reorder(start.tile(), target, x > renderer.handCenter(target))) {
            renderer.reorder();
        }
    }

    @Override protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (calculator != null) {
            calculator.mouseDrag(x, y, button, elapsed);
            return;
        }
        if (archive != null && calculator == null) {
            archive.drag(x, y, button, elapsed);
            return;
        }
        if (button == 0 && renderer.handlingDrag.dragging()) {
            var felt = renderer.controller.tablePoint(x, y, width, height);
            if (felt != null) renderer.handlingDrag.move(felt);
            renderer.invalidate();
            return;
        }
        if (button == 0 && drag != null) moved |= moved(x, y);
        if (button == 0 && fpDrag != null) fpMoved |= fpMovedCheck(x, y);
        if (button == 1 && movesCamera()) renderer.controller.drag(x, y, isShiftKeyDown());
    }

    @Override protected void mouseReleased(int x, int y, int button) {
        if (calculator != null) {
            calculator.mouseRelease(x, y, button);
            return;
        }
        if (!waiting.isEmpty()) {
            waiting.add(() -> mouseReleased(x, y, button));
            return;
        }
        if (button == 0 && TablePointDisplay.active(renderer.controller.pos)) {
            TablePointDisplay.release(renderer.controller.pos);
            renderer.invalidate();
        }
        if (archive != null && calculator == null) {
            archive.release(x, y, button);
            return;
        }
        if (button == 0 && renderer.handlingDrag.dragging()) {
            int action = renderer.handlingDrag.release(covers(x, y) ? null : renderer.controller.tablePoint(x, y, width, height));
            renderer.invalidate();
            if (action >= 0 && view != null && view.game() != null) actionStrip.submit(view, action);
            return;
        }
        if (button == 0 && fpDrag != null) {
            releaseFreePlayTile(x, y);
            return;
        }
        if (button == 0 && drag != null) {
            releaseTile(x, y);
            return;
        }
        if (button == 1 && renderer.controller.releaseDrag()) cancelSelection();
        super.mouseReleased(x, y, button);
    }

    private record Target(int x, int y, int w, int h, Runnable click, boolean focusable, boolean sound, boolean keep) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
        boolean at(int left, int top, int width, int height) { return x == left && y == top && w == width && h == height; }
    }
}
