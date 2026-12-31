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
    final AdvicePanel advice = new AdvicePanel(this);
    final TableAudio audio = new TableAudio();
    private CalculatorScreen calculator;
    private ReplayPage archive;
    private final FreePlayPanel freePlay = new FreePlayPanel(this);
    private final TableResults results = new TableResults(this);
    private final TableAutomation automation = new TableAutomation(this);
    private final WaitHintsPanel waitHints = new WaitHintsPanel(this);
    final ChineseHandOrder chineseOrder = new ChineseHandOrder();
    private String choosingAction;
    private record HandDrag(int tile, int x, int y, int previous, long decision) {}
    private HandDrag drag;
    private boolean moved;
    private String tooltip;
    private final DrawerPanel payments = new DrawerPanel(this);
    boolean showPayments;
    private int actionPage;
    private int selectedTile = Tile.ABSENT;
    private RoomLobby lobby;
    private int mouseX;
    private int mouseY;
    final TableRenderer renderer;
    private List<Integer> preview = List.of();
    private int lastClick = Tile.ABSENT;
    private long lastClickAt;

    TableScreen(TableContainer container) {
        this(container, false);
    }

    TableScreen(TableContainer container, boolean openDrawers) {
        super(container);
        renderer = new TableRenderer(this, container.table().getPos());
        showPayments = openDrawers;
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
                if (screen.view == null || screen.view.game() == null || update.game() == null
                        || screen.view.game().decision() != update.game().decision()
                        || !screen.view.incarnation().equals(update.incarnation())) {
                    screen.actionPage = 0;
                    screen.selectedTile = Tile.ABSENT;
                    screen.lastClick = Tile.ABSENT;
                    screen.preview = List.of();
                    screen.drag = null;
                    screen.choosingAction = null;
                }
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
                            || update.settlement() != screen.view.settlement() || update.vote() != 0) screen.archive(null);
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
        var profile = VariantDefinitions.freePlayProfile(table.profileId()).orElseThrow();
        return new CalculatorDraft(HandCalculators.get(profile.variant()).orElseThrow(),
            FreePlayCalculator.rules(profile, table.tileSet()));
    }

    // Keep the server container open while editing a local copy of the hand.
    void openCalculator() {
        selectedTile = Tile.ABSENT;
        calculator = new CalculatorScreen(this, view.settlement()
            ? view.game().calculations().stream().map(LiveHand::input).toList() : List.of());
        calculator.setWorldAndResolution(mc, width, height);
        targets.clear();
    }

    void closeCalculator() { calculator = null; }

    boolean acceptsReplay(int window) {
        return inventorySlots.windowId == window && lobby != null && calculator == null
            && !preferencesOpen();
    }

    private boolean preferencesOpen() {
        return archive instanceof PersonalSettings || archive instanceof ManualPage || archive instanceof PresetsPage;
    }

    ReplayPage archive() { return archive; }

    void archive(ReplayPage page) {
        drag = null;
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
        if (renderer.live()) renderer.controller.sync();
        if (calculator != null) calculator.updateScreen();
        if (archive != null && calculator == null) archive.updateScreen();
    }

    @Override public void onGuiClosed() {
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
            showPayments = false;
            lobby.draw(x, y);
            return;
        }
        if (!canPay()) showPayments = false;
        if (showPayments) {
            panel(0, 0, width, height);
            payments.draw(view, () -> showPayments = false);
            return;
        }
        if (renderer.live() && view.settlement()) {
            renderer.draw(-1, -1, _ -> false);
            var game = view.game();
            results.draw(view, game);
            actions(game, height - 36);
            if (tooltip != null) drawHoveringText(fontRenderer.listFormattedStringToWidth(tooltip, width / 2), x, y);
            return;
        }
        if (renderer.live()) {
            renderer.draw(x, y, view.freePlay() == null ? id -> selectedTile == id || preview.contains(id) : freePlay::selected);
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
            if (view.vote() != 0) actions(null, height - 32);
        } else game(view.game());
        if (drag != null && moved) tile(drag.tile(), x - 9, y - 14, 19, MahjongVariant.RIICHI);
        else if (tooltip != null) drawHoveringText(fontRenderer.listFormattedStringToWidth(tooltip, width / 2), x, y);
        else if (acceptsKeys() && renderer.hovered() >= 0
                && (view.freePlay() == null || freePlay.handVisible()) && targets.stream().noneMatch(t -> t.contains(x, y)))
            drawHoveringText(tileLabel(renderer.hovered()), x, y);
    }

    int mouseXPosition() { return mouseX; }
    int mouseYPosition() { return mouseY; }

    void toggleChineseAutoSort() {
        if (view == null || view.scored() == null || view.viewer() < 0) return;
        var seat = view.scored().seats().get(view.viewer());
        chineseOrder.toggleAutoSort(seat.hand(), seat.drawn(), view.incarnation(), view.scored().handNumber());
        refreshBoard();
        renderer.animator.notifyReorder(renderer.board(), Minecraft.getSystemTime());
    }

    void hint(String text) { tooltip = text; }

    boolean hovering(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    boolean acceptsKeys() {
        return renderer.live() && !showPayments && archive == null && calculator == null && view != null
            && view.vote() == 0 && !view.paused() && !view.settlement() && (view.freePlay() == null || !freePlay.modal());
    }

    boolean acceptsViewKey() {
        return acceptsKeys() || renderer.live() && !showPayments && archive == null && calculator == null
            && view != null && view.vote() == 0 && view.settlement();
    }

    boolean showingPointChanges() {
        return view != null && view.settlement() && !view.standings() && results.pointsVisible();
    }

    private void exitButton() {
        button(width - 86, 9, 74, I18n.format("ui.mchjong.exit"), Style.TILE,
            () -> choose(EXIT, view.roomDecision(), 0));
    }

    private void game(TableView.Game game) {
        if (view.settlement()) {
            if (!view.finished() && view.vote() == 0) exitButton();
            results.draw(view, game);
            actions(game, height - 31);
            return;
        }
        var hand = game.seats().get(view.viewer()).hand();
        int actionY = renderer.controller.immersive() ? renderer.top() + (int) (570 * renderer.scale()) - 20 : height - 29;
        if (game.seconds() >= 0) centered(game.seconds() + "s", width - 52, actionY - 16, 64, GOLD);
        if (renderer.controller.immersive() && game.handling() != null && game.handling().diceOne() > 0 && hand.size() < 13
                && game.indicators().isEmpty() && game.focus() < 0) {
            var dice = game.handling();
            int x = 13;
            for (int value : new int[] { dice.diceOne(), dice.diceTwo(), dice.diceThree() }) {
                if (value == 0) continue;
                die(value, x, actionY + 2);
                x += 16;
            }
        }
        actions(game, actionY);
        automation.draw(view, actionY);
    }

    static void die(int value, int x, int y) {
        GlStateManager.color(1, 1, 1, 1);
        Minecraft.getMinecraft().getTextureManager().bindTexture(new ResourceLocation("mchjong:textures/item/dice_" + value + ".png"));
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, 14, 14, 14, 14);
    }

    private void actions(TableView.Game game, int y) {
        if (view.vote() != 0) {
            label("legacy.mchjong.vote", 14, y + 5, GOLD);
            button(width - 167, y, 75, I18n.format("ui.mchjong.exit_agree"), Style.PRIMARY, () -> choose(AGREE, view.vote(), 0));
            button(width - 88, y, 75, I18n.format("ui.mchjong.invite_decline"), Style.TILE, () -> choose(DECLINE, view.vote(), 0));
            return;
        }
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
                button(bx, y, span, I18n.format("action.mchjong.skip_settlement"), Style.PRIMARY, () -> {
                    results.showPoints();
                    choose(NEXT, view.matchDecision(), 1);
                });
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
            return;
        }
        var paged = new ArrayList<Integer>();
        var riichiIndices = new ArrayList<Integer>();
        var declareReadyIndices = new ArrayList<Integer>();
        int ronIndex = -1, passIndex = -1;
        for (int i = 0; i < game.actions().size(); i++) {
            String actionName = game.actions().get(i).name();
            if (actionName.equals("discard")) continue;
            if (actionName.equals("ron")) ronIndex = i;
            else if (actionName.equals("pass")) passIndex = i;
            else if (actionName.equals("riichi")) riichiIndices.add(i);
            else if (actionName.equals("declare_ready")) declareReadyIndices.add(i);
            else paged.add(i);
        }
        if ("riichi".equals(choosingAction) && riichiIndices.isEmpty()) choosingAction = null;
        if ("declare_ready".equals(choosingAction) && declareReadyIndices.isEmpty()) choosingAction = null;
        if (choosingAction != null) {
            var activeIndices = "riichi".equals(choosingAction) ? riichiIndices : declareReadyIndices;
            var highlightTiles = new ArrayList<Integer>();
            for (int i : activeIndices) highlightTiles.addAll(game.actions().get(i).tiles());
            if (!preview.equals(highlightTiles)) {
                preview = highlightTiles;
                renderer.invalidate();
            }
            button(68, y, 100, I18n.format("gui.cancel"), Style.TILE, () -> {
                choosingAction = null;
                preview = List.of();
                renderer.invalidate();
            });
            return;
        }
        boolean collapsedRiichi = riichiIndices.size() > 1;
        boolean collapsedReady = declareReadyIndices.size() > 1;
        if (!collapsedRiichi) paged.addAll(riichiIndices);
        if (!collapsedReady) paged.addAll(declareReadyIndices);
        int pinned = (ronIndex >= 0 ? 1 : 0) + (passIndex >= 0 ? 1 : 0)
            + (collapsedRiichi ? 1 : 0) + (collapsedReady ? 1 : 0);
        int totalSlots = Math.max(1, (width - 106) / 103);
        int perPage = Math.max(1, totalSlots - pinned);
        int pages = Math.max(1, Math.ceilDiv(paged.size(), perPage));
        if (actionPage >= pages) actionPage = 0;
        var choices = new ArrayList<Integer>(totalSlots);
        for (int i = actionPage * perPage; i < Math.min(paged.size(), (actionPage + 1) * perPage); i++)
            choices.add(paged.get(i));
        if (ronIndex >= 0) choices.add(ronIndex);
        if (passIndex >= 0) choices.add(passIndex);
        int x = 68;
        if (collapsedRiichi) {
            boolean advised = riichiIndices.stream().anyMatch(advice::recommends);
            button(x, y, 100, I18n.format("action.mchjong.riichi"), advised ? Style.PRIMARY : Style.TILE, () -> {
                choosingAction = "riichi";
                actionPage = 0;
                renderer.invalidate();
            });
            x += 103;
        }
        if (collapsedReady) {
            boolean advised = declareReadyIndices.stream().anyMatch(advice::recommends);
            button(x, y, 100, I18n.format("taiwan.mchjong.action.declare_ready"), advised ? Style.PRIMARY : Style.TILE, () -> {
                choosingAction = "declare_ready";
                actionPage = 0;
                renderer.invalidate();
            });
            x += 103;
        }
        var settings = renderer.controller.settings;
        var washizuRules = view.riichi() != null && view.riichi().rules().holeWall()
            ? view.riichi().rules() : null;
        List<Integer> highlighted = advice.tiles();
        for (int index : choices) {
            var action = game.actions().get(index);
            String title = actionLabel(game, action);
            boolean skipPreview = action.name().equals("added_kan") && renderer.controller.immersive() && width < 480;
            int icons = settings.actionTiles && !skipPreview ? Math.min(4, action.tiles().size()) * 10 : 0;
            button(x, y, 100, "", advice.recommends(index) ? Style.PRIMARY : Style.TILE, () -> choose(PLAY, game.decision(), index));
            centered(title, x + (100 - icons) / 2, y + 4, 94 - icons, INK);
            if (icons > 0) {
                if (washizuRules != null) {
                    int step = Math.min(10, icons / Math.max(1, action.tiles().size()));
                    int tx = x + 98 - icons;
                    for (int id : action.tiles()) {
                        TableHud.riichiTile(renderer.appearance(), id, tx, y + 1, step, 2, false,
                            id >= 0 && washizuRules.glassTile(id));
                        tx += step;
                    }
                } else {
                    line(action.tiles(), x + 98 - icons, y + 1, icons, 10, gameVariant());
                }
            }
            if (settings.highlightTiles && mouseX >= x && mouseX < x + 100 && mouseY >= y && mouseY < y + 19)
                highlighted = action.tiles();
            x += 103;
        }
        if (pages > 1) arrow(width - 39, y, 27, Icon.RIGHT, () -> actionPage = (actionPage + 1) % pages);
        if (!preview.equals(highlighted)) {
            preview = highlighted;
            renderer.invalidate();
        }
    }

    private String actionLabel(TableView.Game game, TableView.Action action) {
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
        boolean notation = renderer.controller.settings.notation;
        if (Tile.isFlower(id)) {
            int index = id - 136;
            if (notation) return (index + 1) + "q";
            var variant = view.freePlay() == null ? gameVariant()
                : VariantDefinitions.freePlayProfile(view.freePlay().profileId()).orElseThrow().variant();
            String flower = index < 4 ? List.of("spring", "summer", "autumn", "winter").get(index) : switch (faces(variant).id()) {
                case "mchjong:kanto" -> List.of("fortune", "prosperity", "longevity", "nobility").get(index - 4);
                case "mchjong:kansai" -> List.of("plum", "orchid", "bamboo", "chrysanthemum").get(index - 4);
                default -> List.of("plum", "orchid", "chrysanthemum", "bamboo").get(index - 4);
            };
            return I18n.format("flower.mchjong." + flower);
        }
        int kind = Tile.kind(id);
        if (notation) return Tile.red(id) ? "0" + "mps".charAt(kind / 9) : Tile.notation(kind);
        String label = I18n.format("tile.mchjong." + Tile.notation(kind));
        return Tile.red(id) ? I18n.format("tile.mchjong.red", label) : label;
    }

    String name(int seat) {
        var member = view.members().get(seat);
        if (member.externalBotId() != null) return view.botName(member);
        return member.bot() ? I18n.format("legacy.mchjong.bot", seat + 1) : member.name();
    }

    private static int discard(TableView.Game game, int id) {
        for (int index = 0; index < game.actions().size(); index++) {
            var action = game.actions().get(index);
            if (action.name().equals("discard") && action.tiles().contains(id)) return index;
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
        Target target = new Target(x, y, w, h, click);
        targets.add(target);
        return target.contains(mouseX, mouseY);
    }

    void clearTargets() { targets.clear(); }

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
        renderer.controller.toggle();
        targets.clear();
    }

    private boolean canPay() {
        return view != null && view.freePlay() == null && view.drawers() != null && view.viewer() >= 0
            && view.vote() == 0 && !view.finished() && !view.paused() && !view.settlement() && view.dealWaitTicks() == 0;
    }

    int toolbar() {
        boolean immersive = renderer.controller.immersive();
        int y = view.settlement() ? 16 : immersive ? renderer.top() + 4 : 8;
        int right = width - (view.settlement() ? 16 : immersive ? renderer.margin() + 4 : 8);
        if (!view.settlement()) advice.draw(right, y + 22);
        boolean canExit = view.vote() == 0 && !view.finished();
        // Reserve the framed status area before fitting translated toolbar labels.
        int available = right - (view.settlement() ? 130 : immersive ? renderer.margin() + 112 : 120);
        int controls = 2 + (canExit ? 1 : 0) + (canPay() ? 1 : 0);
        int maxWidth = Math.max(30, (available - (controls - 1) * 4) / controls);
        if (canExit) {
            String end = I18n.format("ui.mchjong.exit");
            int span = Math.min(maxWidth, fontRenderer.getStringWidth(end) + 14);
            button(right - span, y, span, end, Style.TILE, () -> choose(EXIT, view.roomDecision(), 0));
            right -= span + 4;
        }
        if (canPay()) {
            String label = I18n.format("legacy.mchjong.drawers");
            int w = Math.min(maxWidth, fontRenderer.getStringWidth(label) + 14);
            button(right - w, y, w, label, Style.TILE, () -> {
                renderer.controller.release();
                showPayments = true;
            });
            right -= w + 4;
        }
        String settings = I18n.format("settings.mchjong.scopes");
        int settingsWidth = Math.min(maxWidth, fontRenderer.getStringWidth(settings) + 14);
        button(right - settingsWidth, y, settingsWidth, settings, Style.TILE, this::openSettings);
        right -= settingsWidth + 4;
        String mode = I18n.format(immersive ? "ui.mchjong.view_seated" : "ui.mchjong.view_immersive");
        int span = Math.min(maxWidth, fontRenderer.getStringWidth(mode) + 14);
        button(right - span, y, span, mode, Style.TILE, this::toggleView);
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
        if (lobby != null && lobby.keyTyped(character, key)) return;
        if (showPayments) {
            if (key == Keyboard.KEY_ESCAPE) showPayments = false;
            return;
        }
        if (key == Keyboard.KEY_ESCAPE && choosingAction != null) {
            choosingAction = null;
            preview = List.of();
            renderer.invalidate();
            return;
        }
        if (key == Keyboard.KEY_ESCAPE && view != null && view.settlement() && results.closeTable()) return;
        if (key == Keyboard.KEY_ESCAPE && advice.clear()) return;
        if (shortcut(key)) return;
        renderer.invalidate();
        if (view != null && view.vote() == 0 && !view.paused() && !view.settlement()) {
            if (view.freePlay() != null && freePlay.keyTyped(view.freePlay(), key)) return;
            if (view.game() != null && playKey(view.game(), key)) return;
        }
        super.keyTyped(character, key);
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
                choose(PLAY, game.decision(), i);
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
        if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) {
            var legal = game.seats().get(view.viewer()).hand().stream().filter(id -> discard(game, id) >= 0).toList();
            if (legal.isEmpty()) return false;
            selectedTile = cycle(legal, selectedTile, key);
            return true;
        }
        int index = -1;
        if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) && selectedTile != Tile.ABSENT) {
            index = discard(game, selectedTile);
        }
        if (index < 0) return false;
        selectedTile = Tile.ABSENT;
        choose(PLAY, game.decision(), index);
        return true;
    }

    static int cycle(List<Integer> choices, int selected, int key) {
        int current = choices.indexOf(selected);
        if (key == Keyboard.KEY_RIGHT) return choices.get((current + 1) % choices.size());
        return choices.get(current <= 0 ? choices.size() - 1 : current - 1);
    }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int delta = Mouse.getEventDWheel();
        if (archive instanceof ManualPage manual && delta != 0) manual.scroll(delta);
        if (archive instanceof PersonalSettings settings && delta != 0) settings.scroll(delta);
        if (calculator == null && archive instanceof ReplayScreen replay && delta != 0) replay.scroll(delta);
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
        if (button == 1 && choosingAction != null) {
            choosingAction = null;
            preview = List.of();
            renderer.invalidate();
            return;
        }
        if (button == 1 && acceptsKeys()) renderer.controller.press(x, y);
        if (button != 0) return;
        renderer.invalidate();
        if (lobby != null) lobby.focus(x, y);
        int previous = selectedTile;
        selectedTile = Tile.ABSENT;
        for (var target : targets) {
            if (target.contains(x, y)) {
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
        if (!renderer.controller.immersive() && view.freePlay() != null && !freePlay.modal()) {
            var fp = view.freePlay();
            if (!fp.opened() && !fp.diceHeld() && !fp.dice().isEmpty() && fp.dice().getFirst() > 0) {
                var hitWall = renderer.controller.pickPiece(renderer.board(),
                    p -> p.area() == ChineseTableScene.Area.WALL, x, y, width, height);
                if (hitWall != null) {
                    int seats = fp.seatCount(), total = fp.wall().size();
                    for (int side = 0; side < seats; side++) {
                        int first = top.skyeyefast.mchjong.engine.FreePlayWallLayout.sideOffset(seats, total, side);
                        int stacks = top.skyeyefast.mchjong.engine.FreePlayWallLayout.stacks(seats, total, side);
                        if (hitWall.index() >= first && hitWall.index() < first + 2 * stacks) {
                            TableNetwork.choose(inventorySlots.windowId, view.incarnation(), FREE_PLAY, fp.sequence(),
                                top.skyeyefast.mchjong.engine.FreePlayAction.Type.OPEN_WALL.ordinal(),
                                List.of(side, (hitWall.index() - first) / 2));
                            return;
                        }
                    }
                }
            } else if (fp.opened() && fp.lastDiscard() >= 0) {
                var hitDiscard = renderer.controller.pickPiece(renderer.board(),
                    p -> p.area() == ChineseTableScene.Area.RIVER && p.tile() == fp.lastDiscard(), x, y, width, height);
                if (hitDiscard != null) {
                    TableNetwork.choose(inventorySlots.windowId, view.incarnation(), FREE_PLAY, fp.sequence(),
                        top.skyeyefast.mchjong.engine.FreePlayAction.Type.TAKE_DISCARD.ordinal(), List.of(fp.lastDiscard()));
                    return;
                }
            }
        }
        if (!renderer.controller.immersive() && renderer.handlingDrag.available()) {
            var hitPiece = renderer.controller.pickPiece(renderer.board(), renderer.handlingDrag::isSource, x, y, width, height);
            if (hitPiece != null) {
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
            if (!renderer.controller.immersive() && canPay()
                && renderer.controller.pickDrawer(x, y, width, height) >= 0) {
                renderer.controller.release();
                showPayments = true;
            } else if (acceptsKeys()) {
                TablePointDisplay.hold(renderer.controller.pos);
                renderer.invalidate();
            }
            return;
        }
        if (choosingAction != null && view.game() != null) {
            for (int i = 0; i < view.game().actions().size(); i++) {
                var action = view.game().actions().get(i);
                if (action.name().equals(choosingAction) && action.tiles().contains(id)) {
                    choosingAction = null;
                    preview = List.of();
                    choose(PLAY, view.game().decision(), i);
                    return;
                }
            }
            return;
        }
        if ("sichuan".equals(view.variant()) && view.game() != null && "VOIDING".equals(view.game().phase())) {
            var game = view.game();
            for (int i = 0; i < game.actions().size(); i++) {
                var action = game.actions().get(i);
                if (action.name().equals("void_suit")
                    && (action.tiles().contains(id) || !Tile.isFlower(id) && action.suit() == Tile.kind(id) / 9)) {
                    choose(PLAY, game.decision(), i);
                    return;
                }
            }
            return;
        }
        if (view.freePlay() != null) freePlay.pick(id);
        else if (canReorder()) {
            drag = new HandDrag(id, x, y, previous, view.game().decision());
            selectedTile = id;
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
            choose(PLAY, game.decision(), index);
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

    private boolean moved(int x, int y) {
        return Math.hypot(x - drag.x(), y - drag.y()) > 4 * (renderer.controller.immersive() ? renderer.scale() : 1);
    }

    private void releaseTile(int x, int y) {
        var start = drag;
        boolean dragged = moved || moved(x, y);
        drag = null;
        selectedTile = Tile.ABSENT;
        renderer.invalidate();
        if (!canReorder() || view.game() == null || view.game().decision() != start.decision()
                || targets.stream().anyMatch(t -> t.contains(x, y))) return;
        if (!dragged || y <= start.y() - (renderer.controller.immersive() ? 96 * renderer.scale() : 48)) {
            discardClick(start.tile(), start.previous(), dragged);
            return;
        }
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
        if (button == 1 && acceptsKeys()) renderer.controller.drag(x, y, isShiftKeyDown());
    }

    @Override protected void mouseReleased(int x, int y, int button) {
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

    private record Target(int x, int y, int w, int h, Runnable click) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
}
