package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.Tile;

import static top.skyeyefast.mchjong.legacy.TableNetwork.Kind.*;

public final class TableScreen extends GuiContainer {
    private final List<Target> targets = new ArrayList<>();
    private TableView view;
    TableView currentView() { return view; }
    net.minecraft.util.math.BlockPos tablePos() {
        return inventorySlots instanceof TableContainer container ? container.table().getPos() : null;
    }
    final AdvicePanel advice = new AdvicePanel(this);
    final TableAudio audio = new TableAudio();
    private CalculatorScreen calculator;
    private ReplayPage archive;
    private final FreePlayPanel freePlay = new FreePlayPanel(this);
    private final TableResults results = new TableResults(this);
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
    private int fpLastClick = -1;
    private long fpLastClickAt;
    private int focusedTarget = -1;
    private String tooltip;
    private int selectedTile = Tile.ABSENT;
    private RoomLobby lobby;
    private int mouseX;
    private int mouseY;
    final TableRenderer renderer;
    private List<Integer> preview = List.of();
    private int lastClick = Tile.ABSENT;
    private long lastClickAt;

    TableScreen(TableContainer container) {
        super(container);
        renderer = new TableRenderer(this, container.table().getPos());
        chineseOrder = ChineseHandOrder.of(container.table().getPos());
        freePlayOrder = FreePlayHandOrder.of(container.table().getPos());
    }

    static void receiveProfile(int window, top.skyeyefast.mchjong.engine.stats.ProfileView profile) {
        Minecraft client = Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.currentScreen instanceof TableScreen screen && screen.inventorySlots.windowId == window
                    && screen.lobby != null && screen.archive == null) screen.lobby.profile(profile);
        });
    }

    static void receive(int window, TableView update) {
        Minecraft client = Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.currentScreen instanceof TableScreen screen && screen.inventorySlots.windowId == window) {
                boolean decisionChanged = screen.actionStrip.receive(update);
                if (decisionChanged || screen.view == null || screen.view.game() == null || update.game() == null
                        || !screen.view.incarnation().equals(update.incarnation())) {
                    screen.selectedTile = Tile.ABSENT;
                    screen.lastClick = Tile.ABSENT;
                    screen.preview = List.of();
                    screen.drag = null;
                    screen.fpDrag = null;
                    screen.focusedTarget = -1;
                }
                screen.exitPanel.sync(update);
                if (screen.calculator != null && !screen.canKeepCalculator(update)) screen.closeCalculator();
                if (!update.settlement() || screen.view == null
                        || !screen.view.incarnation().equals(update.incarnation())
                        || (screen.view.riichi() != null && update.riichi() != null
                            && screen.view.riichi().handNumber() != update.riichi().handNumber())
                        || (screen.view.scored() != null && update.scored() != null
                            && screen.view.scored().handNumber() != update.scored().handNumber())
                        || !screen.view.settlement()) screen.results.reset();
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
                screen.audio.receive(screen, screen.view, update);
                screen.automation.received();
                screen.view = update;
                screen.advice.sync(update);
                screen.refreshBoard();
                screen.targets.clear();
            }
        });
    }

    @Override public void initGui() {
        drag = null;
        fpDrag = null;
        focusedTarget = -1;
        xSize = width;
        ySize = height;
        super.initGui();
        if (lobby != null) lobby.dismiss();
        if (archive != null) archive.setWorldAndResolution(mc, width, height);
        if (calculator != null) calculator.setWorldAndResolution(mc, width, height);
    }

    private boolean canKeepCalculator(TableView next) {
        if (!next.incarnation().equals(view.incarnation())) return false;
        if (archive != null) return next.lobby() != null;
        if (view.freePlay() != null) return next.freeCalculator() && (!view.freePlay().opened() || next.freePlay().opened());
        return next.game() != null && !next.game().calculations().isEmpty() && next.settlement() == view.settlement()
            && next.game().handNumber() == view.game().handNumber();
    }

    CalculatorInput currentHand() {
        return view.freePlay() == null ? view.game().calculations().getFirst().input() : FreePlayCalculator.load(view.freePlay());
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
        selectedTile = Tile.ABSENT;
        List<CalculatorInput> hands = List.of();
        if (view.settlement()) {
            var all = view.game().calculations().stream().map(LiveHand::input).toList();
            if (!all.isEmpty() && winnerIndex > 0 && winnerIndex < all.size()) {
                var reordered = new ArrayList<CalculatorInput>(all.size());
                reordered.add(all.get(winnerIndex));
                for (int i = 0; i < all.size(); i++) if (i != winnerIndex) reordered.add(all.get(i));
                hands = reordered;
            } else hands = all;
        }
        calculator = new CalculatorScreen(this, hands);
        calculator.setWorldAndResolution(mc, width, height);
        targets.clear();
    }

    void closeCalculator() {
        if (calculator != null) calculator.saveLast();
        calculator = null;
    }

    boolean acceptsReplay(int window) {
        return inventorySlots.windowId == window && lobby != null && calculator == null
            && !preferencesOpen();
    }

    private boolean preferencesOpen() {
        return archive instanceof PersonalSettings || archive instanceof ManualPage
            || archive instanceof PresetsPage || archive instanceof KeybindsPage
            || archive instanceof TableHelpPage;
    }

    ReplayPage archive() { return archive; }

    void archive(ReplayPage page) {
        drag = null;
        fpDrag = null;
        focusedTarget = -1;
        TablePointDisplay.release(renderer.controller.pos);
        if (archive != null) archive.onGuiClosed();
        archive = page;
        targets.clear();
        if (archive != null) archive.setWorldAndResolution(mc, width, height);
    }

    void openReplayCalculator(List<CalculatorInput> wins) {
        calculator = new CalculatorScreen(this, wins);
        calculator.setWorldAndResolution(mc, width, height);
    }

    @Override public void updateScreen() {
        super.updateScreen();
        audio.tick();
        if (view != null && view.settlement() && view.exitVote() == null) results.tick(view, audio);
        if (renderer.live()) renderer.controller.sync();
        if (calculator != null) calculator.updateScreen();
        if (archive != null && calculator == null) archive.updateScreen();
    }

    @Override public void onGuiClosed() {
        if (calculator != null) calculator.saveLast();
        TablePointDisplay.release(renderer.controller.pos);
        renderer.controller.restore();
        if (archive != null) archive.onGuiClosed();
        audio.close();
        super.onGuiClosed();
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void drawScreen(int x, int y, float partialTicks) {
        if (!renderer.live() || calculator != null) drawDefaultBackground();
        if (calculator != null) calculator.drawScreen(x, y, partialTicks);
        else if (archive != null) {
            if (renderer.live() && renderer.controller.immersive()) renderer.draw(-1, -1, _ -> false);
            archive.drawScreen(x, y, partialTicks);
        }
        else super.drawScreen(x, y, partialTicks);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int x, int y) {
        mouseX = x;
        mouseY = y;
        tooltip = null;
        targets.clear();
        if (lobby != null) {
            lobby.draw(x, y);
            if (exitPanel.confirming()) {
                targets.clear();
                exitPanel.drawConfirm();
            }
            return;
        }
        if (view != null && view.exitVote() != null) renderer.clearHover();
        if (renderer.live() && view.settlement()) {
            renderer.draw(-1, -1, _ -> false);
            var game = view.game();
            results.drawLive(view, game, audio);
            if (view.exitVote() != null) {
                targets.clear();
                exitPanel.drawVote(view);
            }
            if (exitPanel.confirming()) {
                targets.clear();
                exitPanel.drawConfirm();
            }
            drawFocusRing();
            if (tooltip != null) drawHoveringText(fontRenderer.listFormattedStringToWidth(tooltip, width / 2), x, y);
            return;
        }
        if (renderer.live()) {
            boolean voteOpen = view.exitVote() != null;
            renderer.draw(voteOpen ? -1 : x, voteOpen ? -1 : y, view.freePlay() == null
                ? id -> actionStrip.choosingRiichi() && selectedTile != Tile.ABSENT ? selectedTile == id : selectedTile == id || preview.contains(id)
                : freePlay::selected);
            int toolbarLeft = toolbar();
            renderer.hud(toolbarLeft);
            renderer.renderStatuses(width, height);
            if (!renderer.controller.immersive()) {
                if (view.game() != null) {
                    boolean canPickUpDice = view.game().actions().stream().anyMatch(a -> a.name().equals("pick_up_dice"));
                    renderer.dice.renderOverlay(x, y, canPickUpDice);
                } else if (view.freePlay() != null) {
                    var fp = view.freePlay();
                    boolean canPickUpDice = !fp.diceHeld() && fp.builtSides() == (1 << fp.seatCount()) - 1;
                    renderer.dice.renderOverlay(x, y, canPickUpDice);
                }
            }
        } else panel(0, 0, width, height);
        if (view == null) return;
        String variant = I18n.format("variant.mchjong." + view.variant());
        if (view.game() != null && !view.game().calculations().isEmpty()) {
            int calcY = renderer.live() ? (renderer.controller.immersive() ? height - 21 : 83) : 9;
            button(12, calcY, 100, I18n.format("calculator.mchjong.open"), Style.PRIMARY, this::openCalculator);
            waitHints.draw(view, view.waits(), gameVariant(), 12 + 100 + 24, calcY,
                renderer.controller.settings.animations && renderer.animator.dealing(Minecraft.getSystemTime()), x, y);
        } else if (view.game() != null && !view.waits().isEmpty()) {
            int hintY = renderer.live() ? (renderer.controller.immersive() ? height - 21 : 83) : 9;
            waitHints.draw(view, view.waits(), gameVariant(), 32, hintY,
                renderer.controller.settings.animations && renderer.animator.dealing(Minecraft.getSystemTime()), x, y);
        } else if (!renderer.live()) fontRenderer.drawStringWithShadow(variant, 13, 13, GOLD);
        if (view.freePlay() != null) {
            freePlay.draw(view);
            automation.draw(view, freePlay.actionTop());
        } else game(view.game());
        if (view.exitVote() != null) {
            targets.clear();
            exitPanel.drawVote(view);
        }
        if (exitPanel.confirming()) {
            targets.clear();
            exitPanel.drawConfirm();
        }
        drawFocusRing();
        if (drag != null && moved) {
            tile(drag.tile(), x - 9, y - 14, 19, gameVariant());
        } else if (fpDrag != null && fpMoved) {
            var fpVariant = VariantDefinitions.freePlayProfile(view.freePlay().profileId()).orElseThrow().variant();
            tile(fpDrag.tile(), x - 9, y - 14, 19, fpVariant);
        } else if (tooltip != null) drawHoveringText(fontRenderer.listFormattedStringToWidth(tooltip, width / 2), x, y);
        else if (acceptsKeys() && targets.stream().noneMatch(t -> t.contains(x, y))) {
            if (view.freePlay() != null && !renderer.controller.immersive() && freePlay.handVisible()) {
                var fp = view.freePlay();
                var hitFp = renderer.controller.pickPiece(renderer.board(), p -> freePlay.isPickable(fp, p), x, y, width, height);
                if (hitFp != null) {
                    String tip = freePlay.pieceTooltip(fp, hitFp);
                    if (tip != null) drawHoveringText(tip, x, y);
                }
            } else if (renderer.hovered() >= 0 && (view.freePlay() == null || freePlay.handVisible())) {
                drawHoveringText(tileLabel(renderer.hovered()), x, y);
            }
        }
    }

    private void drawFocusRing() {
        if (exitPanel.confirming() || (lobby != null && lobby.menuOpen())) return;
        if (focusedTarget >= 0 && focusedTarget < targets.size()) {
            var t = targets.get(focusedTarget);
            if (t.focusable()) outline(t.x() - 1, t.y() - 1, t.w() + 2, t.h() + 2, GOLD);
        }
    }

    int mouseXPosition() { return mouseX; }
    int mouseYPosition() { return mouseY; }

    boolean isFreePlayPickable(top.skyeyefast.mchjong.engine.FreePlayView fp, TableAnimator.Sample sample) {
        return freePlay.isPickable(fp, sample);
    }

    void toggleAutoSort() {
        if (view == null || view.viewer() < 0) return;
        if (view.freePlay() != null) {
            freePlayOrder.toggleAutoSort(view.freePlay(), view.incarnation());
            refreshBoard();
            renderer.animator.notifyReorder(renderer.board(), Minecraft.getSystemTime());
            return;
        }
        if (view.scored() == null) return;
        var seat = view.scored().seats().get(view.viewer());
        chineseOrder.toggleAutoSort(seat.hand(), seat.drawn(), view.incarnation(), view.scored().handNumber());
        refreshBoard();
        renderer.animator.notifyReorder(renderer.board(), Minecraft.getSystemTime());
    }

    void hint(String text) { tooltip = text; }

    boolean hovering(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    int selectedTile() { return selectedTile; }
    void clearSelection() { selectedTile = Tile.ABSENT; lastClick = Tile.ABSENT; preview = List.of(); }
    void setPreview(List<Integer> tiles) {
        if (!preview.equals(tiles)) {
            preview = List.copyOf(tiles);
            renderer.invalidate();
        }
    }
    void requestExit() { if (view != null) exitPanel.request(view); }

    boolean acceptsKeys() {
        return renderer.live() && archive == null && calculator == null && !exitPanel.confirming()
            && view != null && view.exitVote() == null && !view.paused() && !view.settlement()
            && (view.freePlay() == null || !freePlay.modal());
    }

    boolean acceptsViewKey() {
        return acceptsKeys() || renderer.live() && archive == null && calculator == null
            && !exitPanel.confirming() && view != null && view.exitVote() == null && view.settlement();
    }

    boolean showingPointChanges() {
        return view != null && view.settlement() && !view.standings() && results.pointsVisible();
    }

    private void exitButton() {
        button(width - 86, 9, 74, I18n.format("ui.mchjong.exit"), Style.TILE, this::requestExit);
    }

    private void game(TableView.Game game) {
        if (view.settlement()) return;
        var hand = game.seats().get(view.viewer()).hand();
        boolean immersive = renderer.controller.immersive();
        int leftClearance = immersive ? automation.immersiveRight(view) : 0;
        var bounds = actionStrip.draw(view, game, automation.occupiedWidth(view), leftClearance);
        if (immersive) {
            TableTurnClock.drawImmersive(this, game.clock(), bounds.left(), bounds.top(), bounds.bottom(), leftClearance);
        } else {
            TableTurnClock.draw(this, game.clock(), width - 10, bounds.top() - 4);
        }
        if (immersive && game.handling() != null && game.handling().diceOne() > 0 && hand.size() < 13
                && game.indicators().isEmpty() && game.focus() < 0) {
            var dice = game.handling();
            int x = 13;
            for (int value : new int[] { dice.diceOne(), dice.diceTwo(), dice.diceThree() }) {
                if (value == 0) continue;
                die(value, x, bounds.top() + 2);
                x += 16;
            }
        }
        automation.draw(view, bounds.top());
    }

    static void die(int value, int x, int y) {
        GlStateManager.color(1, 1, 1, 1);
        Minecraft.getMinecraft().getTextureManager().bindTexture(new ResourceLocation("mchjong:textures/item/dice_" + value + ".png"));
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, 14, 14, 14, 14);
    }

    private void actions(TableView.Game game, int y) {
        if (view.exitVote() != null) return;
        for (var control : view.controls()) {
            if (control.name().equals("return_to_lobby")) {
                int span = view.settlement() && renderer.live() ? results.actionWidth() : 130;
                button(view.settlement() && renderer.live() ? width - 16 - span : width / 2 - 65, y, span,
                    I18n.format("action.mchjong.return_to_lobby"), Style.PRIMARY,
                    () -> choose(ROOM, view.roomDecision(), control.index()));
                return;
            }
        }
        if (view.settlement()) {
            var timing = view.settlementTiming();
            if (view.standings() && !view.variant().equals("riichi") && timing == null) return;
            int span = renderer.live() ? results.actionWidth() : 100;
            int bx = renderer.live() ? width - 16 - span : width / 2 - 50;
            boolean skipped = timing != null && view.viewer() >= 0 && (timing.skipped() & (1 << view.viewer())) != 0;
            if (skipped) {
                button(bx, y, span, I18n.format("ui.mchjong.confirmed"), Style.DISABLED, () -> {});
            } else if (timing != null && timing.stage() == top.skyeyefast.mchjong.engine.SettlementTiming.Stage.PRESENTATION) {
                button(bx, y, span, I18n.format("action.mchjong.skip_settlement"), Style.PRIMARY,
                    () -> choose(NEXT, view.matchDecision(), 1));
            } else if (timing != null) {
                String key = timing.standings() ? "ui.mchjong.lobby"
                    : view.finished() ? "ui.mchjong.final_scores" : "ui.mchjong.next_hand";
                button(bx, y, span, I18n.format(key, (timing.ticks() + 19) / 20),
                    Style.PRIMARY, () -> choose(NEXT, view.matchDecision(), 0));
            } else {
                button(bx, y, span,
                    I18n.format(renderer.live() && !view.standings() ? "action.mchjong.skip_settlement" : "action.mchjong.next"),
                    Style.PRIMARY, () -> choose(NEXT, view.matchDecision(), 0));
            }
        }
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
            && !"TURN".equals(game.phase()) && game.robKongFocus()) {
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
        var variant = view.freePlay() == null ? gameVariant()
            : VariantDefinitions.freePlayProfile(view.freePlay().profileId()).orElseThrow().variant();
        return TileFaces.tileLabel(id, renderer.controller.settings.notation, faces(variant).id());
    }

    String name(int seat) {
        var member = view.members().get(seat);
        if (member.externalBotId() != null) return view.botName(member);
        if (member.maid() && member.name() != null && I18n.hasKey(member.name())) return I18n.format(member.name());
        return member.bot() ? I18n.format("legacy.mchjong.bot", seat + 1) : member.name();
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

    void button(int x, int y, int w, String text, Style style, Runnable click) {
        boolean hover = target(x, style == Style.SELECTED ? y - 2 : y, w, 19, click);
        MahjongUi.button(x, y, w, 19, text, style, hover);
    }

    void arrow(int x, int y, int w, Icon icon, Runnable click) {
        iconButton(x, y, w, 19, icon, Style.TILE, target(x, y, w, 19, click));
    }

    boolean target(int x, int y, int w, int h, Runnable click) {
        Target target = new Target(x, y, w, h, click, true, true);
        targets.add(target);
        return target.contains(mouseX, mouseY);
    }

    boolean backdropTarget(int x, int y, int w, int h, Runnable click) {
        Target target = new Target(x, y, w, h, click, false, false);
        targets.add(target);
        return target.contains(mouseX, mouseY);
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

    void clearTargets() {
        targets.clear();
        focusedTarget = -1;
    }

    void refreshBoard() {
        List<Integer> customHand = null;
        if (view.scored() != null && view.viewer() >= 0 && view.viewer() < view.scored().seats().size()) {
            var self = view.scored().seats().get(view.viewer());
            customHand = chineseOrder.apply(self.hand(), self.drawn(), view.incarnation(), view.scored().handNumber());
        }
        renderer.update(view, view.freePlay() == null ? List.of()
            : freePlay.ordered(view.freePlay().seats().get(view.viewer())), customHand);
    }

    private void toggleView() {
        freePlay.clearFlip();
        drag = null;
        fpDrag = null;
        focusedTarget = -1;
        renderer.controller.toggle();
        targets.clear();
    }

    boolean canPay() {
        return view != null && view.drawers() != null && view.viewer() >= 0
            && view.exitVote() == null && !view.finished() && !view.paused() && view.dealWaitTicks() == 0;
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

    int toolbar() {
        boolean immersive = renderer.controller.immersive();
        int y = view.settlement() ? 16 : immersive ? renderer.top() + 4 : 8;
        int right = width - (view.settlement() ? 16 : immersive ? renderer.margin() + 4 : 8);
        if (!view.settlement()) advice.draw(right, y + 22);
        boolean canExit = view.exitVote() == null && !view.finished();
        boolean showDrawer = !view.settlement() && canPay();
        // Reserve the framed status area before fitting translated toolbar labels.
        int available = right - (view.settlement() ? 130 : immersive ? renderer.margin() + 112 : 120);
        int controls = 2 + (canExit ? 1 : 0) + (showDrawer ? 1 : 0);
        int maxWidth = Math.max(30, (available - (controls - 1) * 4) / controls);
        if (canExit) {
            String end = I18n.format("ui.mchjong.exit");
            int span = Math.min(maxWidth, fontRenderer.getStringWidth(end) + 14);
            button(right - span, y, span, end, Style.TILE, this::requestExit);
            right -= span + 4;
        }
        if (showDrawer) {
            String label = drawerLabel();
            int w = Math.min(maxWidth, fontRenderer.getStringWidth(label) + 14);
            button(right - w, y, w, label, Style.TILE, this::openDrawer);
            right -= w + 4;
        }
        String settings = I18n.format("settings.mchjong.scopes");
        int settingsWidth = Math.min(maxWidth, fontRenderer.getStringWidth(settings) + 14);
        button(right - settingsWidth, y, settingsWidth, settings, Style.TILE, this::openSettings);
        right -= settingsWidth + 4;
        String mode = I18n.format(immersive ? "ui.mchjong.view_seated" : "ui.mchjong.view_immersive");
        int span = Math.min(maxWidth, fontRenderer.getStringWidth(mode) + 14);
        button(right - span, y, span, mode, Style.TILE, this::toggleView);
        if (TableKeys.VIEW.getKeyCode() != 0 && hovering(right - span, y, span, 19)) {
            hint(mode + "\n" + I18n.format("ui.mchjong.shortcut", TableKeys.VIEW.getDisplayName()));
        }
        return right - span;
    }

    void openSettings() {
        renderer.controller.release();
        preview = List.of();
        archive(new PersonalSettings(this));
    }

    void choose(TableNetwork.Kind kind, long token, int index) {
        TableNetwork.choose(inventorySlots.windowId, view.incarnation(), kind, token, index);
    }

    @Override protected void keyTyped(char character, int key) throws IOException {
        if (calculator != null) {
            calculator.keyTyped(character, key);
            return;
        }
        if (archive != null) {
            archive.type(character, key);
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
        if (key == Keyboard.KEY_ESCAPE && actionStrip.choosingRiichi()) {
            actionStrip.cancelRiichi();
            clearSelection();
            renderer.invalidate();
            return;
        }
        if (key == Keyboard.KEY_ESCAPE && view != null && view.settlement() && results.closeTable()) return;
        if (key == Keyboard.KEY_ESCAPE && advice.clear()) return;
        if (key == Keyboard.KEY_TAB && !targets.isEmpty()) {
            cycleFocus(isShiftKeyDown() ? -1 : 1);
            return;
        }
        if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER || key == Keyboard.KEY_SPACE)
                && focusedTarget >= 0 && focusedTarget < targets.size() && targets.get(focusedTarget).focusable()) {
            var target = targets.get(focusedTarget);
            focusedTarget = -1;
            if (target.sound()) MahjongUi.playClick();
            target.click().run();
            return;
        }
        if (shortcut(key)) return;
        renderer.invalidate();
        if (view != null && view.exitVote() == null && !view.paused() && !view.settlement()) {
            if (view.freePlay() != null && freePlay.keyTyped(view.freePlay(), key)) return;
            if (view.game() != null && playKey(view.game(), key)) return;
        }
        // Only ESC closes the table screen; the inventory key must not accidentally leave a match.
        if (key == Keyboard.KEY_ESCAPE) mc.player.closeScreen();
    }

    private void cycleFocus(int dir) {
        var indices = new ArrayList<Integer>();
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i).focusable()) indices.add(i);
        }
        if (indices.isEmpty()) { focusedTarget = -1; return; }
        int current = indices.indexOf(focusedTarget);
        focusedTarget = current < 0 ? (dir > 0 ? indices.getFirst() : indices.getLast())
            : indices.get(Math.floorMod(current + dir, indices.size()));
        selectedTile = Tile.ABSENT;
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
        if (key == Keyboard.KEY_ESCAPE && selectedTile != Tile.ABSENT) {
            selectedTile = Tile.ABSENT;
            return true;
        }
        boolean voiding = "sichuan".equals(view.variant()) && "VOIDING".equals(game.phase());
        String actionName = actionStrip.choosingRiichi() ? "riichi" : "discard";
        if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) {
            var legal = game.seats().get(view.viewer()).hand().stream()
                .filter(id -> id >= 0 && (voiding ? ActionStrip.voidAction(game, id) >= 0
                    : tileAction(game, actionName, id) >= 0)).toList();
            if (legal.isEmpty()) return false;
            selectedTile = cycle(legal, selectedTile, key);
            renderer.invalidate();
            return true;
        }
        if (voiding) return false;
        int index = -1;
        if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) && selectedTile != Tile.ABSENT) {
            index = tileAction(game, actionName, selectedTile);
        }
        if (index < 0) return false;
        selectedTile = Tile.ABSENT;
        preview = List.of();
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
        if (archive instanceof ManualPage manual && delta != 0) manual.scroll(delta);
        if (archive instanceof TableHelpPage help && delta != 0) help.scroll(delta);
        if (archive instanceof PersonalSettings settings && delta != 0) settings.scroll(delta);
        if (calculator == null && archive instanceof ReplayScreen replay && delta != 0) replay.scroll(delta);
        if (archive == null && calculator == null && view != null && view.settlement() && delta != 0) results.scroll(delta);
        if (acceptsKeys() && delta != 0) renderer.controller.scroll(Integer.signum(delta), isShiftKeyDown());
        if (lobby != null && archive == null && delta != 0) lobby.scroll(Mouse.getEventX() * width / mc.displayWidth,
            height - Mouse.getEventY() * height / mc.displayHeight - 1, -Integer.signum(delta));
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
        if (button != 0 && shortcut(button - 100)) return;
        if (button == 1 && actionStrip.choosingRiichi()) {
            actionStrip.cancelRiichi();
            clearSelection();
            renderer.invalidate();
            return;
        }
        if (button == 1 && acceptsKeys()) renderer.controller.press(x, y);
        if (button != 0) return;
        renderer.invalidate();
        if (lobby != null) lobby.focus(x, y);
        focusedTarget = -1;
        int previous = selectedTile;
        selectedTile = Tile.ABSENT;
        for (var target : targets) {
            if (target.contains(x, y)) {
                if (target.sound()) MahjongUi.playClick();
                if (lobby != null) targets.clear();
                target.click().run();
                return;
            }
        }
        if (!acceptsKeys() || shortcut(button - 100)) return;
        if (!renderer.controller.immersive() && renderer.dice.hit(x, y)) {
            if (view.game() != null) {
                for (int i = 0; i < view.game().actions().size(); i++) {
                    if (view.game().actions().get(i).name().equals("pick_up_dice")) {
                        choose(PLAY, view.game().decision(), i);
                        return;
                    }
                }
            } else if (view.freePlay() != null) {
                var fp = view.freePlay();
                if (!fp.diceHeld() && fp.builtSides() == (1 << fp.seatCount()) - 1) {
                    TableNetwork.choose(inventorySlots.windowId, view.incarnation(), FREE_PLAY, fp.sequence(),
                        top.skyeyefast.mchjong.engine.FreePlayAction.Type.PICK_UP_DICE.ordinal(), List.of());
                    return;
                }
            }
        }
        if (view.freePlay() != null && !freePlay.modal()) {
            var fp = view.freePlay();
            if (renderer.controller.immersive()) {
                int pickedTile = renderer.pick(x, y);
                if (pickedTile >= 0) {
                    int idx = freePlay.handIndexOfTile(pickedTile);
                    if (idx >= 0) {
                        fpDrag = new FreePlayDrag(idx, pickedTile, x, y, fp.sequence());
                        fpMoved = false;
                        return;
                    }
                }
                if (freePlay.selectedIndices().size() == 1) {
                    int meldIdx = renderer.pickImmersiveMeld(x, y);
                    var melds = fp.seats().get(fp.viewerSeat()).melds();
                    if (meldIdx >= 0 && meldIdx < melds.size() && melds.get(meldIdx).tiles().size() < 4) {
                        freePlay.sendAddToMeld(meldIdx);
                        return;
                    }
                }
            } else {
                var hit = renderer.controller.pickPiece(renderer.board(), p -> freePlay.isPickable(fp, p), x, y, width, height);
                if (hit != null) {
                    if (freePlay.flipMode() && hit.area() == ChineseTableScene.Area.WALL) {
                        freePlay.sendFlip(hit.index());
                        return;
                    }
                    if (hit.area() == ChineseTableScene.Area.HAND && hit.seat() == fp.viewerSeat()) {
                        fpDrag = new FreePlayDrag(hit.index(), hit.tile(), x, y, fp.sequence());
                        fpMoved = false;
                        return;
                    }
                    if (hit.area() == ChineseTableScene.Area.WALL) {
                        if (!fp.opened()) {
                            int side = top.skyeyefast.mchjong.engine.FreePlayWallLayout.sideOfSlot(fp.seatCount(), fp.wall().size(), hit.index());
                            int stack = top.skyeyefast.mchjong.engine.FreePlayWallLayout.stackOfSlot(fp.seatCount(), fp.wall().size(), hit.index());
                            freePlay.sendOpenWall(side, stack);
                        } else if (hit.index() == fp.headSlot()) freePlay.sendDraw();
                        else if (hit.index() == fp.tailSlot()) freePlay.sendDrawTail();
                        return;
                    }
                    if (hit.area() == ChineseTableScene.Area.RIVER && hit.seat() != fp.viewerSeat()
                        && hit.index() == fp.lastDiscard()) {
                        freePlay.sendTakeDiscard(fp.lastDiscard());
                        return;
                    }
                    if (hit.area() == ChineseTableScene.Area.MELD && hit.seat() == fp.viewerSeat()
                        && freePlay.selectedIndices().size() == 1) {
                        freePlay.sendAddToMeld(hit.index() / 4);
                        return;
                    }
                }
            }
        }
        if (!renderer.controller.immersive() && renderer.handlingDrag.available()) {
            var board = renderer.board();
            var hitPiece = renderer.controller.pickPiece(board, renderer.handlingDrag::isSource, x, y, width, height);
            boolean matched = hitPiece != null;
            if (!matched && renderer.tileBag() && (renderer.handlingDrag.type().equals("take_packet")
                    || renderer.handlingDrag.type().equals("draw"))) {
                double bh = renderer.currentBagHeight();
                var bag = new net.minecraft.util.math.AxisAlignedBB(
                    -RiichiTableScene.BAG_HALF, TableGeometry.FELT_Y, -RiichiTableScene.BAG_HALF,
                    RiichiTableScene.BAG_HALF, TableGeometry.FELT_Y + bh, RiichiTableScene.BAG_HALF);
                matched = renderer.controller.hitsBox(bag, x, y, width, height);
            }
            if (!matched) {
                var hitWall = renderer.controller.pickPiece(board, p -> p.area() == ChineseTableScene.Area.WALL, x, y, width, height);
                if (hitWall != null && board.pieces.stream().anyMatch(p -> renderer.handlingDrag.isSource(p)
                        && p.position().squareDistanceTo(hitWall.position()) < 0.03)) {
                    matched = true;
                }
            }
            if (matched) {
                var felt = renderer.controller.tablePoint(x, y, width, height);
                if (felt != null) {
                    renderer.handlingDrag.begin(felt);
                    renderer.invalidate();
                    return;
                }
            }
        }
        int id = renderer.pick(x, y);
        if (id < 0) {
            if (!renderer.controller.immersive() && canPay()) {
                int side = renderer.controller.pickDrawer(x, y, width, height);
                if (side >= 0) {
                    renderer.controller.release();
                    choose(OPEN_DRAWER, view.roomDecision(), side);
                    return;
                }
            }
            if (acceptsKeys()) {
                TablePointDisplay.hold(renderer.controller.pos);
                renderer.invalidate();
            }
            return;
        }
        if (actionStrip.choosingRiichi() && view.game() != null) {
            for (int i = 0; i < view.game().actions().size(); i++) {
                var action = view.game().actions().get(i);
                if (action.name().equals("riichi") && action.tiles().contains(id)) {
                    clearSelection();
                    actionStrip.submit(view, i);
                    return;
                }
            }
            return;
        }
        if ("sichuan".equals(view.variant()) && view.game() != null && "VOIDING".equals(view.game().phase())) {
            if (ActionStrip.voidAction(view.game(), id) >= 0) {
                selectedTile = id;
                renderer.invalidate();
            }
            return;
        }
        if (view.freePlay() != null) freePlay.pick(id);
        else if (canHandDrag(id)) {
            drag = new HandDrag(id, x, y, previous, view.game().decision());
            if (canReorder()) selectedTile = id;
            moved = false;
        } else discardClick(id, previous, false);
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
        if (view == null || view.freePlay() == null || view.freePlay().sequence() != start.sequence()
            || view.exitVote() != null || view.paused()) return;
        if (!dragged) {
            long now = Minecraft.getSystemTime();
            if (fpLastClick == start.index() && now - fpLastClickAt <= 450) {
                fpLastClick = -1;
                freePlay.sendDiscard(start.index(), false);
            } else {
                fpLastClick = start.index();
                fpLastClickAt = now;
                freePlay.toggleHandIndex(start.index());
            }
            return;
        }
        if (y <= start.y() - (renderer.controller.immersive() ? 96 * renderer.scale() : 48)) {
            freePlay.sendDiscard(start.index(), false);
            return;
        }
        if (!freePlayOrder.autoSort()) {
            int targetIdx = -1;
            int targetTile = -1;
            if (renderer.controller.immersive()) {
                targetTile = renderer.pick(x, y);
                targetIdx = freePlay.handIndexOfTile(targetTile);
            } else {
                var hit = renderer.controller.pickPiece(renderer.board(),
                    p -> p.area() == ChineseTableScene.Area.HAND && p.seat() == view.freePlay().viewerSeat(),
                    x, y, width, height);
                if (hit != null) { targetIdx = hit.index(); targetTile = hit.tile(); }
            }
            if (targetIdx >= 0 && targetIdx != start.index()) {
                double center = targetTile >= 0 ? renderer.handCenter(targetTile) : width / 2.0;
                if (freePlayOrder.move(start.index(), targetIdx, x > center)) {
                    refreshBoard();
                    renderer.animator.notifyReorder(renderer.board(), Minecraft.getSystemTime());
                }
            }
        }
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
            refreshBoard();
            renderer.animator.notifyReorder(renderer.board(), Minecraft.getSystemTime());
        }
    }

    @Override protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (calculator != null) {
            calculator.mouseDrag(x, y, button);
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
        if (button == 1 && acceptsKeys()) renderer.controller.drag(x, y, isShiftKeyDown());
    }

    @Override protected void mouseReleased(int x, int y, int button) {
        if (calculator != null) {
            calculator.mouseRelease(x, y, button);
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
            var felt = renderer.controller.tablePoint(x, y, width, height);
            int action = renderer.handlingDrag.release(felt);
            renderer.invalidate();
            if (action >= 0 && view != null && view.game() != null) choose(PLAY, view.game().decision(), action);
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
        if (button == 1 && renderer.controller.releaseDrag()) {
            selectedTile = Tile.ABSENT;
            renderer.invalidate();
        }
        super.mouseReleased(x, y, button);
    }

    private record Target(int x, int y, int w, int h, Runnable click, boolean focusable, boolean sound) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
}
