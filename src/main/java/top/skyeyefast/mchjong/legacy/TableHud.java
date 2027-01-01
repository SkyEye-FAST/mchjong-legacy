package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.PlayerPresence;
import top.skyeyefast.mchjong.engine.RiichiHandAnalyzer;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;
import static top.skyeyefast.mchjong.legacy.TableSettings.Information.*;

/** The seated header and seat strip, and the immersive corner and portrait plates. */
final class TableHud extends Gui {
    private static final String[] WIND_KEYS = {"east", "south", "west", "north"};
    private static final ResourceLocation BACK = new ResourceLocation("mchjong:textures/tile/back.png");
    private final TableScreen screen;
    private final FontRenderer font = Minecraft.getMinecraft().fontRenderer;
    private static final int CARD_TOP = 40, CARDS_BOTTOM = 78;
    /** The plates of the last frame. */
    final List<RiichiDrawReveal.Rect> areas = new ArrayList<>();
    private boolean cardsVisible;
    private int ownRight, rightBottom;
    private RiichiView furitenView;
    private boolean furiten;

    TableHud(TableScreen screen) { this.screen = screen; }

    void clear() {
        areas.clear();
        cardsVisible = false;
        ownRight = rightBottom = 0;
    }

    boolean cardsVisible() { return cardsVisible; }
    /** Where the lowest plate of the seated view ends. */
    int bottom() { return areas.stream().mapToInt(RiichiDrawReveal.Rect::bottom).max().orElse(34); }
    /** Where the viewer's immersive plate ends, or 0 without one. */
    int ownRight() { return ownRight; }
    /** Below the immersive plate of the player to the right, or 0 without one. */
    int rightBottom() { return rightBottom; }

    /** Where the seated view is free of the header and the seat cards, however many sets are declared. */
    static int contentTop(TableSettings settings) {
        if (settings.show(SEAT_CARDS)) return CARDS_BOTTOM + 4;
        if (settings.show(ROUND_STATUS) && (settings.show(ROUND) || settings.show(REMAINING))) return 40;
        return settings.showRemainingWithoutHeader() ? 20 : 4;
    }

    /** The row of the seat cards, which stays free although the cards do not fill it. */
    static RiichiDrawReveal.Rect cardsBand(int width) {
        return new RiichiDrawReveal.Rect(0, CARD_TOP, width, CARDS_BOTTOM - CARD_TOP);
    }

    static String wind(int index) { return I18n.format("wind.mchjong." + WIND_KEYS[Math.floorMod(index, 4)]); }

    static String shortWind(int index) { return I18n.format("wind.mchjong." + WIND_KEYS[Math.floorMod(index, 4)] + ".short"); }

    static String round(TableBoardState state) {
        return I18n.format("ui.mchjong.round.short", wind(Math.clamp(state.round() / state.players(), 0, 3)),
            Math.floorMod(state.round(), state.players()) + 1);
    }

    static String round(TableView view, TableBoardState state) {
        if (view == null || view.riichi() != null) return round(state);
        if (view.freePlay() != null) {
            var fp = view.freePlay();
            var markers = fp.markers();
            var profile = VariantDefinitions.freePlayProfile(fp.profileId()).orElse(null);
            if (profile == null) return round(state);
            int repeats = markers.repeatCount();
            return switch (profile.variant().key()) {
                case "riichi" -> I18n.format("free_play.mchjong.round_caption.riichi", wind(markers.roundWind()), repeats);
                case "mcr", "taiwan", "hong_kong" -> repeats == 0
                    ? I18n.format("free_play.mchjong.round_caption.wind", wind(markers.roundWind()))
                    : I18n.format("free_play.mchjong.round_caption.wind_repeat", wind(markers.roundWind()), repeats);
                case "sichuan", "zung_jung" -> repeats == 0 ? ""
                    : I18n.format("free_play.mchjong.round_caption.repeat", repeats);
                default -> round(state);
            };
        }
        var game = view.scored();
        if (game == null) return round(state);
        return switch (view.variant()) {
            case "mcr" -> I18n.format("mcr.mchjong.indicator_round",
                shortWind(Math.max(0, game.roundWind())), game.handNumber());
            case "sichuan" -> I18n.format("sichuan.mchjong.indicator_round",
                game.handNumber(), game.matchHands());
            case "taiwan" -> I18n.format("taiwan.mchjong.round",
                shortWind(Math.max(0, game.roundWind())), game.dealer() + 1, game.continuation());
            case "hong_kong" -> I18n.format("hong_kong.mchjong.round",
                wind(Math.clamp((game.handNumber() - 1) / 4, 0, 3)), (game.handNumber() - 1) % 4 + 1);
            case "zung_jung" -> I18n.format("zung_jung.mchjong.indicator_round", game.handNumber());
            default -> round(state);
        };
    }

    record SeatBadge(String text, int color) {}

    /** Whether a player has won in this hand. All ready hands lie open once it ends, so open tiles do not tell. */
    static boolean won(TableView view, int seat) { return view.scored() != null && view.scored().winners().contains(seat); }

    static SeatBadge consoleSichuanBadge(TableView view, int seat) {
        if (view == null || view.scored() == null || seat < 0 || seat >= view.scored().seats().size()) return null;
        return sichuanBadge(won(view, seat), view.scored().seats().get(seat).voidSuit());
    }

    static SeatBadge sichuanBadge(boolean won, int voidSuit) {
        return won ? new SeatBadge(I18n.format("sichuan.mchjong.won"), POSITIVE)
            : voidSuit >= 0 ? new SeatBadge(I18n.format("sichuan.mchjong.suit." + voidSuit + ".short"), GOLD)
            : new SeatBadge("—", MUTED);
    }

    static SeatBadge seatBadge(TableView view, int seat) {
        if (view == null || seat < 0) return null;
        if (view.freePlay() != null) {
            var fp = view.freePlay();
            if (seat >= fp.seats().size()) return null;
            if (seat == fp.markers().dealer()) return new SeatBadge(I18n.format("ui.mchjong.dealer"), GOLD);
            int c = fp.seats().get(seat).handCount();
            return new SeatBadge(I18n.format(c == 1 ? "free_play.mchjong.seat_tiles.one" : "free_play.mchjong.seat_tiles.other", c), MUTED);
        }
        if (view.riichi() != null && view.settlement() && view.riichi().exhaustiveDraw() && seat >= 0
            && seat < view.riichi().seats().size()) {
            boolean ready = view.riichi().seats().get(seat).exposed();
            return new SeatBadge(I18n.format(ready ? "ui.mchjong.tenpai" : "ui.mchjong.noten"), ready ? POSITIVE : MUTED);
        }
        if (view.scored() == null || seat >= view.scored().seats().size()) return null;
        var s = view.scored().seats().get(seat);
        return switch (view.variant()) {
            case "sichuan" -> won(view, seat) ? new SeatBadge(I18n.format("sichuan.mchjong.won"), POSITIVE)
                : s.voidSuit() >= 0 ? new SeatBadge(I18n.format("sichuan.mchjong.suit." + s.voidSuit() + ".short"), GOLD)
                : new SeatBadge(I18n.format("sichuan.mchjong.void_pending"), MUTED);
            case "mcr" -> s.winForbidden() ? new SeatBadge(I18n.format("mcr.mchjong.win_forbidden"), NEGATIVE) : null;
            case "taiwan" -> s.ready() ? new SeatBadge(I18n.format("taiwan.mchjong.ready"), GOLD) : null;
            default -> null;
        };
    }

    /** Sichuan mahjong has no seat winds. */
    private static boolean hasWinds(TableBoardState state) { return state.seats().getFirst().variant() != MahjongVariant.SICHUAN; }

    static String score(TableBoardState state, int seat, TableSettings settings) {
        return score(state, seat, settings, false);
    }

    static String score(TableBoardState state, int seat, TableSettings settings, boolean differences) {
        var parts = new ArrayList<String>(3);
        boolean diff = TablePointDisplay.showDifference(state, seat, differences);
        long value = TablePointDisplay.displayedValue(state, seat, differences);
        if (settings.show(WINDS) && hasWinds(state)) parts.add(I18n.format("wind.mchjong."
            + WIND_KEYS[Math.floorMod(seat - state.dealer(), state.players())] + ".short"));
        if (settings.show(POINTS)) parts.add(TablePointDisplay.formatted(value, diff));
        return String.join("  ", parts);
    }

    static int scoreColor(TableBoardState state, int seat, boolean differences, int normalColor) {
        return TablePointDisplay.color(TablePointDisplay.displayedValue(state, seat, differences),
            TablePointDisplay.showDifference(state, seat, differences), normalColor);
    }

    static String washizuRoleKey(int seat) {
        return switch (seat) {
            case 0 -> "washizu.mchjong.role.challenger_principal";
            case 1 -> "washizu.mchjong.role.challenger_partner";
            case 2 -> "washizu.mchjong.role.defender_principal";
            case 3 -> "washizu.mchjong.role.defender_partner";
            default -> "";
        };
    }

    private static boolean showWashizuLedger(RiichiView.Washizu washizu, TableSettings settings) {
        return washizu != null && (settings.show(ROUND) || settings.show(POINTS));
    }

    private static String washizuLedgerTooltip(RiichiView.Washizu washizu, TableSettings settings) {
        boolean showRound = settings.show(ROUND);
        boolean showPoints = settings.show(POINTS);
        if (!showRound && !showPoints) return "";
        var sb = new StringBuilder(I18n.format("washizu.mchjong.ledger_title"));
        if (showRound) sb.append('\n').append(I18n.format("washizu.mchjong.series_hanchan", washizu.hanchan(), washizu.totalHanchan()));
        if (showPoints) {
            sb.append('\n').append(I18n.format("washizu.mchjong.stake.challenger", washizu.challengerRemaining(), washizu.challengerInitial()));
            sb.append('\n').append(I18n.format("washizu.mchjong.stake.defender", washizu.defenderRemaining(), washizu.defenderInitial()));
        }
        return sb.toString();
    }

    private static String rulesSummary(TableView view) {
        if (view.riichi() != null) return I18n.format(view.riichi().rules().translationKey());
        if (view.profile() != null) {
            var profile = VariantDefinitions.freePlayProfile(view.profile()).orElse(null);
            if (profile != null) return FreePlayPanel.profileName(profile);
        }
        if (view.matchRules() != null) return RulesEditor.summary(view.matchRules());
        return I18n.format("variant.mchjong." + view.variant());
    }

    private static String headerTooltip(TableView view, TableBoardState state, RiichiView.Washizu washizu, TableSettings settings) {
        var sb = new StringBuilder(rulesSummary(view));
        if (view.riichi() != null) {
            var rv = view.riichi();
            int players = rv.rules().players();
            sb.append('\n').append(I18n.format("ui.mchjong.round",
                wind(Math.min(3, rv.round() / players)), rv.round() % players + 1, rv.honba()));
            sb.append('\n').append(I18n.format(rv.riichiSticks() == 1
                ? "ui.mchjong.table_deposits.one" : "ui.mchjong.table_deposits.other",
                rv.honba(), rv.riichiSticks()));
            if (showWashizuLedger(washizu, settings)) sb.append('\n').append(washizuLedgerTooltip(washizu, settings));
        } else {
            String caption = round(view, state);
            if (!caption.isEmpty()) sb.append('\n').append(caption);
            if (state.remaining() >= 0) sb.append('\n').append(I18n.format(
                state.remaining() == 1 ? "ui.mchjong.remaining.one" : "ui.mchjong.remaining.other", state.remaining()));
        }
        return sb.toString();
    }

    static String pointsText(MahjongVariant variant, long points) {
        String key = variant == MahjongVariant.RIICHI ? "ui.mchjong.points." : "ui.mchjong.score_points.";
        return I18n.format(key + (points == 1 ? "one" : "other"), points);
    }

    private void details(TableView view, TableBoardState state, int seat, String name, boolean washizu,
                         boolean differences, String botError) {
        var settings = screen.renderer.controller.settings;
        var member = view.members().get(seat);
        var parts = new ArrayList<String>(5);
        if (!name.isEmpty()) parts.add(name);
        if (washizu && settings.show(ROLES)) parts.add(I18n.format(washizuRoleKey(seat)));
        if (settings.show(WINDS) && view.freePlay() == null && hasWinds(state)) parts.add(wind(Math.floorMod(seat - state.dealer(), state.players())));
        long points = state.seats().get(seat).points();
        if (settings.show(POINTS)) {
            if (TablePointDisplay.showDifference(state, seat, differences)) {
                parts.add(TablePointDisplay.formatted(TablePointDisplay.displayedValue(state, seat, true), true));
            } else {
                parts.add(pointsText(state.seats().getFirst().variant(), points));
            }
        }
        if (settings.show(RANKS)) parts.add(I18n.format("ui.mchjong.rank",
            1 + state.seats().stream().filter(other -> other.points() > points).count()));
        if (settings.show(STATUS)) {
            var badge = seatBadge(view, seat);
            int suit = view.scored() != null && won(view, seat) ? view.scored().seats().get(seat).voidSuit() : -1;
            if (badge != null) parts.add(suit < 0 ? badge.text()
                : I18n.format("ui.mchjong.annotation", I18n.format("sichuan.mchjong.suit." + suit), badge.text()));
        }
        var sb = new StringBuilder(String.join("  ", parts));
        if (botError != null) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(I18n.format("bot.mchjong.service." + botError));
        }
        if (!member.bot() && member.presence() == PlayerPresence.DISCONNECTED) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(I18n.format("room.mchjong.disconnected"));
        } else if (!member.bot() && member.presence() == PlayerPresence.AWAY) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(I18n.format("room.mchjong.away"));
        }
        if (sb.length() > 0) screen.hint(sb.toString());
    }

    /** A compact physical tile, not the jade button texture. A hidden indicator has no face to resolve. */
    static void riichiTile(TableAppearance appearance, int id, int x, int y, int width, int depth, boolean marked) {
        riichiTile(appearance, id, x, y, width, depth, marked, false);
    }

    static void riichiTile(TableAppearance appearance, int id, int x, int y, int width, int depth, boolean marked,
                           boolean glass) {
        var style = glass ? appearance.forGlass() : appearance;
        int h = Math.round(width * TileDimensions.LARGE.ratio());
        if (depth > 1) drawRect(x, y + h, x + width, y + h + depth - 1, style.bodyTint());
        if (depth > 0) drawRect(x, y + h + depth - 1, x + width, y + h + depth, style.backTint());
        if (id < 0) {
            drawRect(x + 1, y + 1, x + width - 1, y + h - 1, style.backTint());
            GlStateManager.color(1, 1, 1, 1);
            Minecraft.getMinecraft().getTextureManager().bindTexture(ClientPresets.back(style.backPreset(), BACK));
            GlStateManager.enableBlend();
            drawModalRectWithCustomSizedTexture(x + 1, y + 1, 0, 0, width - 2, h - 2, width - 2, h - 2);
            GlStateManager.disableBlend();
        } else {
            TileFaces.of(MahjongVariant.RIICHI, style).draw(id, x + 1, y + 1, width - 2, h - 2);
        }
        outline(x, y, width, h, marked ? 0xffffbd51 : 0xffa99c80);
    }

    static void stick(int x, int y, boolean riichi, int width) {
        String name = riichi ? "riichi" : "honba";
        GlStateManager.color(1, 1, 1, 1);
        Minecraft.getMinecraft().getTextureManager().bindTexture(
            new ResourceLocation("mchjong:textures/gui/sprites/hud/" + name + "_stick.png"));
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, width, 2, width, 2);
    }

    private int countWidth(int count) {
        // 1.12's Unicode digits are narrower. Keep the two counters aligned with their stick sprites.
        return Math.max(12, font.getStringWidth("×" + count));
    }

    private void deposits(TableBoardState state, int x, int y, int width, int gap, int inset) {
        String honba = "×" + state.honba();
        stick(x, y + 3, false, width);
        font.drawStringWithShadow(honba, x + width + inset, y, IVORY);
        x += width + inset + countWidth(state.honba()) + gap;
        stick(x, y + 3, true, width);
        font.drawStringWithShadow("×" + state.riichiSticks(), x + width + inset, y, IVORY);
    }

    /** Public indicators are ordered from the far end of the wall, with ura directly underneath. */
    static List<Integer> indicators(RiichiView view, boolean ura) {
        var result = new ArrayList<Integer>(5);
        for (int i = 0; i < 5; i++) {
            int index = view.wall().size() - (ura ? 6 : 5) - i * 2;
            if (index >= 0 && view.wall().get(index) >= 0) result.add(view.wall().get(index));
        }
        return result;
    }

    private void area(int x, int y, int width, int height) { areas.add(new RiichiDrawReveal.Rect(x, y, width, height)); }

    private void fit(String text, int x, int y, int width, int color) {
        if (font.getStringWidth(text) <= width) font.drawStringWithShadow(text, x, y, color);
        else centered(text, x + width / 2, y, width, color);
    }

    private void seatedHeader(TableView view, TableBoardState state, int available, List<Integer> indicators, RiichiView.Washizu washizu) {
        var settings = screen.renderer.controller.settings;
        if (!settings.show(ROUND_STATUS)) {
            if (settings.showRemainingWithoutHeader() && state.remaining() >= 0) {
                String left = I18n.format("ui.mchjong.remaining.short", state.remaining());
                int w = Math.min(available, font.getStringWidth(left));
                text(left, 8, 6, w, MUTED, true);
                area(8, 6, w, 10);
                if (screen.hovering(8, 6, w, 10)) screen.hint(I18n.format(
                    "ui.mchjong.remaining." + (state.remaining() == 1 ? "one" : "other"), state.remaining()));
            }
            return;
        }
        String details = headerTooltip(view, state, washizu, settings);
        String title = settings.show(ROUND) ? round(view, state)
            : settings.show(RULES) ? rulesSummary(view) : "";
        if (settings.show(ROUND) && washizu != null && washizu.totalHanchan() > 1 && !title.isEmpty())
            title = I18n.format("washizu.mchjong.round_in_series", washizu.hanchan(), title);
        String remaining = settings.show(REMAINING)
            ? I18n.format("ui.mchjong.remaining." + (state.remaining() == 1 ? "one" : "other"), state.remaining()) : "";
        int label = Math.max(font.getStringWidth(title), font.getStringWidth(remaining));
        boolean sticks = state.honba() >= 0 && settings.show(DEPOSITS);
        if (label == 0 && !sticks && indicators.isEmpty()) {
            if (!showWashizuLedger(washizu, settings)) return;
            title = I18n.format("washizu.mchjong.ledger_title");
            details = washizuLedgerTooltip(washizu, settings);
        }
        int count = countWidth(state.honba()) + countWidth(state.riichiSticks()) + 6;
        int labels = Math.max(font.getStringWidth(title), font.getStringWidth(remaining) + (sticks ? count + 72 : 0));
        int preferred = labels + 14 + (indicators.isEmpty() ? 0 : 4 + indicators.size() * 14);
        if (sticks) preferred = Math.max(160, preferred);
        int width = Math.min(preferred, available);
        boolean compact = preferred > available;
        if (compact && !remaining.isEmpty()) remaining = I18n.format("ui.mchjong.remaining.short", state.remaining());
        int tile = compact ? Math.clamp((width - 18 - Math.max(font.getStringWidth(remaining), font.getStringWidth(title)))
            / Math.max(1, indicators.size()), 6, 8) : 14;
        int right = width - indicators.size() * tile;
        int indicatorStart = right;
        int textWidth = right - 14 - (indicators.isEmpty() ? 0 : 4);
        int headerH = compact && sticks ? 32 : 30;
        panel(8, 6, width, headerH);
        area(8, 6, width, headerH);
        fit(title, 14, compact && sticks ? 10 : 12, textWidth, IVORY);
        fit(remaining, 14, compact && sticks ? 18 : 22, textWidth - (sticks && !compact ? count + 72 : 0), MUTED);
        if (sticks) {
            int w = compact ? Math.clamp((width - 18 - count) / 2, 6, 20) : 30;
            int gap = compact ? 4 : 8;
            deposits(state, (compact ? width : 14 + textWidth) - 2 * w - count - gap, compact ? 26 : 22, w, gap, 3);
        }
        for (int id : indicators) {
            riichiTile(screen.renderer.appearance(), id, right, 12, tile, 2, false);
            right += tile;
        }
        int indicatorSpan = indicators.size() * tile;
        if (!indicators.isEmpty() && screen.hovering(indicatorStart, 12, indicatorSpan, Math.round(tile * TileDimensions.LARGE.ratio()) + 2))
            screen.hint(I18n.format("ui.mchjong.result_indicators"));
        else if (screen.hovering(8, 6, width, headerH))
            screen.hint(details);
    }

    private void corner(TableView view, TableBoardState state, List<Integer> indicators, int x, int y, RiichiView.Washizu washizu) {
        var settings = screen.renderer.controller.settings;
        if (!settings.show(ROUND_STATUS)) return;
        boolean dora = settings.show(DORA) && (view.riichi() != null || view.freePlay() != null && !indicators.isEmpty());
        boolean deposits = settings.show(DEPOSITS) && state.honba() >= 0;
        // The series stands in for the other rows and is otherwise in the tooltip.
        boolean stakes = !dora && !deposits && showWashizuLedger(washizu, settings);
        if (!dora && !deposits && !stakes) return;
        int sticks = deposits ? 42 + countWidth(state.honba()) + countWidth(state.riichiSticks()) : 0;
        int width = Math.max(Math.max(dora ? 55 : 0, sticks), stakes ? 92 : 0) + 12;
        int height = (dora ? 22 : 0) + (deposits ? 12 : 0) + (stakes ? 11 : 0) + 6;
        panel(x, y, width, height);
        area(x, y, width, height);
        int row = y + 6;
        int doraX = x + (width - 55) / 2, doraY = row;
        if (dora) {
            for (int i = 0; i < 5; i++) {
                int left = doraX + 11 * i;
                riichiTile(screen.renderer.appearance(), i < indicators.size() ? indicators.get(i) : Tile.HIDDEN, left, row, 11, 2, false);
            }
            row += 20;
        }
        if (deposits) {
            deposits(state, x + (width - sticks) / 2, row, 16, 6, 2);
            row += 12;
        }
        if (stakes) {
            String summary = settings.show(ROUND)
                ? I18n.format("washizu.mchjong.series_hanchan", washizu.hanchan(), washizu.totalHanchan())
                : I18n.format("washizu.mchjong.ledger_title");
            fit(summary, x + 6, row, width - 12, GOLD);
        }
        if (dora && !indicators.isEmpty() && screen.hovering(doraX, doraY, 55, Math.round(11 * TileDimensions.LARGE.ratio()) + 2))
            screen.hint(I18n.format("ui.mchjong.result_indicators"));
        else if (screen.hovering(x, y, width, height))
            screen.hint(headerTooltip(view, state, washizu, settings));
    }

    private boolean furiten(RiichiView view) {
        if (furitenView == view) return furiten;
        furitenView = view;
        furiten = false;
        if (view == null || view.viewerSeat() < 0 || view.viewerSeat() >= view.seats().size()
                || view.phase() != RiichiView.Phase.TURN && view.phase() != RiichiView.Phase.REACTION
                    && view.phase() != RiichiView.Phase.DRAW) return false;
        if (view.ronBlocked()) return furiten = true;
        var self = view.seats().get(view.viewerSeat());
        var concealed = new ArrayList<>(self.hand());
        if (concealed.size() % 3 == 2 && self.drawn() >= 0) concealed.remove(Integer.valueOf(self.drawn()));
        if (concealed.size() + self.melds().size() * 3 != 13 || concealed.stream().anyMatch(t -> t < 0)) return false;
        var waits = RiichiHandAnalyzer.waits(concealed, self.melds());
        return furiten = self.river().stream().anyMatch(discard -> waits.contains(Tile.kind(discard.tile())));
    }

    void render(TableView view, TableBoardState state, int toolbarLeft) {
        clear();
        var renderer = screen.renderer;
        boolean immersive = renderer.controller.immersive();
        var settings = renderer.controller.settings;
        var washizu = view.riichi() != null ? view.riichi().washizu() : null;
        boolean freePlayRiichi = view.freePlay() != null
            && state.seats().getFirst().variant() == MahjongVariant.RIICHI;
        var indicators = !settings.show(DORA) ? List.<Integer>of()
            : view.riichi() != null ? indicators(view.riichi(), false)
            : freePlayRiichi ? view.freePlay().wall().stream().filter(t -> t >= 0).toList() : List.<Integer>of();
        if (!immersive) seatedHeader(view, state, toolbarLeft - 12, indicators, washizu);
        else if (state.honba() >= 0 || washizu != null || freePlayRiichi)
            corner(view, state, indicators, renderer.margin() + 4, renderer.top() + 4, washizu);
        cardsVisible = settings.show(SEAT_CARDS) && (settings.show(NAMES) || settings.show(WINDS) || settings.show(POINTS)
            || settings.show(RANKS) || settings.show(STATUS) || settings.show(MELDS) || washizu != null && settings.show(ROLES));
        if (!cardsVisible) return;
        boolean differences = TablePointDisplay.active(renderer.controller.pos);
        var botService = view.botService();
        int w = (screen.width - 16 - (state.players() - 1) * 4) / state.players();
        for (int seat = 0; seat < state.players(); seat++) {
            var member = view.members().get(seat);
            var player = state.seats().get(seat);
            boolean own = seat == state.viewerSeat(), turn = settings.show(TURN) && seat == state.turn();
            boolean isFuriten = own && view.riichi() != null && settings.show(STATUS) && furiten(view.riichi());
            boolean declared = settings.show(STATUS) && view.riichi() != null && view.riichi().seats().get(seat).riichi();
            String botError = botService != null && seat < botService.seatErrors().size()
                ? botService.seatErrors().get(seat) : null;
            boolean away = !member.bot() && member.presence() == PlayerPresence.AWAY;
            boolean disconnected = !member.bot() && member.presence() == PlayerPresence.DISCONNECTED;
            String fullName = member.externalBotId() != null ? view.botName(member)
                : member.bot() ? I18n.format("ui.mchjong.bot.short", seat + 1) : RoomMembers.name(member.name());
            String name = settings.show(NAMES) ? fullName : "";
            if (botError != null) name = name.isEmpty() ? "!" : name + " !";
            String score = score(state, seat, settings, differences);
            if (view.freePlay() != null) score = settings.show(POINTS) ? TablePointDisplay.formatted(
                TablePointDisplay.displayedValue(state, seat, differences),
                TablePointDisplay.showDifference(state, seat, differences)) : "";
            int scoreClr = scoreColor(state, seat, differences, disconnected ? NEGATIVE : turn ? GOLD : MUTED);
            if (washizu != null && settings.show(ROLES)) {
                String roleKey = washizuRoleKey(seat);
                if (!roleKey.isEmpty()) {
                    String role = I18n.format(roleKey);
                    score = score.isEmpty() ? role : role + " " + score;
                }
            }
            if (!immersive && settings.show(STATUS)) {
                if (away) score = score.isEmpty() ? I18n.format("room.mchjong.away.short")
                    : score + "  " + I18n.format("room.mchjong.away.short");
                else if (disconnected) score = score.isEmpty() ? I18n.format("room.mchjong.disconnected.short")
                    : score + "  " + I18n.format("room.mchjong.disconnected.short");
            }
            var badge = settings.show(STATUS) ? seatBadge(view, seat) : null;
            if (immersive) {
                int side = TableBoard.side(seat, state.viewerSeat(), state.players());
                int immersiveClr = scoreColor(state, seat, differences, disconnected ? NEGATIVE : MUTED);
                String line = badge == null ? score : score.isEmpty() ? badge.text() : score + " " + badge.text();
                // Without a name, the plate shows what the display panel would otherwise tell.
                if (name.isEmpty() && !settings.faceViewer) name = line;
                if (immersiveSeat(member, side, name, line, badge != null && !differences && !disconnected ? badge.color() : immersiveClr,
                        turn, toolbarLeft, isFuriten, declared, washizu != null, away, disconnected))
                    details(view, state, seat, fullName, washizu != null, differences, botError);
                continue;
            }
            int x = 8 + seat * (w + 4), y = CARD_TOP;
            var groups = settings.show(MELDS) ? player.meldLayouts(seat) : List.<MeldLayout>of();
            int tileWidth = summaryTileWidth(groups, w - 10);
            int h = 22 + (groups.isEmpty() ? 0 : tileWidth == 0 ? 12 : 16);
            if (screen.hovering(x, y, w, h)) details(view, state, seat, fullName, washizu != null, differences, botError);
            groove(x, y, w, h, own, false);
            area(x, y, w, h);
            if (turn) outline(x - 1, y - 1, w + 2, h + 2, BRASS);
            int inset = settings.show(NAMES) ? 12 : 0;
            if (inset > 0) PlayerPortrait.draw(member, x + 5, y + 2, 10);
            text(name, x + 5 + inset, y + 3, w - 10 - inset, disconnected ? NEGATIVE : IVORY, true);
            int bar = declared ? Math.clamp(w - 14 - font.getStringWidth(score), 12, 24) : 0;
            int badgeW = badge != null && !declared ? Math.min(Math.max(w / 2 - 4, w - 14 - font.getStringWidth(score)), font.getStringWidth(badge.text())) : 0;
            int scoreLimit = w - 10 - (declared ? bar + 4 : badgeW > 0 ? badgeW + 4 : 0);
            fit(score, x + 5, y + 12, scoreLimit, scoreClr);
            if (badgeW > 0) fit(badge.text(), x + w - badgeW - 5, y + 12, badgeW, badge.color());
            if (declared) stick(x + w - bar - 5, y + 14, true, bar);
            if (!groups.isEmpty() && tileWidth == 0) {
                fit(I18n.format("ui.mchjong.meld_groups." + (groups.size() == 1 ? "one" : "other"), groups.size()),
                    x + 5, y + 23, w - 10, MUTED);
            } else if (!groups.isEmpty()) {
                var tiles = renderer.tileGui(player.variant());
                int left = x + 5;
                for (var group : groups) {
                    tiles.meld(group, left, y + 26, tileWidth, 0);
                    left += TileGui.meldWidth(group, tileWidth) + 2;
                }
            }
            if (isFuriten) {
                String label = I18n.format("ui.mchjong.furiten");
                int fW = Math.min(w, font.getStringWidth(label) + 8);
                int fY = y + h + 2;
                fit(label, x, fY + 2, fW, SEAL_TEXT);
                area(x, fY, fW, 12);
                if (screen.hovering(x, fY, fW, 12)) screen.hint(I18n.format("ui.mchjong.furiten_hint"));
            }
        }
    }

    /** The widest declared tiles that fit side by side, or 0 if not even small ones do. */
    static int summaryTileWidth(List<MeldLayout> groups, int available) {
        for (int size = 7; size >= 5; size--) {
            int width = -2;
            for (var group : groups) width += TileGui.meldWidth(group, size) + 2;
            if (width <= available) return size;
        }
        return 0;
    }

    /** The awaited discard, in a free place at the right edge. Adds its card to {@code occupied}. */
    void focus(TableView view, List<RiichiDrawReveal.Rect> occupied) {
        var renderer = screen.renderer;
        var settings = renderer.controller.settings;
        boolean immersive = renderer.controller.immersive();
        int focusTile = -1, focusSeat = -1;
        boolean declaration = false;
        if (view.riichi() != null && view.riichi().focus() != null) {
            focusTile = view.riichi().focus().tile();
            focusSeat = view.riichi().focus().seat();
            declaration = view.riichi().focus().declaration();
        } else if (view.scored() != null && view.scored().focus() >= 0) {
            focusTile = view.scored().focus();
            focusSeat = view.scored().turn();
            declaration = view.scored().robbableKong();
        }
        if (focusTile < 0) return;
        // Immersive, the river outlines the discard itself. A robbable declaration is not in the river.
        if (!((!immersive || declaration) && settings.show(FOCUS)) && settings.showRiver) return;
        String label = I18n.format("ui.mchjong.focus");
        boolean washizu = view.riichi() != null && view.riichi().washizu() != null;
        int limit = font.getStringWidth(label) + 27;
        if (washizu && !immersive) limit = Math.min(limit, screen.width / 4);
        int preferred = immersive ? (rightBottom > 0 ? rightBottom : renderer.top()) + 4
            : view.riichi() != null ? bottom() + 4 : cardsVisible ? CARDS_BOTTOM + 6 : areas.isEmpty() ? 4 : bottom() + 4;
        var bounds = TableStatusLayout.focus(screen.width - (immersive ? renderer.margin() : 0), screen.height,
            limit, 17, 4, preferred, occupied);
        if (bounds == null || bounds.width() < 22) return;
        int x = bounds.left(), y = bounds.top(), span = bounds.width();
        groove(x, y, span, 17, false, false);
        areas.add(bounds);
        occupied.add(bounds);
        fit(label, x + 4, y + 5, Math.max(1, span - 22), GOLD);
        var variant = MahjongVariant.valueOf(view.variant().toUpperCase(java.util.Locale.ROOT));
        renderer.tileGui(variant).tile(focusTile, x + span - 15, y + 1, 9, 1, false, TileDimensions.of(variant));
        if (screen.hovering(x, y, span, 17)) {
            String who = focusSeat >= 0 && focusSeat < view.members().size() ? screen.name(focusSeat) : "";
            screen.hint((who.isEmpty() ? label : who + "  " + label) + "\n" + screen.tileLabel(focusTile));
        }
    }

    static int leftSeatTop(TableRenderer renderer, boolean labels) {
        return renderer.top() + (labels ? Math.max(44, (int) (142 * renderer.scale())) : (int) (162 * renderer.scale()));
    }

    private boolean immersiveSeat(TableView.Member member, int side, String name, String score, int scoreColor,
                                  boolean turn, int toolbarLeft, boolean isFuriten, boolean declared, boolean washizu,
                                  boolean away, boolean disconnected) {
        var renderer = screen.renderer;
        int margin = renderer.margin(), top = renderer.top();
        boolean row = side == 0 || side == 2, labels = renderer.controller.settings.faceViewer && !score.isEmpty();
        boolean beside = washizu && side == 2;
        double scale = renderer.scale();
        int x = switch (side) {
            case 1 -> screen.width - margin - 34;
            case 2 -> Math.max(margin + (beside && declared ? 94 : 88), Math.min(screen.width / 2 - 54, toolbarLeft - 112));
            case 3 -> margin + 34;
            default -> margin + (int) (200 * scale);
        };
        int y = top + switch (side) {
            case 1 -> labels ? 28 : 30;
            case 2 -> 4;
            case 3 -> leftSeatTop(renderer, labels) - top;
            default -> (int) (626 * scale) - 16;
        };
        if (side == 2 && x + 16 > toolbarLeft) return false;
        PlayerPortrait.draw(member, row ? x : x - 8, y, 16);
        area(row ? x : x - 8, y, 16, 16);
        int available = side == 2 ? toolbarLeft - x - 22 : row ? 104 : 58;
        if (available < 12) return false;
        int scoreWidth = labels ? Math.min(font.getStringWidth(score), available - 6) : 0;
        String label = font.trimStringToWidth(name, Math.max(0, available - 6 - (row && labels ? scoreWidth + 4 : 0)));
        int nameWidth = font.getStringWidth(label);
        int width = Math.max(row ? 12 : 16, 6 + (row && labels && !label.isEmpty() ? nameWidth + 4 + scoreWidth : Math.max(nameWidth, scoreWidth)));
        int left = row ? x + 18 : x - width / 2, strip = row ? y + 3 : y + 18;
        int bottom = strip + (labels && !row ? 20 : 10);
        drawRect(left, strip, left + width, bottom, side == 0 ? 0xd85c2219 : 0xc80e2822);
        area(left, strip, width, bottom - strip);
        if (side == 0) ownRight = left + width;
        if (side == 1) rightBottom = bottom;
        font.drawStringWithShadow(label, left + 3, strip + 1, disconnected ? NEGATIVE : IVORY);
        if (labels) fit(score, row ? left + width - 3 - scoreWidth : left + 3, strip + (row ? 1 : 11), scoreWidth, scoreColor);
        if (turn) drawRect(left, bottom, left + width, bottom + 1, BRASS);
        if (disconnected) drawRect(left + width - 6, strip, left + width, strip + 6, NEGATIVE);
        else if (away) outline(left + width - 6, strip, 6, 6, MUTED);
        // Below the opposite plate of Washizu mahjong the glass hand starts immediately.
        int stickX = beside ? x - 19 : left + (width - 24) / 2;
        if (declared) stick(stickX, beside ? y + 7 : bottom + 3, true, beside ? 16 : 24);
        if (side == 0 && isFuriten) {
            String badgeText = I18n.format("ui.mchjong.furiten");
            int fW = font.getStringWidth(badgeText) + 8;
            int fX = declared && !washizu ? Math.max(left, stickX) + 28 : left, fY = washizu ? y - 12 : bottom + 2;
            fit(badgeText, fX, fY, fW, SEAL_TEXT);
            if (screen.hovering(fX, fY, fW, 12)) screen.hint(I18n.format("ui.mchjong.furiten_hint"));
        }
        return screen.hovering(left, strip, width, bottom - strip) || screen.hovering(row ? x : x - 8, y, 16, 16);
    }
}
