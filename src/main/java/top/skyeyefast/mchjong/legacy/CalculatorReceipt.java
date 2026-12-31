package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.gui.Gui.drawRect;
import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.*;

/** Native scoring contributions. The engine owns all award, payment and fu calculations. */
final class CalculatorReceipt {
    private record Row(String name, String awardKey, String value) {}
    private final CalculatorScreen screen;
    private final CalculatorInput input;
    private final List<Row> awards = new ArrayList<>(), fu = new ArrayList<>();
    private final List<Integer> concealed;
    private final List<Meld> melds;
    private final Integer winningTile;
    private final List<Integer> ura;
    private final List<String> summary = new ArrayList<>();
    private final int owner;
    private final String sourceText;
    private String grade;
    private String fuTotal;
    private boolean showFu;
    private int page, pages = 1;

    CalculatorReceipt(CalculatorScreen screen, CalculatorInput input, CalculatorScore score, FuBreakdown breakdown, NextHan next) {
        this.screen = screen;
        this.input = input;
        var setup = HandCalculators.get(input.variant()).orElseThrow().setup(input.rules());
        var facts = setup.constrain(input.situation(), input.melds()).values();
        owner = Math.max(0, CalculatorDraft.WINDS.indexOf(facts.get("seat_wind")));
        concealed = input.concealed().stream().sorted(Tile.ORDER).toList();
        melds = List.copyOf(input.melds());
        winningTile = input.winningTile() != null && !Tile.isFlower(input.winningTile()) ? input.winningTile() : null;
        int supplierIdx = CalculatorDraft.WINDS.indexOf(facts.get("discarder"));
        String supplier = supplierIdx >= 0 ? screen.text("seat", format("wind.mchjong." + CalculatorDraft.WINDS.get(supplierIdx))) : "";
        sourceText = source(input.variant(), facts.getOrDefault("method", "self_draw"), supplier);
        ura = "none".equals(facts.get("riichi")) ? List.of() : input.uraIndicators();
        if (!(score.nativeScore() instanceof HandScore riichi) || riichi.yakuman() == 0)
            summary.add(screen.scoreText(score));
        summary.add(screen.text("standings.gain", "+" + score.winnerGain()));
        if (next != null) summary.add(next(next));
        switch (score.nativeScore()) {
            case HandScore riichi -> riichi((RiichiRules) input.rules(), riichi, breakdown, facts);
            case McrHandScore mcr -> mcr.fans().forEach(fan -> {
                String id = fan.mixedKongPair() ? "mixed_kong_pair" : fan.id().toLowerCase(Locale.ROOT);
                String key = "mcr.mchjong.fan." + id;
                awards.add(new Row(format(key) + " ×" + fan.count(), key, Integer.toString(fan.points())));
            });
            case SichuanSettlement.Score sichuan -> {
                var rules = (SichuanRules) input.rules();
                if (sichuan.patterns().isEmpty()) {
                    awards.add(new Row(format("sichuan.mchjong.fan.basic"), "sichuan.mchjong.fan.basic", ""));
                }
                for (var fan : sichuan.patterns().stream().distinct().toList()) {
                    String id = fan == SichuanSettlement.Fan.ROOT && !rules.separateKongFan()
                        ? "root_with_kong" : fan.name().toLowerCase(Locale.ROOT);
                    String key = "sichuan.mchjong.fan." + id;
                    long count = sichuan.patterns().stream().filter(other -> other == fan).count();
                    awards.add(new Row(format(key), key, "×" + count));
                }
            }
            case TaiwanHandAnalyzer.Score taiwan -> taiwan.getAwards().forEach(this::taiwan);
            case TaiwanHandAnalyzer.FlowerScore flower -> {
                if (flower.getHandScore() != null) flower.getHandScore().getAwards().forEach(this::taiwan);
                taiwan(flower.getAward());
            }
            case HongKongHandScore hk -> hk.awards().forEach(a -> {
                String key = "hong_kong.mchjong.pattern." + a.id();
                awards.add(new Row(format(key), key, format("hong_kong.mchjong.faan", a.faan())));
            });
            case ZungJungHandScore zj -> {
                zj.awards().forEach(a -> {
                    String key = "zung_jung.mchjong.pattern." + a.id();
                    awards.add(new Row(format(key), key, zungJung(a.points())));
                });
                if (awards.isEmpty()) awards.add(new Row(format("zung_jung.mchjong.chicken_hand"), null, zungJung(zj.points())));
            }
            default -> throw new IllegalArgumentException("Unknown calculator score");
        }
    }

    private void riichi(RiichiRules rules, HandScore win, FuBreakdown breakdown, java.util.Map<String, String> facts) {
        grade = riichiGrade(win, owner == 0);
        int red = 0, north = 0, hidden = 0;
        if (win.yakuman() == 0 && win.dora() > 0) {
            var tiles = new ArrayList<>(concealed);
            if (winningTile != null) tiles.add(winningTile);
            for (var meld : melds) tiles.addAll(meld.tiles());
            tiles.addAll(input.norths());
            red = (int) tiles.stream().filter(Tile::red).count();
            north = input.norths().size();
            for (int id : ura) {
                int kind = Tile.doraAfter(Tile.kind(id), rules.sanma());
                hidden += (int) tiles.stream().filter(tile -> Tile.kind(tile) == kind).count();
            }
        }
        int round = Math.max(0, CalculatorDraft.WINDS.indexOf(facts.get("round_wind")));
        for (var row : ScoreAnnouncements.rows(win, win.dora() - red - north - hidden, red, north, hidden, owner, round)) {
            boolean isCustom = row.awardId() != null && row.awardId().contains(":");
            String key = row.translationKey();
            String name = isCustom ? custom(rules.yakuSelection(), row.awardId()) : format(key);
            awards.add(new Row(name, isCustom ? null : key, row.han() > 0 ? format("ui.mchjong.han", row.han()) : ""));
        }
        long honba = Long.parseLong(facts.getOrDefault("honba", "0")) * 100 * (rules.players() - 1);
        long pots = Long.parseLong(facts.getOrDefault("deposits", "0")) * 1000;
        if (honba > 0) summary.add(format("ui.mchjong.result_honba", honba));
        if (pots > 0) summary.add(format("ui.mchjong.result_deposits", pots));
        if (win.yakuman() > 0 || breakdown == null) return;
        for (var item : breakdown.items()) {
            String key = "calculator.mchjong.fu." + item.kind().name().toLowerCase(Locale.ROOT);
            fu.add(new Row(format(key), null, screen.text("fu", item.fu())));
        }
        fuTotal = breakdown.fu() > breakdown.raw()
            ? screen.text("fu.rounded", breakdown.raw(), breakdown.fu()) : screen.text("fu", breakdown.fu());
    }

    private static String source(MahjongVariant variant, String method, String supplier) {
        String key = variant.key();
        if ("self_draw".equals(method)) return format(switch (key) {
            case "riichi" -> "result.mchjong.tsumo";
            case "mcr" -> "mcr.mchjong.action.self_drawn";
            case "taiwan" -> "taiwan.mchjong.action.self_drawn";
            case "hong_kong" -> "hong_kong.mchjong.action.self_drawn";
            case "zung_jung" -> "zung_jung.mchjong.action.self_drawn";
            default -> "sichuan.mchjong.self_draw";
        });
        boolean discard = "discard".equals(method);
        return switch (key) {
            case "hong_kong" -> format(discard ? "hong_kong.mchjong.win_from_discard" : "hong_kong.mchjong.win_from_kong", supplier);
            case "zung_jung" -> format(discard ? "zung_jung.mchjong.win_from_discard" : "zung_jung.mchjong.win_from_kong", supplier);
            case "sichuan" -> discard ? format("calculator.mchjong.sichuan.discard_win", supplier)
                : format("sichuan.mchjong.robbing_kong") + (supplier.isEmpty() ? "" : "  " + supplier);
            case "mcr" -> format("mcr.mchjong.win_from", supplier);
            case "taiwan" -> format("taiwan.mchjong.win_from", supplier);
            default -> format("ui.mchjong.ron_from", supplier);
        };
    }

    /** Display a natural grade without changing the finite set of voice recording IDs. */
    static String naturalGrade(int yakuman) {
        if (yakuman > 6) return format("ui.mchjong.yakuman", yakuman);
        return format("score.mchjong.yakuman" + (yakuman == 1 ? "" : "_" + yakuman));
    }

    static String riichiGrade(HandScore score, boolean dealer) {
        if (score.yakuman() > 0) return naturalGrade(score.yakuman());
        String limit = ScoreAnnouncements.limit(score, dealer);
        return limit == null ? null : format(ScoreAnnouncements.SUBTITLES.get(limit));
    }

    static String next(NextHan next) {
        String value = next.limit() == null ? format("ui.mchjong.han_fu", next.han(), next.fu())
            : format(ScoreAnnouncements.SUBTITLES.get(next.limit()));
        return format("calculator.mchjong.next_han", value, next.gain());
    }

    private void taiwan(TaiwanHandAnalyzer.Award award) {
        String key = award.nativePattern() == null ? null
            : "taiwan.mchjong.pattern." + award.nativePattern().name().toLowerCase(Locale.ROOT);
        String name = key == null ? custom(((TaiwanRules) input.rules()).getYakuSelection(), award.id()) : format(key);
        awards.add(new Row(name, key, format("taiwan.mchjong.tai", award.tai())));
    }

    private static String custom(YakuSelection selection, String id) {
        var award = selection.find(id);
        return award == null ? id : award.name().get(Minecraft.getMinecraft().gameSettings.language);
    }

    static String zungJung(int points) {
        return format("zung_jung.mchjong.points." + (points == 1 ? "one" : "other"), points);
    }

    void keyTyped(int key) {
        if (key == Keyboard.KEY_TAB && !fu.isEmpty()) tab(!showFu);
        if (key == Keyboard.KEY_LEFT) page = Math.floorMod(page - 1, pages);
        if (key == Keyboard.KEY_RIGHT) page = (page + 1) % pages;
    }

    private void tab(boolean showFu) {
        this.showFu = showFu;
        page = 0;
    }

    void draw(int left, int span) {
        int top = Math.max(10, screen.height / 2 - 147);
        int bottom = screen.height - top - 19;
        int room = span;
        if (!fu.isEmpty()) {
            int tab = Math.min(80, span / 4);
            room -= 2 * tab + 6;
            screen.button(left + room + 4, top, tab, screen.text("details.yaku"), showFu ? Style.DOWN : Style.SELECTED, _ -> tab(false));
            screen.button(left + room + 6 + tab, top, tab, screen.text("details.fu"), showFu ? Style.SELECTED : Style.DOWN, _ -> tab(true));
        }
        centered(screen.text("details"), left + room / 2, top + 5, room, GOLD);
        int x = left + span;
        x = indicators(ura, "ui.mchjong.ura.short", x, top + 23);
        x = indicators(input.doraIndicators(), "ui.mchjong.dora.short", x, top + 23);
        var extras = input.flowers().isEmpty() ? input.norths() : input.flowers();
        x -= extras.size() * 11;
        TableScreen.line(extras, x, top + 23, extras.size() * 11, 11, input.variant());
        String seat = screen.text("seat", format("wind.mchjong." + CalculatorDraft.WINDS.get(owner)));
        centered(seat + "   " + sourceText, left + (x - left) / 2, top + 27, x - left - 3, IVORY);

        var def = ClientVariantDefinitions.get(input.variant());
        var layouts = melds.stream().map(m -> def.meldLayout(m, owner, true)).toList();
        int size = 18;
        while (size > 8 && handPixelWidth(layouts, size) > span - 6) size--;
        int totalW = handPixelWidth(layouts, size);
        int sep = Math.max(3, size / 3);
        int hx = left + Math.max(0, (span - totalW) / 2);
        int hy = top + 43;
        int tileH = size * 3 / 2;
        for (int tile : concealed) {
            TableScreen.tile(tile, hx, hy, size, input.variant());
            hx += size;
        }
        if (winningTile != null) {
            hx += sep;
            TableScreen.tile(winningTile, hx, hy, size, input.variant());
            drawRect(hx, hy + tileH + 1, hx + size - 1, hy + tileH + 2, GOLD);
            hx += size;
        }
        for (var layout : layouts) {
            hx += sep;
            hx = SeatTiles.drawMeld(layout, hx, hy, size, input.variant());
        }

        int y = hy + tileH + 6;
        int h = bottom - 5 - y, split = left + span * 3 / 5;
        receipt(left, y, span, h);
        drawRect(split, y + 7, split + 1, y + h - 7, 0xffb4a684);
        rows(left + 7, y + 6, split - left - 14, h - 12);
        total(split + 5, y + 4, left + span - split - 10, h - 8);
        screen.button(left + (span - 120) / 2, bottom, 120, format("gui.back"), Style.PRIMARY, _ -> screen.closePage());
    }

    private int handPixelWidth(List<MeldLayout> layouts, int size) {
        int sep = Math.max(3, size / 3);
        int w = concealed.size() * size;
        if (winningTile != null) w += (w > 0 ? sep : 0) + size;
        for (var layout : layouts) w += (w > 0 ? sep : 0) + SeatTiles.meldWidth(layout, size);
        return w;
    }

    private int indicators(List<Integer> tiles, String label, int right, int y) {
        if (tiles.isEmpty()) return right;
        int x = right - tiles.size() * 11;
        TableScreen.line(tiles, x, y, tiles.size() * 11, 11, input.variant());
        centered(format(label), x - 15, y + 4, 26, MUTED);
        return x - 30;
    }

    private void rows(int x, int y, int w, int h) {
        var rows = showFu ? fu : awards;
        if (rows.isEmpty()) return;
        if (rows.size() * 12 > h) h -= 22;
        int visible = Math.max(1, h / 12);
        pages = Math.ceilDiv(rows.size(), visible);
        page = Math.min(page, pages - 1);
        if (pages > 1) {
            int arrows = y + h + 2;
            iconButton(x, arrows, 22, 19, Icon.LEFT, Style.TILE,
                screen.hit(x, arrows, 22, 19, _ -> keyTyped(Keyboard.KEY_LEFT)));
            iconButton(x + w - 22, arrows, 22, 19, Icon.RIGHT, Style.TILE,
                screen.hit(x + w - 22, arrows, 22, 19, _ -> keyTyped(Keyboard.KEY_RIGHT)));
            centered((page + 1) + " / " + pages, x + w / 2, arrows + 5, w - 48, INK);
        }
        var font = Minecraft.getMinecraft().fontRenderer;
        boolean showMarks = screen.showExplanationMarks();
        int start = page * visible, count = Math.min(visible, rows.size() - start);
        int step = Math.min(17, h / count);
        y += (h - step * count) / 2;
        for (int i = 0; i < count; i++) {
            var row = rows.get(start + i);
            int baseline = y + step * i + (step - 8) / 2;
            var topic = RuleHelp.award(row.awardKey());
            boolean hasHelp = topic != null;
            boolean mark = hasHelp && showMarks;
            int valW = font.getStringWidth(row.value());
            int end = x + w - valW;
            int room = Math.max(0, end - x - 6 - (mark ? 10 : 0));
            String name = font.trimStringToWidth(row.name(), room);
            font.drawString(name, x, baseline, INK);
            int leaderStart = x + font.getStringWidth(name) + 3;
            if (mark) {
                font.drawString("?", leaderStart, baseline, 0xff8a7a62);
                leaderStart += 10;
            }
            for (int dot = leaderStart; dot < end - 2; dot += 3)
                drawRect(dot, baseline + 6, dot + 1, baseline + 7, 0xffab9c7d);
            font.drawString(row.value(), end, baseline, INK);
            if (hasHelp) {
                String hoverText = RuleHelp.hover(row.name(), row.awardKey());
                var tipLines = font.listFormattedStringToWidth(hoverText, Math.min(220, Math.max(120, screen.width / 2)));
                boolean hovered = screen.hit(x, baseline - 2, w, 12,
                    _ -> screen.openHelp(row.name(), topic.description(true), topic));
                if (hovered) screen.tipLines(tipLines);
            } else if (!name.equals(row.name())) {
                screen.tip(x, baseline - 2, w, 12, List.of(row.name(), row.value()));
            }
        }
    }

    private void total(int x, int y, int w, int h) {
        int stamp = grade == null ? 0 : Math.min(50, Math.max(0, h - summary.size() * 13));
        y += (h - stamp - summary.size() * 13) / 2;
        if (stamp > 0) seal(grade, x + w / 2, y + stamp / 2, w, stamp);
        y += stamp;
        for (int i = 0; i < summary.size(); i++) {
            String text = showFu && i == 0 ? fuTotal : summary.get(i);
            centered(text, x + w / 2, y + 2, w, INK);
            if (Minecraft.getMinecraft().fontRenderer.getStringWidth(text) > w) screen.tip(x, y, w, 13, List.of(text));
            y += 13;
        }
    }
}
