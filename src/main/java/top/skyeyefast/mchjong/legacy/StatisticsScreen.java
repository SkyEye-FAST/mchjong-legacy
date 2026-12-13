package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;
import top.skyeyefast.mchjong.engine.stats.PlayerStatistics;
import top.skyeyefast.mchjong.engine.stats.ProfileView;

final class StatisticsScreen extends GuiScreen {
    private record Group(MahjongVariant variant, int players) {
        String label() {
            return variant == MahjongVariant.RIICHI ? I18n.format("profile.mchjong.riichi_players", players)
                : I18n.format("variant.mchjong." + variant.key());
        }
    }

    private static final List<Group> GROUPS = MahjongVariant.values().stream()
        .filter(VariantDefinitions::keepsRecords)
        .flatMap(v -> VariantDefinitions.seatCounts(v).reversed().stream().map(n -> new Group(v, n))).toList();
    private static final int ROW = 18;
    private final GuiScreen parent;
    private final ProfileView profile;
    private final LeaderboardView leaderboard;
    private Group group;
    private int category, page, left, span, rows;
    private PlayerStatistics.Window window = PlayerStatistics.Window.ALL;

    private StatisticsScreen(GuiScreen parent, ProfileView profile, LeaderboardView leaderboard) {
        this.parent = parent;
        this.profile = profile;
        this.leaderboard = leaderboard;
        group = leaderboard != null ? new Group(leaderboard.variant(), leaderboard.players())
            : profile.entries().isEmpty() ? GROUPS.getFirst()
            : new Group(profile.entries().getFirst().variant(), profile.entries().getFirst().players());
    }

    static void receive(ProfileView profile) {
        Minecraft client = Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.player == null || client.currentScreen instanceof TableScreen) return;
            client.displayGuiScreen(new StatisticsScreen(back(client.currentScreen, true), profile, null));
        });
    }

    static void receive(LeaderboardView board) {
        Minecraft client = Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.player == null || client.currentScreen instanceof TableScreen) return;
            client.displayGuiScreen(new StatisticsScreen(back(client.currentScreen, false), null, board));
        });
    }

    private static GuiScreen back(GuiScreen screen, boolean profile) {
        if (screen instanceof StatisticsScreen old)
            return profile && old.leaderboard != null ? old : old.parent;
        return null;
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    private LeaderboardView.Board board() { return leaderboard.boards().get(category); }

    @Override public void initGui() {
        span = Math.min(490, width - 24);
        left = (width - span) / 2;
        rows = Math.max(1, (height - 116) / ROW);
        buttonList.clear();
        int half = (span - 4) / 2;
        addButton(new MahjongUi.Button(1, left, 36, half, 19, group.label() + " >"));
        addButton(new MahjongUi.Button(2, left + half + 4, 36, span - half - 4, 19,
            (leaderboard == null ? I18n.format("profile.mchjong.window." + window.name().toLowerCase(Locale.ROOT))
                : categoryLabel(board().category())) + " >"));
        int footer = height - 30;
        if (leaderboard != null) {
            var entries = board().entries();
            for (int i = 0; i < rows && page * rows + i < entries.size(); i++)
                addButton(new RankingRow(10 + i, 76 + i * ROW, entries.get(page * rows + i), false));
            if (board().own() != null) addButton(new RankingRow(100, footer - ROW - 3, board().own(), true));
            addButton(new MahjongUi.Button(3, left, footer, 25, 19, MahjongUi.Icon.LEFT)).enabled = page > 0;
            addButton(new MahjongUi.Button(4, left + 29, footer, 25, 19, MahjongUi.Icon.RIGHT)).enabled =
                (page + 1) * rows < entries.size();
        }
        addButton(new MahjongUi.Button(0, left + span - 80, footer, 80, 19, I18n.format("gui.back")));
    }

    @Override protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case 0 -> mc.displayGuiScreen(parent);
            case 1 -> {
                Group next = GROUPS.get((GROUPS.indexOf(group) + 1) % GROUPS.size());
                if (profile == null)
                    mc.player.sendChatMessage("/mchjong leaderboard " + next.variant().key() + " " + next.players());
                else { group = next; initGui(); }
            }
            case 2 -> {
                if (leaderboard == null)
                    window = window == PlayerStatistics.Window.ALL ? PlayerStatistics.Window.RECENT : PlayerStatistics.Window.ALL;
                else { category = (category + 1) % leaderboard.boards().size(); page = 0; }
                initGui();
            }
            case 3 -> { page--; initGui(); }
            case 4 -> { page++; initGui(); }
            default -> {
                if (button instanceof RankingRow row)
                    mc.player.sendChatMessage("/mchjong profile " + row.entry.name());
            }
        }
    }

    @Override protected void keyTyped(char c, int key) throws java.io.IOException {
        if (key == org.lwjgl.input.Keyboard.KEY_ESCAPE) mc.displayGuiScreen(parent);
        else super.keyTyped(c, key);
    }

    @Override public void drawScreen(int x, int y, float partial) {
        drawDefaultBackground();
        MahjongUi.panel(left - 8, 8, span + 16, height - 16);
        drawCenteredString(fontRenderer, profile == null ? I18n.format("leaderboard.mchjong.title") : profile.name(),
            width / 2, 20, MahjongUi.GOLD);
        if (leaderboard != null) {
            String requirement = switch (board().category()) {
                case AVERAGE_PLACEMENT, FIRST_PLACE_RATE -> I18n.format("leaderboard.mchjong.requirement.matches", 10);
                case WIN_RATE -> I18n.format("leaderboard.mchjong.requirement.hands.riichi", 100);
                default -> "";
            };
            drawCenteredString(fontRenderer, requirement, width / 2, 62, MahjongUi.MUTED);
            if (board().entries().isEmpty())
                drawCenteredString(fontRenderer, I18n.format("leaderboard.mchjong.empty"), width / 2, 82, MahjongUi.IVORY);
        } else {
            var stats = profile.entries().stream().filter(e -> e.variant() == group.variant()
                && e.players() == group.players() && e.window() == window).map(ProfileView.Entry::statistics)
                .findFirst().orElse(null);
            if (stats == null) drawString(fontRenderer, I18n.format("profile.mchjong.no_data"), left, 66, MahjongUi.MUTED);
            else {
                metric(0, I18n.format("profile.mchjong.matches_label"), Integer.toString(stats.matches()));
                metric(1, I18n.format("profile.mchjong.average_placement"),
                    stats.completeMatches() == 0 ? "-" : number(stats.averagePlacement(), 2));
                metric(2, I18n.format("profile.mchjong.first_place_rate"),
                    stats.completeMatches() == 0 ? "-" : percent(stats.firstPlaceRate()));
                metric(3, term("win_rate"), percent(stats.winRate()));
                metric(4, term("deal_in_rate"), percent(stats.dealInRate()));
                metric(5, I18n.format("profile.mchjong.call_rate"), percent(stats.callRate()));
                metric(6, term("average_win"), Long.toString(Math.round(stats.averageWinPoints())));
                metric(7, term("average_deal_in"), Long.toString(Math.round(stats.averageDealInPoints())));
            }
        }
        super.drawScreen(x, y, partial);
    }

    private void metric(int index, String label, String value) {
        int step = (span + 4) / 2, x = left + index % 2 * step, y = 62 + index / 2 * 23;
        if (y + 21 >= height - 31) return;
        int valueWidth = fontRenderer.getStringWidth(value);
        MahjongUi.groove(x, y, step - 4, 21, false, false);
        drawString(fontRenderer, fontRenderer.trimStringToWidth(label, Math.max(0, step - 18 - valueWidth)),
            x + 5, y + 6, MahjongUi.IVORY);
        drawString(fontRenderer, value, x + step - 9 - valueWidth, y + 6, MahjongUi.GOLD);
    }

    private String term(String name) { return I18n.format("profile.mchjong." + name + "." + group.variant().key()); }
    private String categoryLabel(LeaderboardView.Category current) {
        return switch (current) {
            case MATCHES -> I18n.format("profile.mchjong.matches_label");
            case AVERAGE_PLACEMENT -> I18n.format("profile.mchjong.average_placement");
            case FIRST_PLACE_RATE -> I18n.format("profile.mchjong.first_place_rate");
            case WIN_RATE -> term("win_rate");
            case BEST_WIN -> term("best_win");
        };
    }

    private static String number(double value, int digits) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%." + digits + "f", value) : "-";
    }
    private static String percent(double fraction) {
        return Double.isFinite(fraction) ? number(fraction * 100, 1) + "%" : "-";
    }

    private final class RankingRow extends GuiButton {
        private final LeaderboardView.Entry entry;
        private final boolean own;
        RankingRow(int id, int y, LeaderboardView.Entry entry, boolean own) {
            super(id, left, y, span, ROW - 2, "");
            this.entry = entry;
            this.own = own;
        }

        @Override public void drawButton(Minecraft client, int mx, int my, float partial) {
            MahjongUi.groove(x, y, width, height, own, mousePressed(client, mx, my));
            String value = switch (board().category()) {
                case MATCHES, BEST_WIN -> Long.toString(Math.round(entry.value()));
                case AVERAGE_PLACEMENT -> number(entry.value(), 2);
                case FIRST_PLACE_RATE, WIN_RATE -> percent(entry.value());
            };
            int measurement = fontRenderer.getStringWidth(value);
            drawString(fontRenderer, "#" + entry.position(), x + 5, y + 4, MahjongUi.GOLD);
            drawString(fontRenderer, fontRenderer.trimStringToWidth(entry.name(), Math.max(0, width - measurement - 51)),
                x + 32, y + 4, MahjongUi.IVORY);
            drawString(fontRenderer, value, x + width - 6 - measurement, y + 4, MahjongUi.GOLD);
        }
    }
}
