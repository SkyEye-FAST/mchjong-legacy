package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.stats.PlayerStatistics;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.legacy.LobbyUi.Choice;

final class LobbyProfile extends Gui {
    private record Group(MahjongVariant variant, int players) {
        String name() {
            return variant == MahjongVariant.RIICHI ? format("profile.mchjong.riichi_players", players)
                : format("variant.mchjong." + variant.key());
        }
    }

    private final RoomLobby ui;
    private final ProfileView view;
    private final TableView.Member player;
    private final Runnable close;
    private final List<Group> groups = new ArrayList<>();
    private Group group;
    private PlayerStatistics.Window window = PlayerStatistics.Window.ALL;
    private int section, first, limit;

    LobbyProfile(RoomLobby ui, ProfileView view, TableView.Member player, Runnable close) {
        this.ui = ui;
        this.view = view;
        this.player = player;
        this.close = close;
        for (var variant : MahjongVariant.values()) {
            if (VariantDefinitions.keepsRecords(variant))
                for (int count : VariantDefinitions.seatCounts(variant).reversed()) groups.add(new Group(variant, count));
        }
        group = view.entries().isEmpty() ? groups.getFirst()
            : new Group(view.entries().getFirst().variant(), view.entries().getFirst().players());
    }

    void draw() {
        int span = Math.min(580, ui.screen.width - 40), height = Math.min(ui.screen.height - 16, 360);
        int x = (ui.screen.width - span) / 2, top = (ui.screen.height - height) / 2, footer = top + height - 32;
        panel(x - 12, top, span + 24, height);
        ui.portrait(player, x + 1, top + 12, 26);
        ui.large(view.name(), x + 36, top + 12, IVORY);
        ui.text(format("profile.mchjong.matches." + (view.totalMatches() == 1 ? "one" : "other"), view.totalMatches()),
            x + 36, top + 31, span - 36, LobbyUi.MUTED);
        int y = top + 52, half = (span - 4) / 2, third = (span - 8) / 3;
        var variants = new ArrayList<Choice>();
        for (var g : groups) variants.add(new Choice(g.name(), () -> { group = g; first = 0; }));
        ui.dropdown(x, y, half, 18, group.name(), variants);
        var windows = new ArrayList<Choice>();
        for (var w : PlayerStatistics.Window.values())
            windows.add(new Choice(windowName(w), () -> { window = w; first = 0; }));
        ui.dropdown(x + half + 4, y, span - half - 4, 18, windowName(window), windows);
        String[] titles = {format("profile.mchjong.section.results"), format("profile.mchjong.section.play"), term("patterns")};
        for (int i = 0; i < titles.length; i++) {
            int tab = i;
            ui.control(x + i * (third + 4), y + 22, third, 18, titles[i], section == i ? Style.SELECTED : Style.DOWN,
                () -> { section = tab; first = 0; });
        }
        PlayerStatistics s = view.entries().stream().filter(e -> e.variant() == group.variant() && e.players() == group.players()
            && e.window() == window).map(ProfileView.Entry::statistics).findFirst().orElse(null);
        y += 48;
        limit = 0;
        if (s == null) ui.text(format("profile.mchjong.no_data"), x, y + 8, span, LobbyUi.MUTED);
        else if (section == 0) results(s, x, y, span);
        else if (section == 1) play(s, x, y, span);
        else patterns(s, x, y, span, footer - y - 4);
        ui.control(x + span - 100, footer, 100, 20, format("gui.back"), Style.TILE, close);
    }

    private void results(PlayerStatistics s, int x, int y, int span) {
        int step = (span + 4) / 3;
        cell(x, y, step - 4, format("profile.mchjong.matches_label"), Integer.toString(s.matches()));
        cell(x + step, y, step - 4, format("profile.mchjong.average_placement"),
            s.completeMatches() == 0 ? "—" : String.format(Locale.ROOT, "%.2f", s.averagePlacement()));
        cell(x + 2 * step, y, step - 4, format("profile.mchjong.first_place_rate"),
            s.completeMatches() == 0 ? "—" : percent(s.firstPlaceRate()));
        int middle = x + span / 2;
        ui.text(format("profile.mchjong.placement_distribution"), x, y + 36, span / 2 - 4, IVORY);
        ui.text(format("profile.mchjong.trend"), middle + 4, y + 36, span / 2 - 4, IVORY);
        for (int rank = 0; rank < group.players(); rank++) {
            int line = y + 50 + rank * 10;
            int count = s.placementCounts().get(rank);
            ui.text("#" + (rank + 1), x, line, 20, LobbyUi.MUTED);
            drawRect(x + 20, line + 1, middle - 34, line + 7, 0xff163a32);
            int bar = (span / 2 - 54) * count / Math.max(1, s.completeMatches());
            if (bar > 0) drawRect(x + 20, line + 1, x + 20 + bar, line + 7, GOLD);
            ui.text(Integer.toString(count), middle - 30, line, 28, IVORY);
        }
        var points = s.placements();
        for (int i = 0; i < points.size(); i++) {
            int px = middle + 6 + (span / 2 - 12) * i / Math.max(1, points.size() - 1);
            int py = y + 52 + (points.get(i).rank() - 1) * 30 / (group.players() - 1);
            drawRect(px - 1, py - 1, px + 2, py + 2, GOLD);
        }
    }

    private void play(PlayerStatistics s, int x, int y, int span) {
        int step = (span + 4) / 3;
        cell(x, y, step - 4, term("win_rate"), percent(s.winRate()));
        cell(x + step, y, step - 4, term("deal_in_rate"), percent(s.dealInRate()));
        cell(x + 2 * step, y, step - 4, format("profile.mchjong.call_rate"), percent(s.callRate()));
        cell(x, y + 34, step - 4, term("average_win"), Long.toString(Math.round(s.averageWinPoints())));
        cell(x + step, y + 34, step - 4, term("average_deal_in"), Long.toString(Math.round(s.averageDealInPoints())));
        if (group.variant() == MahjongVariant.RIICHI)
            cell(x + step * 2, y + 34, step - 4, format("profile.mchjong.riichi_rate"), percent(s.riichiRate()));
    }

    private void cell(int x, int y, int w, String label, String value) {
        groove(x, y, w, 30, false, false);
        ui.text(label, x + 6, y + 4, w - 12, LobbyUi.MUTED);
        ui.text(value, x + 6, y + 17, w - 12, GOLD);
    }

    private void patterns(PlayerStatistics s, int x, int y, int span, int height) {
        var patterns = s.topPatterns();
        if (patterns.isEmpty()) ui.text(format("profile.mchjong.no_wins"), x, y + 8, span, LobbyUi.MUTED);
        int rows = height / 18;
        limit = Math.max(0, patterns.size() - rows);
        first = Math.min(first, limit);
        for (int i = 0; i < rows && i + first < patterns.size(); i++) {
            var pattern = patterns.get(i + first);
            String id = pattern.id(), variant = group.variant().key();
            String key = switch (variant) {
                case "riichi" -> "yaku.mchjong." + id.replace("mchjong:riichi/", "");
                case "mcr", "sichuan" -> variant + ".mchjong.fan." + id;
                default -> variant + ".mchjong.pattern." + id.replace("mchjong:taiwan/", "");
            };
            ui.text(I18n.hasKey(key) ? format(key) : id, x + 4, y + i * 18 + 4, span - 48, IVORY);
            ui.text(Integer.toString(pattern.count()), x + span - 40, y + i * 18 + 4, 36, GOLD);
        }
        if (limit > 0) {
            int thumb = rows * height / patterns.size(), offset = (height - thumb) * first / limit;
            drawRect(x + span - 2, y + offset, x + span, y + offset + thumb, LobbyUi.MUTED);
        }
    }

    void scroll(int delta) { first = Math.clamp(first + delta, 0, limit); }

    private static String windowName(PlayerStatistics.Window w) {
        return format("profile.mchjong.window." + w.name().toLowerCase(Locale.ROOT));
    }

    private String term(String label) {
        String prefix = "profile.mchjong." + label + ".";
        String key = prefix + group.variant().key();
        return format(I18n.hasKey(key) ? key : prefix + "mcr");
    }

    private static String percent(double rate) { return String.format(Locale.ROOT, "%.1f%%", rate * 100); }
}
