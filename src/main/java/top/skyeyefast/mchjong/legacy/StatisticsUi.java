package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.YakuCatalog;
import top.skyeyefast.mchjong.engine.YakuSet;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.engine.stats.PlayerStatistics;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

/** Shared labels, pixel charts, and profile sections used by StatisticsScreen and LobbyProfile. */
final class StatisticsUi {
    record Group(MahjongVariant variant, int players) {}
    private record Cell(String label, String value, int color) {}

    static final int FRAME_COLOR = 0xff3e6b5c;
    static final int EMPTY_RING = 0xff1b433a;

    static final List<Group> GROUPS = MahjongVariant.values().stream()
        .filter(VariantDefinitions::keepsRecords)
        .flatMap(v -> VariantDefinitions.seatCounts(v).reversed().stream().map(n -> new Group(v, n)))
        .toList();

    private StatisticsUi() {}

    static String groupLabel(Group g) {
        return g.variant() == MahjongVariant.RIICHI
            ? I18n.format("profile.mchjong.riichi_players", g.players())
            : I18n.format("variant.mchjong." + g.variant().key());
    }

    static String term(String name, MahjongVariant variant) {
        String key = "profile.mchjong." + name + "." + variant.key();
        return I18n.format(I18n.hasKey(key) ? key : "profile.mchjong." + name + ".mcr");
    }

    static String requirement(LeaderboardView.Category category, MahjongVariant variant) {
        return switch (category) {
            case AVERAGE_PLACEMENT, FIRST_PLACE_RATE -> I18n.format("leaderboard.mchjong.requirement.matches", 10);
            case WIN_RATE -> {
                String key = "leaderboard.mchjong.requirement.hands." + variant.key();
                yield I18n.format(I18n.hasKey(key) ? key : "leaderboard.mchjong.requirement.hands.mcr", 100);
            }
            default -> "";
        };
    }

    static String selfDraw(MahjongVariant variant) {
        return I18n.format(variant == MahjongVariant.RIICHI ? "result.mchjong.tsumo" : "sichuan.mchjong.self_draw");
    }

    static String discardWin(MahjongVariant variant) {
        return I18n.format(switch (variant.key()) {
            case "riichi" -> "result.mchjong.ron";
            case "taiwan" -> "profile.mchjong.discard_win.taiwan";
            case "hong_kong" -> "hong_kong.mchjong.discard_win";
            default -> "sichuan.mchjong.discard_win";
        });
    }

    static String resolveCustomName(YakuSet.Text custom, String language) {
        if (custom == null) return null;
        String text = custom.get(language);
        return text != null && !text.isEmpty() ? text : null;
    }

    static String patternKey(MahjongVariant variant, String id) {
        return switch (variant.key()) {
            case "riichi" -> id.startsWith("mchjong:riichi/")
                ? "yaku.mchjong." + id.substring("mchjong:riichi/".length())
                : YakuCatalog.translationKey(id);
            case "mcr" -> "mcr.mchjong.fan." + id;
            case "sichuan" -> "sichuan.mchjong.fan." + id;
            case "taiwan" -> id.startsWith("mchjong:taiwan/")
                ? "taiwan.mchjong.pattern." + id.substring("mchjong:taiwan/".length())
                : id;
            case "hong_kong" -> "hong_kong.mchjong.pattern." + id;
            case "zung_jung" -> "zung_jung.mchjong.pattern." + id;
            default -> id;
        };
    }

    static String patternName(MahjongVariant variant, String id, YakuSet.Text custom, String language) {
        String resolved = resolveCustomName(custom, language);
        if (resolved != null) return resolved;
        String key = patternKey(variant, id);
        return I18n.hasKey(key) ? I18n.format(key) : id;
    }

    static String patternName(MahjongVariant variant, PlayerStatistics.PatternCount pattern, String language) {
        return patternName(variant, pattern.id(), pattern.customName(), language);
    }

    static String bestWinLabel(MahjongVariant variant, MatchSummary.BestWin best) {
        return switch (variant.key()) {
            case "riichi" -> {
                if (best.yakuman() > 0) {
                    yield best.yakuman() == 1 ? I18n.format("score.mchjong.yakuman")
                        : best.yakuman() <= 6 ? I18n.format("score.mchjong.yakuman_" + best.yakuman())
                        : I18n.format("score.mchjong.yakuman") + " ×" + best.yakuman();
                }
                yield I18n.format("ui.mchjong.han_fu", best.han(), best.fu());
            }
            case "mcr" -> I18n.format("mcr.mchjong.total_fan", best.fan());
            case "sichuan" -> I18n.format("sichuan.mchjong.fan_value", best.fan(), best.fanValue());
            case "taiwan" -> I18n.format("taiwan.mchjong.tai", best.tai());
            case "hong_kong" -> I18n.format("hong_kong.mchjong.faan", best.fan());
            case "zung_jung" -> I18n.format(best.fan() == 1 ? "zung_jung.mchjong.points.one" : "zung_jung.mchjong.points.other", best.fan());
            default -> "";
        };
    }

    static String categoryLabel(LeaderboardView.Category category, MahjongVariant variant) {
        return switch (category) {
            case MATCHES -> I18n.format("profile.mchjong.matches_label");
            case AVERAGE_PLACEMENT -> I18n.format("profile.mchjong.average_placement");
            case FIRST_PLACE_RATE -> I18n.format("profile.mchjong.first_place_rate");
            case WIN_RATE -> term("win_rate", variant);
            case BEST_WIN -> term("best_win", variant);
        };
    }

    static String categoryValue(LeaderboardView.Category category, double value) {
        return switch (category) {
            case MATCHES, BEST_WIN -> Double.isFinite(value) ? Long.toString(Math.round(value)) : "—";
            case AVERAGE_PLACEMENT -> decimal(value, 2);
            case FIRST_PLACE_RATE, WIN_RATE -> percent(value);
        };
    }

    static String decimal(double value, int digits) {
        return Double.isNaN(value) || Double.isInfinite(value) ? "—" : String.format(Locale.ROOT, "%." + digits + "f", value);
    }

    static String percent(double fraction) {
        return Double.isNaN(fraction) || Double.isInfinite(fraction) ? "—" : String.format(Locale.ROOT, "%.1f%%", fraction * 100);
    }

    static String matchesLabel(int count) {
        return I18n.format("profile.mchjong.matches." + (count == 1 ? "one" : "other"), count);
    }

    static String windowLabel(PlayerStatistics.Window window) {
        return I18n.format("profile.mchjong.window." + window.name().toLowerCase(Locale.ROOT));
    }

    static int fade(int argb, float alpha) {
        float clamped = Math.clamp(alpha, 0f, 1f);
        int baseAlpha = (argb >>> 24) & 0xff;
        int outAlpha = Math.round(baseAlpha * clamped);
        return (outAlpha << 24) | (argb & 0x00ffffff);
    }

    static float easeOut(float t) {
        float inv = 1f - Math.clamp(t, 0f, 1f);
        return 1f - inv * inv * inv;
    }

    static float progress(long startMs, long durationMs) {
        if (durationMs <= 0) return 1f;
        long elapsed = Minecraft.getSystemTime() - startMs;
        return Math.clamp(elapsed / (float) durationMs, 0f, 1f);
    }

    static int mix(int a, int b, float ratio) {
        float t = Math.clamp(ratio, 0f, 1f);
        int aA = (a >>> 24) & 0xff, aR = (a >>> 16) & 0xff, aG = (a >>> 8) & 0xff, aB = a & 0xff;
        int bA = (b >>> 24) & 0xff, bR = (b >>> 16) & 0xff, bG = (b >>> 8) & 0xff, bB = b & 0xff;
        int rA = Math.round(aA + (bA - aA) * t);
        int rR = Math.round(aR + (bR - aR) * t);
        int rG = Math.round(aG + (bG - aG) * t);
        int rB = Math.round(aB + (bB - aB) * t);
        return (rA << 24) | (rR << 16) | (rG << 8) | rB;
    }

    static void beginScissor(Minecraft mc, int x1, int y1, int x2, int y2) {
        var res = new ScaledResolution(mc);
        int sf = res.getScaleFactor();
        int left = Math.max(0, x1 * sf);
        int right = Math.max(left, x2 * sf);
        int top = y1 * sf;
        int bottom = Math.max(top, y2 * sf);
        int sy = Math.max(0, mc.displayHeight - bottom);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(left, sy, right - left, Math.max(0, bottom - top));
    }

    static void endScissor() {
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    static int drawBig(FontRenderer font, String text, int x, int y, int color, int scale, int align) {
        int rawWidth = font.getStringWidth(text);
        int scaledWidth = rawWidth * scale;
        int drawX = switch (align) {
            case 0 -> x - scaledWidth / 2;
            case 1 -> x - scaledWidth;
            default -> x;
        };
        if (((color >>> 24) & 0xff) <= 3) return scaledWidth;
        GlStateManager.pushMatrix();
        GlStateManager.translate(drawX, y, 0);
        if (scale != 1) GlStateManager.scale(scale, scale, 1);
        font.drawStringWithShadow(text, 0, 0, color);
        GlStateManager.popMatrix();
        return scaledWidth;
    }

    static void drawTrimmed(FontRenderer font, String text, int x, int y, int maxWidth, int color, boolean shadow) {
        if (maxWidth <= 0 || text == null || text.isEmpty() || ((color >>> 24) & 0xff) <= 3) return;
        String shown = text;
        if (font.getStringWidth(shown) > maxWidth) {
            int ellipsis = font.getStringWidth("…");
            if (maxWidth < ellipsis) return;
            shown = font.trimStringToWidth(shown, maxWidth - ellipsis) + "…";
        }
        font.drawString(shown, x, y, color, shadow);
    }

    static void drawLine(int x0, int y0, int x1, int y1, int color) {
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0), sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1, error = dx + dy;
        while (true) {
            Gui.drawRect(x0, y0, x0 + 2, y0 + 2, color);
            if (x0 == x1 && y0 == y1) return;
            int twice = 2 * error;
            if (twice >= dy) { error += dy; x0 += sx; }
            if (twice <= dx) { error += dx; y0 += sy; }
        }
    }

    private static int rowY(int rank, int players, int height) {
        return players <= 1 ? height / 2 : 3 + (rank - 1) * (height - 6) / (players - 1);
    }

    static void drawTrend(List<PlayerStatistics.Placement> placements, int players, int x, int y, int width, int height, float reveal) {
        for (int rank = 1; rank <= players; rank++) {
            int ry = y + rowY(rank, players, height);
            Gui.drawRect(x, ry, x + width, ry + 1, fade(FRAME_COLOR, 0.6f));
        }
        if (placements.isEmpty()) return;
        int count = placements.size();
        int shown = Math.max(1, Math.round(count * Math.clamp(reveal, 0f, 1f)));
        int step = count == 1 ? 0 : (width - 6) / (count - 1);
        int prevX = -1, prevY = -1;
        for (int i = 0; i < shown; i++) {
            int rank = Math.clamp(placements.get(i).rank(), 1, players);
            int px = x + 2 + i * step;
            int py = y + rowY(rank, players, height) - 1;
            if (prevX >= 0) drawLine(prevX, prevY, px, py, fade(GOLD, 0.8f));
            prevX = px;
            prevY = py;
        }
        for (int i = 0; i < shown; i++) {
            int rank = Math.clamp(placements.get(i).rank(), 1, players);
            int px = x + 2 + i * step;
            int py = y + rowY(rank, players, height) - 1;
            Gui.drawRect(px - 1, py - 1, px + 3, py + 3, INPUT);
            Gui.drawRect(px, py, px + 2, py + 2, rankColor(rank));
        }
    }

    static void drawDonut(int cx, int cy, int radius, int thickness, double share, int first, int second, float reveal) {
        boolean empty = Double.isNaN(share) || Double.isInfinite(share);
        double split = empty ? 0.0 : Math.clamp(share, 0.0, 1.0) * Math.PI * 2.0;
        double end = Math.PI * 2.0 * Math.clamp(reveal, 0f, 1f);
        int inner = radius - thickness;
        for (int dy = -radius; dy < radius; dy++) {
            int runStart = 0, runColor = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                int color = 0;
                if (dx < radius) {
                    double px = dx + 0.5, py = dy + 0.5;
                    double distance = Math.sqrt(px * px + py * py);
                    double angle = Math.atan2(px, -py);
                    if (angle < 0) angle += Math.PI * 2.0;
                    if (distance <= radius && distance >= inner && angle <= end) {
                        color = empty ? EMPTY_RING : (angle < split ? first : second);
                    }
                }
                if (color != runColor) {
                    if (runColor != 0) Gui.drawRect(cx + runStart, cy + dy, cx + dx, cy + dy + 1, runColor);
                    runStart = dx;
                    runColor = color;
                }
            }
        }
    }

    /** Draws the active profile section body and returns its total height in scaled pixels. */
    static int drawProfileBody(FontRenderer font, Group group, PlayerStatistics s, int section,
                               int x, int y, int width, long changedMs, String language) {
        if (s == null || s.matches() == 0) {
            centered(I18n.format("profile.mchjong.no_data"), x + width / 2, y + 8, width, MUTED);
            return 24;
        }
        return switch (section) {
            case 0 -> results(font, group, s, x, y, width, changedMs) - y;
            case 1 -> play(font, group, s, x, y, width, changedMs) - y;
            default -> patterns(font, group, s, x, y, width, changedMs, language) - y;
        };
    }

    private static float enter(long changedMs, int index) {
        return progress(changedMs + index * 40L, 180L);
    }

    private static int results(FontRenderer font, Group group, PlayerStatistics s, int x, int y, int width, long changedMs) {
        var cells = List.of(
            new Cell(I18n.format("profile.mchjong.matches_label"), Integer.toString(s.matches()), IVORY),
            new Cell(I18n.format("profile.mchjong.average_placement"),
                s.completeMatches() == 0 ? "—" : decimal(s.averagePlacement(), 2), GOLD),
            new Cell(I18n.format("profile.mchjong.first_place_rate"),
                s.completeMatches() == 0 ? "—" : percent(s.firstPlaceRate()), rankColor(1)));
        y = cells(font, cells, x, y, width, 3, 0, changedMs) + 8;
        boolean wide = width >= 380;
        int colWidth = wide ? (width - 12) / 2 : width;
        int placementsTop = y;
        drawTrimmed(font, I18n.format("profile.mchjong.placement_distribution"), x, y + 2, colWidth, GOLD, true);
        int barY = y + 14;
        int max = s.placementCounts().stream().mapToInt(Integer::intValue).max().orElse(0);
        for (int rank = 1; rank <= s.placementCounts().size(); rank++) {
            int count = s.placementCounts().get(rank - 1);
            float e = enter(changedMs, 3 + rank);
            drawBig(font, Integer.toString(rank), x + 10, barY + 4, rankColor(rank), 2, 0);
            int barX = x + 30;
            int barMax = Math.max(12, colWidth - 30 - 92);
            int length = max == 0 ? 0 : Math.round((barMax - 2) * count / (float) max * easeOut(e));
            groove(barX, barY + 5, barMax, 14, false, false);
            if (length > 0) Gui.drawRect(barX + 1, barY + 6, barX + 1 + length, barY + 18, rankColor(rank));
            double share = s.completeMatches() == 0 ? 0 : count / (double) s.completeMatches();
            drawTrimmed(font, percent(share) + "  (" + count + ")", barX + barMax + 6, barY + 8, 86, IVORY, false);
            barY += 27;
        }
        int trendX = wide ? x + colWidth + 12 : x;
        int trendY = wide ? placementsTop : barY + 6;
        drawTrimmed(font, I18n.format("profile.mchjong.trend"), trendX, trendY + 2, colWidth, GOLD, true);
        int chartHeight = Math.max(60, 27 * s.placementCounts().size() - 8);
        Gui.drawRect(trendX, trendY + 14, trendX + colWidth, trendY + 18 + chartHeight, INPUT);
        outline(trendX, trendY + 14, colWidth, chartHeight + 4, FRAME_COLOR);
        for (int rank = 1; rank <= group.players(); rank++) {
            int ry = trendY + 16 + rowY(rank, group.players(), chartHeight);
            font.drawString(Integer.toString(rank), trendX + 3, ry - 4, rankColor(rank), false);
        }
        drawTrend(s.placements(), group.players(), trendX + 14, trendY + 16, Math.max(10, colWidth - 20), chartHeight,
            easeOut(progress(changedMs + 150L, 600L)));
        return Math.max(barY, trendY + 20 + chartHeight);
    }

    private static int play(FontRenderer font, Group group, PlayerStatistics s, int x, int y, int width, long changedMs) {
        var variant = group.variant();
        var cells = new ArrayList<Cell>();
        cells.add(new Cell(term("win_rate", variant), percent(s.winRate()), POSITIVE));
        cells.add(new Cell(term("deal_in_rate", variant), percent(s.dealInRate()), NEGATIVE));
        if (variant == MahjongVariant.RIICHI)
            cells.add(new Cell(I18n.format("profile.mchjong.riichi_rate"), percent(s.riichiRate()), GOLD));
        cells.add(new Cell(I18n.format("profile.mchjong.call_rate"), percent(s.callRate()), IVORY));
        cells.add(new Cell(term("average_win", variant), decimal(s.averageWinPoints(), 0), POSITIVE));
        cells.add(new Cell(term("average_deal_in", variant), decimal(s.averageDealInPoints(), 0), NEGATIVE));
        if (!Double.isNaN(s.readyAtDrawRate()))
            cells.add(new Cell(I18n.format("profile.mchjong.ready_at_draw"), percent(s.readyAtDrawRate()), IVORY));
        boolean wide = width >= 380;
        int ringSpace = wide ? 132 : 0;
        int bottom = cells(font, cells, x, y, width - ringSpace, wide ? 3 : 2, 0, changedMs);
        int ringX = wide ? x + width - ringSpace + 12 : x;
        int ringY = wide ? y : bottom + 10;
        drawTrimmed(font, term("win_method", variant), ringX, ringY + 2, 120, GOLD, true);
        int cx = ringX + 34, cy = ringY + 50;
        drawDonut(cx, cy, 30, 10, s.selfDrawShare(), GOLD, rankColor(2),
            easeOut(progress(changedMs + 100L, 500L)));
        int legendX = ringX + 72;
        Gui.drawRect(legendX, cy - 16, legendX + 6, cy - 10, GOLD);
        drawTrimmed(font, selfDraw(variant), legendX + 9, cy - 17, 50, IVORY, false);
        font.drawString(percent(s.selfDrawShare()), legendX + 9, cy - 7, MUTED, false);
        Gui.drawRect(legendX, cy + 6, legendX + 6, cy + 12, rankColor(2));
        drawTrimmed(font, discardWin(variant), legendX + 9, cy + 5, 50, IVORY, false);
        font.drawString(percent(Double.isNaN(s.selfDrawShare()) ? Double.NaN : 1.0 - s.selfDrawShare()),
            legendX + 9, cy + 15, MUTED, false);
        return Math.max(bottom, cy + 34);
    }

    private static int patterns(FontRenderer font, Group group, PlayerStatistics s, int x, int y, int width,
                                long changedMs, String language) {
        var variant = group.variant();
        boolean wide = width >= 380;
        int listWidth = wide ? width * 3 / 5 : width;
        drawTrimmed(font, term("patterns", variant), x, y + 2, listWidth, GOLD, true);
        int rowY = y + 14;
        int max = s.topPatterns().stream().mapToInt(PlayerStatistics.PatternCount::count).max().orElse(1);
        for (int i = 0; i < s.topPatterns().size(); i++) {
            var pattern = s.topPatterns().get(i);
            float e = enter(changedMs, i);
            float alpha = Math.clamp(e, 0f, 1f);
            if (alpha > 0.03f) {
                int ox = Math.round((1f - easeOut(e)) * 20f);
                GlStateManager.pushMatrix();
                GlStateManager.translate(ox, 0, 0);
                Gui.drawRect(x, rowY, x + listWidth, rowY + 18, fade(INPUT, alpha * 0.7f));
                outline(x, rowY, listWidth, 18, fade(FRAME_COLOR, alpha));
                int share = Math.round((listWidth - 2) * pattern.count() / (float) max);
                if (share > 0) Gui.drawRect(x + 1, rowY + 1, x + 1 + share, rowY + 17, fade(mix(INPUT, GOLD, 0.22f), alpha));
                String count = "×" + pattern.count();
                int cw = font.getStringWidth(count);
                drawTrimmed(font, patternName(variant, pattern, language), x + 8, rowY + 5, listWidth - 24 - cw, fade(IVORY, alpha), false);
                font.drawString(count, x + listWidth - 8 - cw, rowY + 5, fade(GOLD, alpha), false);
                GlStateManager.popMatrix();
            }
            rowY += 20;
        }
        if (s.topPatterns().isEmpty()) {
            drawTrimmed(font, I18n.format("profile.mchjong.no_wins"), x, rowY + 2, listWidth, MUTED, false);
            rowY += 14;
        }
        int cardX = wide ? x + listWidth + 12 : x;
        int cardY = wide ? y : rowY + 8;
        int cardWidth = wide ? width - listWidth - 12 : width;
        drawTrimmed(font, term("best_win", variant), cardX, cardY + 2, cardWidth, GOLD, true);
        var best = s.bestWin();
        if (best == null) return Math.max(rowY, cardY + 28);
        int cardTop = cardY + 14;
        int lines = Math.min(6, best.patterns().size());
        int cardHeight = 52 + lines * 11;
        groove(cardX, cardTop, cardWidth, cardHeight, false, false);
        int ptsScale = font.getStringWidth(Long.toString(best.points())) * 3 + 24 <= cardWidth ? 3 : 2;
        drawBig(font, Long.toString(best.points()), cardX + 12, cardTop + (ptsScale == 3 ? 8 : 14), GOLD, ptsScale, -1);
        drawTrimmed(font, bestWinLabel(variant, best), cardX + 12, cardTop + 40, cardWidth - 20, MUTED, false);
        for (int i = 0; i < lines; i++) {
            String id = best.patterns().get(i);
            drawTrimmed(font, patternName(variant, id, best.customPatternNames().get(id), language),
                cardX + 14, cardTop + 52 + i * 11, cardWidth - 22, IVORY, false);
        }
        return Math.max(rowY, cardTop + cardHeight + 4);
    }

    private static int cells(FontRenderer font, List<Cell> cells, int x, int y, int width,
                             int columns, int firstIndex, long changedMs) {
        int cellWidth = Math.max(1, (width - 12) / columns);
        int cellHeight = 36;
        int rows = (cells.size() + columns - 1) / columns;
        groove(x, y, width, rows * cellHeight + 8, false, false);
        for (int i = 0; i < cells.size(); i++) {
            var cell = cells.get(i);
            float e = enter(changedMs, firstIndex + i);
            float alpha = Math.clamp(e, 0f, 1f);
            if (alpha <= 0.03f) continue;
            int cx = x + 8 + (i % columns) * cellWidth;
            int cy = y + 6 + (i / columns) * cellHeight;
            int ox = Math.round((1f - easeOut(e)) * 16f);
            GlStateManager.pushMatrix();
            GlStateManager.translate(ox, 0, 0);
            drawTrimmed(font, cell.label(), cx, cy, cellWidth - 10, fade(MUTED, alpha), true);
            int scale = font.getStringWidth(cell.value()) * 2 <= cellWidth - 10 ? 2 : 1;
            drawBig(font, cell.value(), cx, cy + (scale == 2 ? 12 : 16), fade(cell.color(), alpha), scale, -1);
            GlStateManager.popMatrix();
        }
        return y + rows * cellHeight + 8;
    }
}
