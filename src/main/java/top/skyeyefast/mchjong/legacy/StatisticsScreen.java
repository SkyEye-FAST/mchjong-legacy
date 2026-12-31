package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;
import top.skyeyefast.mchjong.engine.stats.PlayerStatistics;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.legacy.StatisticsUi.Group;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

/** Standalone player profile and server-wide leaderboard screens. */
final class StatisticsScreen extends GuiScreen {
    private static final int ROW = 24, ROW_HEIGHT = 20, OWN_GAP = 6;

    private record MenuItem(String label, boolean current, Runnable action) {}
    private static final class Menu {
        final int x, y, width, rows, anchorX, anchorY;
        final List<MenuItem> items;
        int first, selected;
        Menu(int x, int y, int width, int rows, List<MenuItem> items, int anchorX, int anchorY) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.rows = rows;
            this.items = items;
            this.anchorX = anchorX;
            this.anchorY = anchorY;
            for (int i = 0; i < items.size(); i++) if (items.get(i).current()) selected = i;
            first = Math.max(0, selected - rows + 1);
        }
    }

    private final GuiScreen parent;
    private final ProfileView profile;
    private final LeaderboardView leaderboard;
    private final List<Group> groups;
    private Group group;
    private PlayerStatistics.Window window = PlayerStatistics.Window.ALL;
    private int section, category, page, pages;
    private long changedAt = Minecraft.getSystemTime();
    private double scroll;
    private int contentHeight;
    private int left, top, span, panelHeight, bodyTop, bodyBottom, listTop, listBottom, rows, footerY;
    private Menu menu;

    private StatisticsScreen(GuiScreen parent, ProfileView profile, LeaderboardView leaderboard) {
        this.parent = parent;
        this.profile = profile;
        this.leaderboard = leaderboard;
        if (profile != null) {
            var filtered = StatisticsUi.GROUPS.stream().filter(candidate -> profile.entries().stream()
                .anyMatch(e -> e.variant() == candidate.variant() && e.players() == candidate.players())).toList();
            groups = filtered.isEmpty() ? StatisticsUi.GROUPS : filtered;
            group = groups.getFirst();
        } else {
            groups = StatisticsUi.GROUPS;
            group = new Group(leaderboard.variant(), leaderboard.players());
        }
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

    private LeaderboardView.Board board() {
        return leaderboard == null || leaderboard.boards().isEmpty()
            ? null : leaderboard.boards().get(Math.clamp(category, 0, leaderboard.boards().size() - 1));
    }

    private PlayerStatistics statistics() {
        return profile == null ? null : profile.entries().stream()
            .filter(e -> e.variant() == group.variant() && e.players() == group.players() && e.window() == window)
            .map(ProfileView.Entry::statistics).findFirst().orElse(null);
    }

    @Override public void initGui() {
        menu = null;
        if (profile != null) {
            span = Math.min(580, width - 24);
            panelHeight = Math.min(height - 16, 360);
            left = (width - span) / 2;
            top = (height - panelHeight) / 2;
            bodyTop = top + 12 + 40 + 46;
            footerY = top + panelHeight - 12 - 20;
            bodyBottom = footerY - 6;
        } else {
            span = Math.min(520, width - 24);
            panelHeight = Math.min(height - 16, 360);
            left = (width - span) / 2;
            top = (height - panelHeight) / 2;
            listTop = top + 12 + 22 + 24;
            footerY = top + panelHeight - 12 - 20;
            var current = board();
            boolean own = current != null && current.own() != null;
            int listLimit = own ? footerY - ROW - OWN_GAP : footerY;
            rows = Math.max(1, (listLimit - listTop) / ROW);
            listBottom = Math.min(listTop + rows * ROW, listLimit);
            int entries = current == null ? 0 : current.entries().size();
            pages = Math.max(1, Math.ceilDiv(entries, rows));
            page = Math.clamp(page, 0, pages - 1);
        }
    }

    private void selectChange(Runnable action) {
        action.run();
        changedAt = Minecraft.getSystemTime();
        scroll = 0;
        initGui();
    }

    private void openMenu(int anchorX, int anchorY, int anchorW, int anchorH, List<MenuItem> items) {
        if (items.isEmpty()) return;
        int w = Math.min(width - 16, Math.max(anchorW,
            items.stream().mapToInt(i -> fontRenderer.getStringWidth(i.label())).max().orElse(0) + 34));
        int below = height - anchorY - anchorH - 6;
        int above = anchorY - 6;
        int maxRows = Math.min(items.size(), Math.max(1, (Math.max(above, below) - 6) / 21));
        int h = maxRows * 21 + 6;
        menu = new Menu(Math.clamp(anchorX + anchorW - w, 8, width - w - 8),
            below >= h ? anchorY + anchorH + 2 : anchorY - h - 2, w, maxRows, items, anchorX, anchorY);
    }

    private static boolean hit(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private boolean anchored(int x, int y) { return menu != null && menu.anchorX == x && menu.anchorY == y; }

    private void drawDropdown(int x, int y, int w, int h, String label, int mx, int my) {
        boolean hover = menu == null && hit(mx, my, x, y, w, h);
        button(x, y, w, h, "", Style.TILE, hover);
        int cy = faceCenter(y, h, Style.TILE);
        StatisticsUi.drawTrimmed(fontRenderer, label, x + 8, cy, w - 28, INK, false);
        (anchored(x, y) ? Icon.UP : Icon.DROP).draw(x + w - 17, cy + 2, INK);
    }

    @Override public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        drawRect(0, 0, width, height, 0x90060c0a);
        panel(left - 12, top, span + 24, panelHeight);
        int hx = menu == null ? mx : -1, hy = menu == null ? my : -1;
        if (profile != null) drawProfile(hx, hy);
        else drawLeaderboard(hx, hy);
        if (menu != null) drawMenu(mx, my);
    }

    private void drawProfile(int mx, int my) {
        int hy = top + 12;
        RoomLobby.portrait(profile.uuid(), false, false, profile.name(), left + 1, hy, 26);
        StatisticsUi.drawBig(fontRenderer, profile.name(), left + 36, hy, IVORY, 2, -1);
        StatisticsUi.drawTrimmed(fontRenderer, StatisticsUi.matchesLabel(profile.totalMatches()),
            left + 36, hy + 19, span - 36, MUTED, true);
        int cy = hy + 40;
        int half = (span - 4) / 2;
        int third = (span - 8) / 3;
        drawDropdown(left, cy, half, 18, StatisticsUi.groupLabel(group), mx, my);
        drawDropdown(left + half + 4, cy, span - half - 4, 18, StatisticsUi.windowLabel(window), mx, my);
        String[] tabs = {
            I18n.format("profile.mchjong.section.results"),
            I18n.format("profile.mchjong.section.play"),
            StatisticsUi.term("patterns", group.variant())
        };
        for (int i = 0; i < tabs.length; i++) {
            int tx = left + i * (third + 4);
            Style style = section == i ? Style.SELECTED : Style.DOWN;
            boolean hover = hit(mx, my, tx, section == i ? cy + 20 : cy + 22, third, 18);
            button(tx, cy + 22, third, 18, "", style, hover);
            centered(tabs[i], tx + third / 2, faceCenter(cy + 22, 18, style), third - 8, style.caption);
        }
        int bodyWidth = span - 6;
        StatisticsUi.beginScissor(mc, left, bodyTop, left + bodyWidth, bodyBottom);
        net.minecraft.client.renderer.GlStateManager.pushMatrix();
        net.minecraft.client.renderer.GlStateManager.translate(0, -Math.round(scroll), 0);
        contentHeight = StatisticsUi.drawProfileBody(fontRenderer, group, statistics(), section,
            left, bodyTop + 2, bodyWidth, changedAt, mc.gameSettings.language);
        net.minecraft.client.renderer.GlStateManager.popMatrix();
        StatisticsUi.endScissor();
        int visible = Math.max(1, bodyBottom - bodyTop);
        if (contentHeight > visible) {
            int thumb = Math.max(12, visible * visible / contentHeight);
            int thumbY = bodyTop + (int) Math.round((visible - thumb) * scroll / Math.max(1, contentHeight - visible));
            drawRect(left + span - 2, bodyTop, left + span, bodyBottom, INPUT);
            drawRect(left + span - 2, thumbY, left + span, thumbY + thumb, BRASS);
        }
        int boardW = Math.min(160, span / 2 - 4);
        button(left, footerY, boardW, 20, I18n.format("leaderboard.mchjong.title"), Style.TILE,
            hit(mx, my, left, footerY, boardW, 20));
        button(left + span - 100, footerY, 100, 20, I18n.format("gui.back"), Style.TILE,
            hit(mx, my, left + span - 100, footerY, 100, 20));
    }

    private void drawLeaderboard(int mx, int my) {
        int hy = top + 12;
        String title = I18n.format("leaderboard.mchjong.title");
        if (fontRenderer.getStringWidth(title) * 2 <= span / 2 - 8)
            StatisticsUi.drawBig(fontRenderer, title, left + 2, hy, IVORY, 2, -1);
        else StatisticsUi.drawTrimmed(fontRenderer, title, left + 2, hy + 2, span / 2 - 8, IVORY, true);
        var current = board();
        if (current != null) {
            String req = StatisticsUi.requirement(current.category(), leaderboard.variant());
            if (!req.isEmpty()) StatisticsUi.drawTrimmed(fontRenderer, req, left + span / 2, hy + 4, span / 2 - 12, MUTED, true);
        }
        int cy = hy + 22, half = (span - 4) / 2;
        drawDropdown(left, cy, half, 18, StatisticsUi.groupLabel(group), mx, my);
        if (current != null)
            drawDropdown(left + half + 4, cy, span - half - 4, 18,
                StatisticsUi.categoryLabel(current.category(), leaderboard.variant()), mx, my);
        if (current != null) {
            if (current.entries().isEmpty())
                centered(I18n.format("leaderboard.mchjong.empty"), left + span / 2, listTop + 12, span, MUTED);
            StatisticsUi.beginScissor(mc, left, listTop, left + span, listBottom);
            for (int row = 0; row < rows && page * rows + row < current.entries().size(); row++) {
                var entry = current.entries().get(page * rows + row);
                float e = StatisticsUi.progress(changedAt + row * 40L, 180L);
                float alpha = Math.clamp(e, 0f, 1f);
                if (alpha <= 0.03f) continue;
                int ox = Math.round((1f - StatisticsUi.easeOut(e)) * 28f);
                int y = listTop + row * ROW;
                boolean hovered = hit(mx, my, left + ox, y, span, ROW);
                net.minecraft.client.renderer.GlStateManager.pushMatrix();
                net.minecraft.client.renderer.GlStateManager.translate(ox, 0, 0);
                drawRankingRow(entry, current.category(), left, y, hovered, false, alpha);
                net.minecraft.client.renderer.GlStateManager.popMatrix();
            }
            StatisticsUi.endScissor();
            if (current.own() != null) {
                int y = listBottom + OWN_GAP;
                drawRankingRow(current.own(), current.category(), left, y, hit(mx, my, left, y, span, ROW), true, 1f);
            }
        }
        if (pages > 1) {
            iconButton(left, footerY, 24, 20, Icon.LEFT, page > 0 ? Style.TILE : Style.DISABLED,
                page > 0 && hit(mx, my, left, footerY, 24, 20));
            iconButton(left + 28, footerY, 24, 20, Icon.RIGHT, page + 1 < pages ? Style.TILE : Style.DISABLED,
                page + 1 < pages && hit(mx, my, left + 28, footerY, 24, 20));
            centered((page + 1) + " / " + pages, left + 100, footerY + 6, 80, MUTED);
        }
        button(left + span - 100, footerY, 100, 20, I18n.format("gui.back"), Style.TILE,
            hit(mx, my, left + span - 100, footerY, 100, 20));
    }

    private void drawRankingRow(LeaderboardView.Entry entry, LeaderboardView.Category cat,
                                int x, int y, boolean hovered, boolean own, float alpha) {
        int pos = entry.position();
        groove(x, y, span, ROW_HEIGHT, own, hovered && !own);
        String place = Integer.toString(pos);
        if (pos <= 3) StatisticsUi.drawBig(fontRenderer, place, x + 15, y + (ROW_HEIGHT - 16) / 2,
            StatisticsUi.fade(rankColor(pos), alpha), 2, 0);
        else StatisticsUi.drawBig(fontRenderer, place, x + 15, y + (ROW_HEIGHT - 8) / 2,
            StatisticsUi.fade(MUTED, alpha), 1, 0);
        int face = ROW_HEIGHT - 6;
        RoomLobby.portrait(entry.uuid(), false, false, entry.name(), x + 32, y + 3, face);
        String value = StatisticsUi.categoryValue(cat, entry.value());
        int vw = StatisticsUi.drawBig(fontRenderer, value, x + span - 10, y + (ROW_HEIGHT - 16) / 2,
            StatisticsUi.fade(pos == 1 ? GOLD : IVORY, alpha), 2, 1);
        String matches = StatisticsUi.matchesLabel(entry.matches());
        int mw = fontRenderer.getStringWidth(matches);
        StatisticsUi.drawTrimmed(fontRenderer, matches, x + span - 22 - vw - mw, y + (ROW_HEIGHT - 8) / 2, mw,
            StatisticsUi.fade(MUTED, alpha), true);
        int nameX = x + 40 + face;
        StatisticsUi.drawTrimmed(fontRenderer, entry.name(), nameX, y + (ROW_HEIGHT - 8) / 2,
            Math.max(0, x + span - 30 - vw - mw - nameX), StatisticsUi.fade(IVORY, alpha), true);
    }

    private void drawMenu(int mx, int my) {
        var m = menu;
        menuSurface(m.x, m.y, m.width, m.rows * 21 + 6);
        int rw = m.width - 6 - (m.rows < m.items.size() ? 6 : 0);
        for (int i = 0; i < m.rows; i++) {
            int idx = m.first + i;
            int iy = m.y + 3 + i * 21;
            var item = m.items.get(idx);
            boolean hover = hit(mx, my, m.x + 3, iy, rw, 21);
            boolean focused = m.selected == idx && !hit(mx, my, m.x, m.y, m.width, m.rows * 21 + 6);
            if (hover || focused) drawRect(m.x + 3, iy, m.x + 3 + rw, iy + 21, HOVER);
            else drawRect(m.x + 7, iy + 20, m.x + rw - 1, iy + 21, INPUT);
            if (focused) outline(m.x + 3, iy, rw, 21, BRASS);
            StatisticsUi.drawTrimmed(fontRenderer, item.label(), m.x + 8, iy + 6, rw - 22, IVORY, true);
            if (item.current()) Icon.CHECK.draw(m.x + rw - 11, iy + 7, GOLD);
        }
        scrollThumb(m.x + m.width - 5, m.y + 3, m.rows * 21, m.first, m.rows, m.items.size());
    }

    @Override protected void mouseClicked(int mx, int my, int mouseButton) throws IOException {
        if (mouseButton != 0) return;
        if (menu != null) {
            var m = menu;
            int rw = m.width - 6 - (m.rows < m.items.size() ? 6 : 0);
            for (int i = 0; i < m.rows; i++) {
                int iy = m.y + 3 + i * 21;
                if (hit(mx, my, m.x + 3, iy, rw, 21)) {
                    var item = m.items.get(m.first + i);
                    menu = null;
                    playClick();
                    item.action().run();
                    return;
                }
            }
            menu = null;
            return;
        }
        if (profile != null) {
            int cy = top + 12 + 40;
            int half = (span - 4) / 2;
            int third = (span - 8) / 3;
            if (hit(mx, my, left, cy, half, 18)) {
                playClick();
                var items = new ArrayList<MenuItem>();
                for (var g : groups) items.add(new MenuItem(StatisticsUi.groupLabel(g), g.equals(group),
                    () -> selectChange(() -> group = g)));
                openMenu(left, cy, half, 18, items);
                return;
            }
            if (hit(mx, my, left + half + 4, cy, span - half - 4, 18)) {
                playClick();
                var items = new ArrayList<MenuItem>();
                for (var w : PlayerStatistics.Window.values()) items.add(new MenuItem(StatisticsUi.windowLabel(w), w == window,
                    () -> selectChange(() -> window = w)));
                openMenu(left + half + 4, cy, span - half - 4, 18, items);
                return;
            }
            for (int i = 0; i < 3; i++) {
                int tx = left + i * (third + 4);
                if (hit(mx, my, tx, cy + 20, third, 20)) {
                    int next = i;
                    playClick();
                    selectChange(() -> section = next);
                    return;
                }
            }
            int boardW = Math.min(160, span / 2 - 4);
            if (hit(mx, my, left, footerY, boardW, 20)) {
                playClick();
                mc.player.sendChatMessage("/mchjong leaderboard " + group.variant().key() + " " + group.players());
                return;
            }
            if (hit(mx, my, left + span - 100, footerY, 100, 20)) {
                playClick();
                mc.displayGuiScreen(parent);
            }
        } else {
            int cy = top + 12 + 22;
            int half = (span - 4) / 2;
            if (hit(mx, my, left, cy, half, 18)) {
                playClick();
                var items = new ArrayList<MenuItem>();
                for (var g : groups) items.add(new MenuItem(StatisticsUi.groupLabel(g), g.equals(group),
                    () -> mc.player.sendChatMessage("/mchjong leaderboard " + g.variant().key() + " " + g.players())));
                openMenu(left, cy, half, 18, items);
                return;
            }
            var current = board();
            if (current != null && hit(mx, my, left + half + 4, cy, span - half - 4, 18)) {
                playClick();
                var items = new ArrayList<MenuItem>();
                for (int i = 0; i < leaderboard.boards().size(); i++) {
                    int idx = i;
                    var b = leaderboard.boards().get(i);
                    items.add(new MenuItem(StatisticsUi.categoryLabel(b.category(), leaderboard.variant()), i == category,
                        () -> selectChange(() -> { category = idx; page = 0; })));
                }
                openMenu(left + half + 4, cy, span - half - 4, 18, items);
                return;
            }
            if (current != null && hit(mx, my, left, listTop, span, listBottom - listTop)) {
                int idx = page * rows + (my - listTop) / ROW;
                if (idx >= 0 && idx < current.entries().size()) {
                    playClick();
                    mc.player.sendChatMessage("/mchjong profile " + current.entries().get(idx).name());
                    return;
                }
            }
            if (current != null && current.own() != null && hit(mx, my, left, listBottom + OWN_GAP, span, ROW)) {
                playClick();
                mc.player.sendChatMessage("/mchjong profile " + current.own().name());
                return;
            }
            if (pages > 1) {
                if (page > 0 && hit(mx, my, left, footerY, 24, 20)) {
                    playClick();
                    selectChange(() -> page--);
                    return;
                }
                if (page + 1 < pages && hit(mx, my, left + 28, footerY, 24, 20)) {
                    playClick();
                    selectChange(() -> page++);
                    return;
                }
            }
            if (hit(mx, my, left + span - 100, footerY, 100, 20)) {
                playClick();
                mc.displayGuiScreen(parent);
            }
        }
    }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;
        int delta = wheel > 0 ? -1 : 1;
        if (menu != null) {
            menu.first = Math.clamp(menu.first + delta, 0, Math.max(0, menu.items.size() - menu.rows));
            menu.selected = Math.clamp(menu.selected, menu.first, menu.first + menu.rows - 1);
            return;
        }
        if (profile != null) {
            scroll = Math.clamp(scroll + delta * 18.0, 0, Math.max(0, contentHeight - (bodyBottom - bodyTop)));
        }
    }

    @Override protected void keyTyped(char c, int key) throws IOException {
        if (menu != null) {
            switch (key) {
                case Keyboard.KEY_ESCAPE -> menu = null;
                case Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER -> {
                    var item = menu.items.get(menu.selected);
                    menu = null;
                    playClick();
                    item.action().run();
                }
                case Keyboard.KEY_UP, Keyboard.KEY_DOWN -> {
                    menu.selected = Math.floorMod(menu.selected + (key == Keyboard.KEY_UP ? -1 : 1), menu.items.size());
                    menu.first = Math.clamp(menu.first, menu.selected - menu.rows + 1, menu.selected);
                }
            }
            return;
        }
        if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(parent);
        else super.keyTyped(c, key);
    }
}
