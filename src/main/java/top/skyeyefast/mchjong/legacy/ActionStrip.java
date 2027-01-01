package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;
import static top.skyeyefast.mchjong.legacy.TableNetwork.Kind.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiAction;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.Tile;

/** Multi-row action button grid with variant filtering, Riichi toggle, meld previews, and submit guard. */
final class ActionStrip extends Gui {
    /** The buttons of one frame: the advice, the riichi choice, then the actions, on pages if there are too many calls. */
    private record Plan(boolean advice, List<Integer> riichi, List<Integer> choices, int pages, ActionGrid grid) {
        int count() { return (advice ? 1 : 0) + (riichi.isEmpty() ? 0 : 1) + choices.size() + (pages > 1 ? 1 : 0); }
    }

    private final TableScreen screen;
    final ActionDecision decision = new ActionDecision();
    private boolean choosingRiichi;
    private int callPage;
    private Plan plan;
    private Set<Integer> consumed = Set.of();

    ActionStrip(TableScreen screen) { this.screen = screen; }

    boolean receive(TableView next) {
        boolean changed = decision.receive(next);
        if (changed) {
            choosingRiichi = false;
            callPage = 0;
            consumed = Set.of();
        }
        return changed;
    }

    /** The hand tiles the focused button, or the one pointed at, would use. */
    Set<Integer> consumed() { return consumed; }

    boolean choosingRiichi() { return choosingRiichi; }

    void cancelRiichi() { choosingRiichi = false; }

    boolean busy(TableView view) {
        if (decision.pending()) return true;
        var renderer = screen.renderer;
        return view != null && renderer.controller.settings.animations
            && renderer.animator.dealing(Minecraft.getSystemTime());
    }

    boolean submit(TableView view, int index) {
        if (busy(view) || !decision.submit(view, index)) return false;
        choosingRiichi = false;
        screen.advice.clear();
        screen.choose(PLAY, view.game().decision(), index);
        return true;
    }

    static int voidAction(TableView.Game game, int tileId) {
        if (tileId < 0) return -1;
        for (int i = 0; i < game.actions().size(); i++) {
            var action = game.actions().get(i);
            // With Select First Discard, each tile is an action of its own.
            if (action.name().equals("void_suit") && action.tiles().contains(tileId)) return i;
        }
        return -1;
    }

    private static boolean isPhysical(String name) {
        return switch (name) {
            case "shuffle", "build_wall", "take_packet", "draw", "pick_up_dice" -> true;
            default -> false;
        };
    }

    private static boolean isWin(String name) {
        return switch (name) {
            case "ron", "tsumo", "win", "flower_win" -> true;
            default -> false;
        };
    }

    private static boolean hasGuide(String name) {
        return switch (name) {
            case "chi", "pon", "open_kan", "closed_kan", "added_kan", "riichi", "nuki", "ron", "tsumo",
                 "chow", "pung", "pong", "open_kong", "discard_kong", "melded_kong", "concealed_kong", "added_kong",
                 "win", "flower_win", "ready_discard" -> true;
            default -> false;
        };
    }

    private static boolean consumesHand(String name) {
        return switch (name) {
            case "chi", "pon", "open_kan", "closed_kan", "added_kan", "riichi", "nuki",
                 "chow", "pung", "pong", "open_kong", "discard_kong", "melded_kong", "concealed_kong", "added_kong",
                 "ready_discard" -> true;
            default -> false;
        };
    }

    private void elbow(int x, int y, int btnX, int btnY, int btnH, int color) {
        int endX = btnX - 4, endY = btnY + btnH / 2;
        int bendX = endX - 18;
        drawHorizontalLine(Math.min(x, bendX), Math.max(x, bendX), y, color);
        drawVerticalLine(bendX, Math.min(y, endY), Math.max(y, endY), color);
        drawHorizontalLine(bendX, endX, endY, color);
        drawRect(x - 2, y - 2, x + 2, y + 2, color);
    }

    private void drawGuide(TableView view, TableView.Game game, TableView.Action action,
                           int bx, int by, int btnH, boolean hovered) {
        var renderer = screen.renderer;
        var settings = renderer.controller.settings;
        boolean immersive = renderer.controller.immersive();
        boolean guide = settings.guideLines == TableSettings.GuideLines.ALWAYS
            || settings.guideLines == TableSettings.GuideLines.HOVER && hovered;
        if (guide && hasGuide(action.name())) {
            TableProjection.Point pt;
            if (immersive) {
                int tile = view.riichi() != null && view.riichi().focus() != null ? view.riichi().focus().tile()
                    : view.scored() != null && game.focus() >= 0 ? game.focus()
                    : action.tiles().isEmpty() ? Tile.ABSENT : action.tiles().getFirst();
                pt = renderer.screenPointOfTile(tile);
            } else {
                pt = renderer.projectFocusOrAction(view, game, action);
            }
            if (pt != null) elbow(Math.round(pt.x()), Math.round(pt.y()), bx, by, btnH,
                hovered ? 0xffffdc89 : 0xff8fbca9);
        }
        if (settings.highlightTiles && hovered && consumesHand(action.name())) {
            for (int tile : action.tiles()) {
                var own = immersive ? renderer.screenPointOfTile(tile) : renderer.projectHandTile(tile);
                if (own != null) elbow(Math.round(own.x()), Math.round(own.y()), bx, by, btnH, 0xffdfc98e);
            }
        }
    }

    /**
     * Decides which buttons there are and how they stand, before anything is placed around them. Seated, the grid only
     * gets its height from {@link #draw}.
     */
    ActionGrid layout(TableView view, int automationWidth, int leftClearance) {
        var renderer = screen.renderer;
        var game = view.game();
        boolean immersive = renderer.controller.immersive(), manual = game.handling() != null;
        var riichi = new ArrayList<Integer>();
        var choices = new ArrayList<Integer>();
        if ("sichuan".equals(view.variant()) && "VOIDING".equals(game.phase()) && screen.selectedTile() >= 0) {
            int index = voidAction(game, screen.selectedTile());
            if (index >= 0) choices.add(index);
        }
        for (int i = 0; i < game.actions().size(); i++) {
            var action = game.actions().get(i);
            String name = action.name();
            if (name.equals("discard") || name.equals("next") || name.equals("skip_settlement") || name.equals("settlement_done"))
                continue;
            if (name.equals("riichi")) {
                riichi.add(i);
                continue;
            }
            // Seated, these are done on the table itself.
            if (!immersive && manual && isPhysical(name) && !(view.riichi() != null && name.equals("pick_up_dice"))) continue;
            switch (view.variant()) {
                case "mcr" -> {
                    if (name.equals("replace_flower") || !manual && name.equals("draw")) continue;
                }
                case "zung_jung" -> {
                    if (!manual && name.equals("draw")) continue;
                }
                case "hong_kong" -> {
                    if (!manual && name.equals("draw") && game.actions().size() == 1) continue;
                }
                case "sichuan" -> {
                    if (!manual && name.equals("draw") || name.equals("void_suit") && !action.tiles().isEmpty()) continue;
                }
                default -> { }
            }
            choices.add(i);
        }
        if (riichi.isEmpty()) choosingRiichi = false;
        boolean advice = screen.advice.offered(), calls = washizuCalls(view);
        int ahead = (advice ? 1 : 0) + (riichi.isEmpty() ? 0 : 1), count = ahead + choices.size();
        int minButton = advice ? Minecraft.getMinecraft().fontRenderer.getStringWidth(I18n.format("ui.mchjong.bot_advice")) + 8 : 0;
        var grid = immersive ? ActionGrid.immersive(count, renderer, screen.width, leftClearance, minButton, calls)
            : ActionGrid.seated(count, screen.width, screen.height, automationWidth, calls);
        int pages = 1;
        int fixed = ahead + (int) choices.stream().map(i -> game.actions().get(i).name())
            .filter(name -> name.equals("ron") || name.equals("pass")).count();
        int rows = grid.callRowCount(immersive, fixed), slots = rows * grid.columns();
        if (calls && count > slots) {
            // Glass and opaque copies can generate many valid calls. Keep Ron and Pass on every page.
            var shown = new ArrayList<Integer>();
            var paged = new ArrayList<Integer>();
            int pass = -1;
            for (int index : choices) {
                String name = game.actions().get(index).name();
                if (name.equals("ron")) shown.add(index);
                else if (name.equals("pass")) pass = index;
                else paged.add(index);
            }
            int capacity = Math.max(1, slots - 1 - ahead - shown.size() - (pass >= 0 ? 1 : 0));
            pages = Math.max(1, Math.ceilDiv(paged.size(), capacity));
            callPage = Math.clamp(callPage, 0, pages - 1);
            shown.addAll(paged.subList(callPage * capacity, Math.min((callPage + 1) * capacity, paged.size())));
            if (pass >= 0) shown.add(pass);
            choices = shown;
            grid = grid.callRows(rows);
        }
        plan = new Plan(advice, riichi, choices, pages, grid);
        return grid;
    }

    static boolean washizuCalls(TableView view) {
        return view.riichi() != null && view.riichi().washizu() != null && view.riichi().phase() == RiichiView.Phase.REACTION;
    }

    boolean empty() { return plan.count() == 0; }

    /** One button. Returns whether the pointer is on it; a disabled button only covers what lies below. */
    private boolean place(int x, int y, String caption, Style style, Runnable click) {
        var grid = plan.grid();
        int top = style == Style.SELECTED ? y - 2 : y;
        boolean over = style == Style.DISABLED ? screen.cover(x, top, grid.width(), grid.height())
            : screen.target(x, top, grid.width(), grid.height(), click);
        MahjongUi.button(x, y, grid.width(), grid.height(), caption, style, over && style != Style.DISABLED);
        return over;
    }

    private void adviseHere(int x, int y) {
        outline(x, y, plan.grid().width(), plan.grid().height(), GOLD);
    }

    /** Draws the planned buttons with their first row at {@code top}. Returns the left edge of the leftmost button. */
    int draw(TableView view, int top) {
        plan = new Plan(plan.advice(), plan.riichi(), plan.choices(), plan.pages(), plan.grid().at(top));
        var grid = plan.grid();
        var game = view.game();
        var renderer = screen.renderer;
        var settings = renderer.controller.settings;
        var font = Minecraft.getMinecraft().fontRenderer;
        boolean immersive = renderer.controller.immersive(), disabled = busy(view), calls = washizuCalls(view);
        var washizuRules = view.riichi() != null && view.riichi().rules().holeWall() ? view.riichi().rules() : null;
        int btnW = grid.width(), btnH = grid.height(), leftmost = Integer.MAX_VALUE;
        var used = new HashSet<Integer>();
        int slot = 0;
        if (plan.advice()) {
            var advice = screen.advice;
            int x = grid.x(slot), y = grid.y(slot);
            String label = I18n.format("ui.mchjong.bot_advice");
            Style style = advice.showing() ? Style.SELECTED : disabled || advice.requested() ? Style.DISABLED : Style.TILE;
            if (place(x, y, label, style, () -> {
                advice.toggle();
                renderer.invalidate();
            })) {
                if (advice.failed()) screen.hint(I18n.format("ui.mchjong.bot_advice_unavailable"));
                else if (font.getStringWidth(label) > btnW - 8) screen.hint(label);
            }
            leftmost = x;
            slot++;
        }
        if (!plan.riichi().isEmpty()) {
            int x = grid.x(slot), y = grid.y(slot);
            String label = I18n.format(choosingRiichi ? "ui.mchjong.cancel_riichi" : "action.mchjong.riichi");
            Style style = disabled ? Style.DISABLED : choosingRiichi ? Style.SELECTED : Style.TILE;
            if (place(x, y, label, style, () -> {
                if (choosingRiichi) screen.advice.clear();
                choosingRiichi = !choosingRiichi;
                screen.clearSelection();
                renderer.invalidate();
            }) && font.getStringWidth(label) > btnW - 8) screen.hint(label);
            if (!choosingRiichi && plan.riichi().stream().anyMatch(screen.advice::recommends)) adviseHere(x, y);
            leftmost = Math.min(leftmost, x);
            slot++;
        }

        var variant = MahjongVariant.valueOf(view.variant().toUpperCase(java.util.Locale.ROOT));
        var appearance = renderer.appearance();
        var tiles = renderer.tileGui(variant);
        int slots = grid.slots(), pagerSlot = plan.pages() > 1 ? slots - 2 : -1;
        if (plan.pages() > 1) {
            int x = calls && immersive ? grid.callX(pagerSlot, renderer) : grid.x(pagerSlot), y = grid.y(pagerSlot);
            String counter = (callPage + 1) + "/" + plan.pages();
            int pages = plan.pages();
            if (place(x, y, font.getStringWidth(counter + " >") <= btnW - 6 ? counter + " >" : counter,
                disabled ? Style.DISABLED : Style.TILE, () -> callPage = (callPage + 1) % pages)) screen.hint(I18n.format("ui.mchjong.next_page"));
            leftmost = Math.min(leftmost, x);
        }

        for (int index : plan.choices()) {
            var action = game.actions().get(index);
            if (plan.pages() > 1) {
                if (action.name().equals("pass")) slot = slots - 1;
                else if (slot == pagerSlot) slot++;
            }
            int bx = calls && immersive ? grid.callX(slot, renderer) : grid.x(slot), by = grid.y(slot);
            slot++;
            leftmost = Math.min(leftmost, bx);
            String title = screen.actionLabel(game, action);
            Style style = disabled ? Style.DISABLED : isWin(action.name()) ? Style.PRIMARY : Style.TILE;
            boolean focused = screen.focusedOn(bx, by, btnW, btnH);
            boolean hover = place(bx, by, "", style, () -> submit(view, index));
            drawGuide(view, game, action, bx, by, btnH, hover || focused);
            if (consumesHand(action.name()) && (focused || hover && settings.highlightTiles)) used.addAll(action.tiles());
            if (screen.advice.recommends(index)) adviseHere(bx, by);

            var meld = settings.actionTiles ? buildMeldPreview(view, game, action) : null;
            var layout = meld == null ? null : MeldLayout.of(meld, view.viewer());
            int tileW = immersive ? 8 : 9, iconW = 0;
            // An added kan stacks its fourth tile above the row, which only the taller seated button holds.
            if (layout != null && !(immersive && meld.type() == Meld.Type.ADDED_QUAD)) iconW = TileGui.meldWidth(layout, tileW) + 4;
            else if (settings.actionTiles && meld == null && !action.tiles().isEmpty()) iconW = Math.min(4, action.tiles().size()) * 10 + 3;
            int titleW = font.getStringWidth(title);
            boolean showMeld = layout != null && iconW > 0 && btnW >= iconW + titleW + 12;
            // On narrow Washizu buttons the two consumed tiles distinguish calls even when the full meld cannot fit.
            boolean compact = !showMeld && settings.actionTiles && washizuRules != null
                && (action.name().equals("chi") || action.name().equals("pon")) && action.tiles().size() >= 2
                && btnW >= titleW + 18;
            boolean showTiles = !showMeld && !compact && meld == null && iconW > 0 && btnW >= iconW + titleW + 12;
            int compactW = Math.clamp((btnW - titleW - 8) / 2, 5, 8);
            int icons = showMeld || showTiles ? iconW : compact ? 2 * compactW + 4 : 0;
            int captionSpace = Math.max(8, btnW - icons - 8);
            centered(title, bx + (btnW - icons) / 2, faceCenter(by, btnH, style), captionSpace, style.caption);

            var size = TileDimensions.of(variant);
            if (showMeld) {
                int raise = TileGui.meldRaise(layout, tileW);
                tiles.meld(layout, bx + btnW - iconW + 1,
                    by + (btnH - Math.round(tileW * size.ratio()) - raise) / 2 + raise - 1, tileW, washizuRules != null ? 1 : 0);
            } else if (compact) {
                int ty = by + (btnH - Math.round(compactW * size.ratio()) - 1) / 2;
                for (int i = 0; i < 2; i++)
                    tiles.tile(action.tiles().get(i), bx + btnW - (2 - i) * compactW - 3, ty, compactW, 1, false, size);
            } else if (showTiles) {
                int ty = by + (btnH - Math.round(9 * size.ratio())) / 2;
                for (int i = 0; i < Math.min(4, action.tiles().size()); i++)
                    tiles.tile(action.tiles().get(i), bx + btnW - iconW + 1 + 10 * i, ty, 9, washizuRules != null ? 1 : 0, false, size);
            }

            if (hover) {
                String tip = buildTooltip(game, action, title, icons > 0, titleW > captionSpace, appearance, washizuRules);
                if (tip != null) screen.hint(tip);
            }
        }
        if (!consumed.equals(used)) {
            consumed = Set.copyOf(used);
            renderer.invalidate();
        }
        return leftmost;
    }

    private String buildTooltip(TableView.Game game, TableView.Action action, String title,
                                boolean iconsShown, boolean truncated, TableAppearance appearance,
                                top.skyeyefast.mchjong.engine.RiichiRules washizuRules) {
        if (washizuRules != null && (action.name().equals("chi") || action.name().equals("pon"))
                && game.actions().stream().filter(o -> o.name().equals(action.name())).count() > 1) {
            var sb = new StringBuilder(title);
            for (int tile : action.tiles()) {
                String mat = washizuRules.glassTile(tile) ? "glass" : appearance.material().key;
                sb.append('\n').append(screen.tileLabel(tile)).append(' ')
                    .append(I18n.format("legacy.mchjong.material." + mat));
            }
            return sb.toString();
        }
        boolean isPass = action.name().equals("pass") && TableKeys.PASS.getKeyCode() != 0;
        if (!truncated && (iconsShown || action.tiles().isEmpty()) && !isPass) return null;
        var sb = new StringBuilder(title);
        if (isPass) sb.append('\n').append(I18n.format("ui.mchjong.shortcut", TableKeys.PASS.getDisplayName()));
        if (truncated || !iconsShown && !action.tiles().isEmpty()) {
            for (int tile : action.tiles()) sb.append('\n').append(screen.tileLabel(tile));
        }
        return sb.toString();
    }

    private static Meld buildMeldPreview(TableView view, TableView.Game game, TableView.Action action) {
        String name = action.name();
        var tiles = new ArrayList<>(action.tiles());
        if (tiles.isEmpty()) return null;
        if (view.riichi() != null) {
            var rv = view.riichi();
            var focus = rv.focus();
            return switch (name) {
                case "chi", "pon", "open_kan" -> {
                    if (focus == null) yield null;
                    tiles.add(focus.tile());
                    var type = RiichiAction.Type.valueOf(name.toUpperCase(java.util.Locale.ROOT)).meldType();
                    yield new Meld(type, tiles, focus.seat(), focus.tile());
                }
                case "closed_kan" -> new Meld(Meld.Type.CONCEALED_QUAD, tiles, view.viewer(), Tile.ABSENT);
                case "added_kan" -> addedQuad(game.seats().get(view.viewer()).melds(), tiles.getFirst());
                default -> null;
            };
        }
        return switch (name) {
            case "chow" -> game.focus() < 0 ? null : withFocus(Meld.Type.SEQUENCE, tiles, game.turn(), game.focus());
            case "pung", "pong" -> game.focus() < 0 ? null : withFocus(Meld.Type.TRIPLET, tiles, game.turn(), game.focus());
            case "open_kong", "discard_kong" ->
                game.focus() < 0 ? null : withFocus(Meld.Type.OPEN_QUAD, tiles, game.turn(), game.focus());
            // Chinese Official calls a pung made into a kong by the same name.
            case "melded_kong" -> "REACTION".equals(game.phase()) && game.focus() >= 0
                ? withFocus(Meld.Type.OPEN_QUAD, tiles, game.turn(), game.focus())
                : addedQuad(game.seats().get(view.viewer()).melds(), tiles.getFirst());
            case "concealed_kong" -> new Meld(Meld.Type.CONCEALED_QUAD, tiles, view.viewer(), Tile.ABSENT);
            case "added_kong" -> addedQuad(game.seats().get(view.viewer()).melds(), tiles.getFirst());
            default -> null;
        };
    }

    private static Meld withFocus(Meld.Type type, List<Integer> tiles, int fromSeat, int focusTile) {
        tiles.add(focusTile);
        return new Meld(type, tiles, fromSeat, focusTile);
    }

    private static Meld addedQuad(List<Meld> melds, int addedTile) {
        for (var pon : melds) {
            if (pon.type() == Meld.Type.TRIPLET && pon.kind() == Tile.kind(addedTile)) {
                var full = new ArrayList<>(pon.tiles());
                full.add(addedTile);
                return new Meld(Meld.Type.ADDED_QUAD, full, pon.fromSeat(), pon.calledTile());
            }
        }
        return null;
    }
}
