package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;
import static top.skyeyefast.mchjong.legacy.TableNetwork.Kind.*;

import java.util.ArrayList;
import java.util.List;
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
    record Bounds(int left, int top, int bottom, int width) {}

    private final TableScreen screen;
    final ActionDecision decision = new ActionDecision();
    private boolean choosingRiichi;
    private int callPage;

    ActionStrip(TableScreen screen) { this.screen = screen; }

    boolean receive(TableView next) {
        boolean changed = decision.receive(next);
        if (changed) {
            choosingRiichi = false;
            callPage = 0;
        }
        return changed;
    }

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
        screen.choose(PLAY, view.game().decision(), index);
        return true;
    }

    static int voidAction(TableView.Game game, int tileId) {
        if (tileId < 0) return -1;
        for (int i = 0; i < game.actions().size(); i++) {
            var action = game.actions().get(i);
            if (action.name().equals("void_suit")
                    && (action.tiles().contains(tileId) || !Tile.isFlower(tileId) && action.suit() == Tile.kind(tileId) / 9)) {
                return i;
            }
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
                 "chow", "pung", "exposed_kong", "melded_kong", "concealed_kong", "added_kong",
                 "win", "flower_win", "ready_discard" -> true;
            default -> false;
        };
    }

    private static boolean consumesHand(String name) {
        return switch (name) {
            case "chi", "pon", "open_kan", "closed_kan", "added_kan", "riichi", "nuki",
                 "chow", "pung", "exposed_kong", "melded_kong", "concealed_kong", "added_kong",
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

    Bounds draw(TableView view, TableView.Game game, int automationWidth, int leftClearance) {
        var renderer = screen.renderer;
        var settings = renderer.controller.settings;
        var font = Minecraft.getMinecraft().fontRenderer;
        boolean immersive = renderer.controller.immersive();
        boolean manual = game.handling() != null;
        boolean disabled = busy(view);
        var riichiIndices = new ArrayList<Integer>();
        var choices = new ArrayList<Integer>();

        if ("sichuan".equals(view.variant()) && "VOIDING".equals(game.phase()) && screen.selectedTile() >= 0) {
            int voidIdx = voidAction(game, screen.selectedTile());
            if (voidIdx >= 0) choices.add(voidIdx);
        }
        for (int i = 0; i < game.actions().size(); i++) {
            var action = game.actions().get(i);
            String name = action.name();
            if (name.equals("discard") || name.equals("next") || name.equals("skip_settlement") || name.equals("settlement_done"))
                continue;
            if (name.equals("riichi")) {
                riichiIndices.add(i);
                continue;
            }
            if (!immersive && manual && isPhysical(name)) continue;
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
                    if (name.equals("draw") || name.equals("void_suit") && !action.tiles().isEmpty()) continue;
                }
                default -> { }
            }
            choices.add(i);
        }
        if (choosingRiichi && riichiIndices.isEmpty()) choosingRiichi = false;
        boolean hasRiichi = !riichiIndices.isEmpty();
        boolean washizuCalls = view.riichi() != null && view.riichi().washizu() != null
            && view.riichi().phase() == RiichiView.Phase.REACTION;
        var washizuRules = view.riichi() != null && view.riichi().rules().holeWall() ? view.riichi().rules() : null;
        int count = choices.size() + (hasRiichi ? 1 : 0);

        int gap = 4, btnH, cols, btnW, rows, spanH, left, top;
        if (immersive) {
            int handTop = renderer.immersiveHandTop();
            int rightEdge = screen.width - renderer.margin() - 8;
            int available = Math.max(40, rightEdge - leftClearance - 4);
            btnH = 18;
            int minW = 40, maxW = 76;
            cols = Math.min(Math.max(1, count), Math.max(1, (available + gap) / (minW + gap)));
            btnW = Math.clamp((Math.min((screen.width - 2 * renderer.margin()) * 3 / 5, available) - (cols - 1) * gap) / cols,
                Math.min(minW, available), maxW);
            rows = Math.max(1, Math.ceilDiv(count, cols));
            spanH = count == 0 ? 0 : rows * (btnH + gap) - gap;
            left = rightEdge - cols * (btnW + gap) + gap;
            top = handTop - gap - spanH;
        } else {
            int available = Math.max(88, screen.width - 20 - automationWidth);
            btnH = washizuCalls ? 20 : 26;
            cols = Math.min(Math.max(1, count), washizuCalls ? Math.max(4, (available + 4) / 45)
                : Math.max(1, Math.min(3, available / 88)));
            btnW = Math.min(132, Math.max(40, (available - (cols - 1) * gap) / cols));
            rows = Math.max(1, Math.ceilDiv(count, cols));
            spanH = count == 0 ? 0 : rows * (btnH + gap) - gap;
            left = screen.width - 10 - cols * (btnW + gap) + gap;
            top = screen.height - 17 - spanH;
        }

        int callSlots = (immersive ? 2 : 1) * cols;
        boolean pagedCalls = washizuCalls && !hasRiichi && count > callSlots;
        int pages = 1;
        int passIndex = -1;
        if (pagedCalls) {
            var rons = new ArrayList<Integer>();
            var others = new ArrayList<Integer>();
            for (int index : choices) {
                String n = game.actions().get(index).name();
                if (n.equals("ron")) rons.add(index);
                else if (n.equals("pass")) passIndex = index;
                else others.add(index);
            }
            int capacity = Math.max(1, callSlots - 1 - rons.size() - (passIndex >= 0 ? 1 : 0));
            pages = Math.max(1, Math.ceilDiv(others.size(), capacity));
            callPage = Math.clamp(callPage, 0, pages - 1);
            int first = callPage * capacity;
            var shown = new ArrayList<Integer>(rons);
            shown.addAll(others.subList(first, Math.min(first + capacity, others.size())));
            if (passIndex >= 0) shown.add(passIndex);
            choices = shown;
            rows = immersive ? 2 : 1;
            spanH = rows * (btnH + gap) - gap;
            if (immersive) top = renderer.immersiveHandTop() - gap - spanH;
            else top = screen.height - 17 - spanH;
        }

        var highlighted = new ArrayList<Integer>();
        if (choosingRiichi) {
            for (int idx : riichiIndices) highlighted.addAll(game.actions().get(idx).tiles());
        } else {
            highlighted.addAll(screen.advice.tiles());
        }

        int slot = 0;
        if (hasRiichi) {
            int bx = left + (slot % cols) * (btnW + gap);
            int by = top + (slot / cols) * (btnH + gap);
            String label = I18n.format(choosingRiichi ? "ui.mchjong.cancel_riichi" : "action.mchjong.riichi");
            boolean advised = !choosingRiichi && riichiIndices.stream().anyMatch(screen.advice::recommends);
            Style style = disabled ? Style.DISABLED : choosingRiichi ? Style.SELECTED : advised ? Style.PRIMARY : Style.TILE;
            boolean hoveredNow = !disabled && screen.hovering(bx, style == Style.SELECTED ? by - 2 : by, btnW, btnH);
            if (!choosingRiichi) drawGuide(view, game, game.actions().get(riichiIndices.getFirst()), bx, by, btnH, hoveredNow);
            boolean hover = !disabled && screen.target(bx, style == Style.SELECTED ? by - 2 : by, btnW, btnH, () -> {
                choosingRiichi = !choosingRiichi;
                screen.clearSelection();
                renderer.invalidate();
            });
            MahjongUi.button(bx, by, btnW, btnH, label, style, hover);
            if (hover && font.getStringWidth(label) > btnW - 8) screen.hint(label);
            slot++;
        }

        var variant = MahjongVariant.valueOf(view.variant().toUpperCase(java.util.Locale.ROOT));
        var appearance = renderer.appearance();
        int pagerSlot = pagedCalls ? callSlots - 2 : -1;
        if (pagedCalls) {
            int px = left + (pagerSlot % cols) * (btnW + gap);
            int py = top + (pagerSlot / cols) * (btnH + gap);
            String counter = (callPage + 1) + "/" + pages + " >";
            final int totalPages = pages;
            boolean hover = screen.target(px, py, btnW, btnH, () -> {
                callPage = (callPage + 1) % totalPages;
                renderer.invalidate();
            });
            MahjongUi.button(px, py, btnW, btnH, font.getStringWidth(counter) <= btnW - 6 ? counter : (callPage + 1) + "/" + pages,
                Style.TILE, hover);
            if (hover) screen.hint(I18n.format("ui.mchjong.next_page"));
        }

        for (int index : choices) {
            if (pagedCalls && index == passIndex) slot = callSlots - 1;
            else if (pagedCalls && slot == pagerSlot) slot++;
            int bx = left + (slot % cols) * (btnW + gap);
            int by = top + (slot / cols) * (btnH + gap);
            var action = game.actions().get(index);
            String title = screen.actionLabel(game, action);
            boolean primary = isWin(action.name()) || screen.advice.recommends(index);
            Style style = disabled ? Style.DISABLED : primary ? Style.PRIMARY : Style.TILE;
            boolean hoveredNow = !disabled && screen.hovering(bx, by, btnW, btnH);
            drawGuide(view, game, action, bx, by, btnH, hoveredNow);
            boolean hover = !disabled && screen.target(bx, by, btnW, btnH, () -> submit(view, index));
            MahjongUi.button(bx, by, btnW, btnH, "", style, hover);

            var meld = settings.actionTiles ? buildMeldPreview(view, game, action) : null;
            int iconW = 0;
            int tileW = immersive ? 8 : 9;
            if (settings.actionTiles && meld != null) {
                var layout = MeldLayout.of(meld, view.viewer());
                iconW = Math.round((float) (layout.width() / layout.dimensions().width() * tileW)) + 4;
            } else if (settings.actionTiles && !action.tiles().isEmpty()) {
                iconW = Math.min(4, action.tiles().size()) * 10 + 3;
            }
            boolean showMeld = meld != null && btnW >= iconW + font.getStringWidth(title) + 12;
            boolean washizuCompact = !showMeld && settings.actionTiles && washizuRules != null
                && (action.name().equals("chi") || action.name().equals("pon")) && action.tiles().size() >= 2
                && btnW >= font.getStringWidth(title) + 18;
            boolean showTiles = !showMeld && !washizuCompact && settings.actionTiles && !action.tiles().isEmpty()
                && btnW >= iconW + font.getStringWidth(title) + 12;
            int icons = showMeld || showTiles ? iconW : washizuCompact ? Math.min(2, action.tiles().size()) * 8 + 4 : 0;
            int captionSpace = Math.max(8, btnW - icons - 8);
            centered(title, bx + (btnW - icons) / 2, faceCenter(by, btnH, style), captionSpace, style.caption);

            if (showMeld) {
                int depth = washizuRules != null ? 2 : 0;
                drawMeldPreview(MeldLayout.of(meld, view.viewer()), bx + btnW - iconW + 1,
                    by + (btnH - Math.round(tileW * TileDimensions.LARGE.ratio()) - depth) / 2,
                    tileW, depth, variant, appearance, washizuRules);
            } else if (washizuCompact) {
                int tw = Math.clamp((btnW - font.getStringWidth(title) - 8) / 2, 5, 8);
                int tx = bx + btnW - 2 * tw - 3;
                int ty = by + (btnH - Math.round(tw * TileDimensions.LARGE.ratio()) - 1) / 2;
                for (int i = 0; i < 2; i++) {
                    int id = action.tiles().get(i);
                    TableHud.riichiTile(appearance, id, tx + i * tw, ty, tw, 1, false,
                        id >= 0 && washizuRules.glassTile(id));
                }
            } else if (showTiles) {
                int tx = bx + btnW - iconW + 1;
                int ty = by + (btnH - 13) / 2;
                if (washizuRules != null) {
                    int step = Math.min(10, (iconW - 3) / Math.max(1, action.tiles().size()));
                    for (int id : action.tiles()) {
                        TableHud.riichiTile(appearance, id, tx, ty, step, 1, false,
                            id >= 0 && washizuRules.glassTile(id));
                        tx += step;
                    }
                } else {
                    TableScreen.line(action.tiles(), tx, ty, iconW - 3, 9, variant);
                }
            }

            if (hover) {
                if (!choosingRiichi && settings.highlightTiles && !action.tiles().isEmpty()) {
                    highlighted = new ArrayList<>(action.tiles());
                }
                String tip = buildTooltip(game, action, title, icons > 0, font.getStringWidth(title) > captionSpace,
                    appearance, washizuRules);
                if (tip != null) screen.hint(tip);
            }
            slot++;
        }

        screen.setPreview(highlighted);
        return new Bounds(left, top, top + spanH, cols * (btnW + gap) - gap);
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
            case "pung" -> game.focus() < 0 ? null : withFocus(Meld.Type.TRIPLET, tiles, game.turn(), game.focus());
            case "exposed_kong", "melded_kong" -> {
                if ("REACTION".equals(game.phase()) && game.focus() >= 0) {
                    yield withFocus(Meld.Type.OPEN_QUAD, tiles, game.turn(), game.focus());
                }
                yield addedQuad(game.seats().get(view.viewer()).melds(), tiles.getFirst());
            }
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

    private static void drawMeldPreview(MeldLayout layout, int x, int y, int tileW, int depth,
                                        MahjongVariant variant, TableAppearance appearance,
                                        top.skyeyefast.mchjong.engine.RiichiRules washizuRules) {
        double scale = tileW / layout.dimensions().width();
        int maxZ = 0;
        for (var part : layout.parts()) {
            int py = (int) Math.round(part.z() * scale);
            if (py > maxZ) maxZ = py;
        }
        int baseY = y + Math.round(tileW * TileDimensions.LARGE.ratio() / 2f);
        for (var part : layout.parts()) {
            int px = x + (int) Math.round(part.x() * scale) - (part.sideways() ? tileW * 3 / 4 : tileW / 2);
            int py = baseY + (int) Math.round(part.z() * scale) - maxZ / 2;
            int id = part.back() ? Tile.HIDDEN : part.tile();
            if (part.sideways()) {
                net.minecraft.client.renderer.GlStateManager.pushMatrix();
                net.minecraft.client.renderer.GlStateManager.translate(px + tileW * 3 / 2f, py + tileW / 2f, 0);
                net.minecraft.client.renderer.GlStateManager.rotate(90, 0, 0, 1);
                drawPreviewTile(id, 0, 0, tileW, depth, variant, appearance, washizuRules);
                net.minecraft.client.renderer.GlStateManager.popMatrix();
            } else {
                drawPreviewTile(id, px, py, tileW, depth, variant, appearance, washizuRules);
            }
        }
    }

    private static void drawPreviewTile(int id, int x, int y, int w, int depth,
                                        MahjongVariant variant, TableAppearance appearance,
                                        top.skyeyefast.mchjong.engine.RiichiRules washizuRules) {
        if (washizuRules != null) {
            TableHud.riichiTile(appearance, id, x, y, w, depth, false, id >= 0 && washizuRules.glassTile(id));
        } else {
            TableScreen.tile(id, x, y, w, variant);
        }
    }
}
