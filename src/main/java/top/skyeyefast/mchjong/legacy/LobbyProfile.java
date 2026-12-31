package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import top.skyeyefast.mchjong.engine.stats.PlayerStatistics;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.legacy.LobbyUi.Choice;
import top.skyeyefast.mchjong.legacy.StatisticsUi.Group;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

/** In-lobby profile overlay sharing the same charts and sections as StatisticsScreen. */
final class LobbyProfile extends Gui {
    private final RoomLobby ui;
    private final ProfileView view;
    private final TableView.Member player;
    private final Runnable close;
    private final List<Group> groups;
    private Group group;
    private PlayerStatistics.Window window = PlayerStatistics.Window.ALL;
    private int section;
    private double scroll;
    private int contentHeight, bodyHeight;
    private long changedAt = Minecraft.getSystemTime();

    LobbyProfile(RoomLobby ui, ProfileView view, TableView.Member player, Runnable close) {
        this.ui = ui;
        this.view = view;
        this.player = player;
        this.close = close;
        var filtered = StatisticsUi.GROUPS.stream().filter(candidate -> view.entries().stream()
            .anyMatch(e -> e.variant() == candidate.variant() && e.players() == candidate.players())).toList();
        groups = filtered.isEmpty() ? StatisticsUi.GROUPS : filtered;
        group = groups.getFirst();
    }

    void draw() {
        int span = Math.min(580, ui.screen.width - 40);
        int height = Math.min(ui.screen.height - 16, 360);
        int x = (ui.screen.width - span) / 2;
        int top = (ui.screen.height - height) / 2;
        int footer = top + height - 32;
        panel(x - 12, top, span + 24, height);
        RoomLobby.portrait(view.uuid(), false, false, view.name(), x + 1, top + 12, 26);
        ui.large(view.name(), x + 36, top + 12, IVORY);
        ui.text(StatisticsUi.matchesLabel(view.totalMatches()), x + 36, top + 31, span - 36, MUTED);
        int y = top + 52, half = (span - 4) / 2, third = (span - 8) / 3;
        var variants = new ArrayList<Choice>();
        for (var g : groups) variants.add(new Choice(StatisticsUi.groupLabel(g),
            () -> select(() -> group = g), g.equals(group)));
        ui.dropdown(x, y, half, 18, StatisticsUi.groupLabel(group), variants);
        var windows = new ArrayList<Choice>();
        for (var w : PlayerStatistics.Window.values()) windows.add(new Choice(StatisticsUi.windowLabel(w),
            () -> select(() -> window = w), w == window));
        ui.dropdown(x + half + 4, y, span - half - 4, 18, StatisticsUi.windowLabel(window), windows);
        String[] titles = {
            format("profile.mchjong.section.results"),
            format("profile.mchjong.section.play"),
            StatisticsUi.term("patterns", group.variant())
        };
        for (int i = 0; i < titles.length; i++) {
            int tab = i;
            ui.control(x + i * (third + 4), y + 22, third, 18, titles[i],
                section == i ? Style.SELECTED : Style.DOWN, () -> select(() -> section = tab));
        }
        int bodyTop = y + 46;
        int bodyBottom = footer - 6;
        bodyHeight = Math.max(1, bodyBottom - bodyTop);
        int bodyWidth = span - 6;
        PlayerStatistics s = view.entries().stream()
            .filter(e -> e.variant() == group.variant() && e.players() == group.players() && e.window() == window)
            .map(ProfileView.Entry::statistics).findFirst().orElse(null);
        StatisticsUi.beginScissor(ui.mc, x, bodyTop, x + bodyWidth, bodyBottom);
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, -Math.round(scroll), 0);
        contentHeight = StatisticsUi.drawProfileBody(ui.font, group, s, section, x, bodyTop + 2,
            bodyWidth, changedAt, ui.mc.gameSettings.language);
        GlStateManager.popMatrix();
        StatisticsUi.endScissor();
        if (contentHeight > bodyHeight) {
            int thumb = Math.max(12, bodyHeight * bodyHeight / contentHeight);
            int thumbY = bodyTop + (int) Math.round((bodyHeight - thumb) * scroll / Math.max(1, contentHeight - bodyHeight));
            drawRect(x + span - 2, bodyTop, x + span, bodyBottom, INPUT);
            drawRect(x + span - 2, thumbY, x + span, thumbY + thumb, BRASS);
        }
        ui.control(x + span - 100, footer, 100, 20, format("gui.back"), Style.TILE, close);
    }

    private void select(Runnable change) {
        change.run();
        scroll = 0;
        changedAt = Minecraft.getSystemTime();
    }

    void scroll(int delta) {
        scroll = Math.clamp(scroll + delta * 18.0, 0, Math.max(0, contentHeight - bodyHeight));
    }
}
