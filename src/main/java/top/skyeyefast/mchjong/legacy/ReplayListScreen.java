package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

final class ReplayListScreen extends ReplayPage {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault());
    private static final int ROW = 60;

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

    private final ReplayMatch.Index server;
    private GuiScreen offlineParent;
    private ReplayMatch.Index index;
    private ReplayFiles.Catalog catalog;
    private List<ReplayFiles.Entry> entries = List.of();
    private boolean local, loading, invalid;
    private int generation;
    private final List<String> variants = new ArrayList<>();
    private GuiTextField search;
    private int left, span, searchY, filterY, listTop, listBottom, actionsY, footerY;
    private int sourceW, variantW, completionW;
    private int selected, scroll;
    private long lastClickAt;
    private Menu menu;

    ReplayListScreen(ReplayMatch.Index index) {
        this.server = this.index = index;
        variants.add("");
        for (var variant : MahjongVariant.values()) {
            if (VariantDefinitions.keepsRecords(variant)) variants.add(variant.key());
        }
    }

    ReplayListScreen(GuiScreen parent) {
        this(new ReplayMatch.Index(0, "", false, List.of(), false));
        offlineParent = parent;
        local = true;
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void initGui() {
        menu = null;
        span = Math.min(540, width - 24);
        left = (width - span) / 2;
        searchY = 34;
        filterY = 58;
        footerY = height - 28;
        actionsY = footerY - 26;
        listTop = 82;
        listBottom = Math.max(listTop + ROW, actionsY - 6);
        int gap = 4;
        sourceW = Math.clamp(span / 4, 72, 110);
        completionW = Math.clamp((span - sourceW - 2 * gap) * 2 / 5, 76, 120);
        variantW = span - sourceW - completionW - 2 * gap;
        String text = search == null ? index.search() : search.getText();
        search = new GuiTextField(0, fontRenderer, left, searchY, span - 140, 20);
        search.setMaxStringLength(80);
        search.setTextColor(IVORY);
        search.setText(text);
        Keyboard.enableRepeatEvents(true);
        selected = Math.clamp(selected, 0, Math.max(0, index.matches().size() - 1));
        clampScroll();
    }

    @Override public void onGuiClosed() {
        generation++;
        loading = false;
        Keyboard.enableRepeatEvents(false);
    }

    @Override public void updateScreen() {
        search.updateCursorCounter();
        if (local && catalog == null && !loading && !invalid) scan();
    }

    private void back() {
        if (offlineParent != null) mc.displayGuiScreen(offlineParent);
        else show(null);
    }

    private int listHeight() { return Math.max(1, listBottom - listTop); }

    private void clampScroll() {
        int max = Math.max(0, index.matches().size() * ROW - listHeight());
        scroll = Math.clamp(scroll, 0, max);
    }

    private void moveSelection(int delta) {
        if (index.matches().isEmpty()) return;
        selected = Math.clamp(selected + delta, 0, index.matches().size() - 1);
        int minScroll = Math.max(0, (selected + 1) * ROW - listHeight());
        int maxScroll = selected * ROW;
        scroll = Math.clamp(scroll, minScroll, maxScroll);
        clampScroll();
    }

    private static String displayName(String name) {
        return name != null && I18n.hasKey(name) ? I18n.format(name) : (name == null ? "" : name);
    }

    private static String replayTitle(ReplayMatch.Header match) {
        if (match.variant() == MahjongVariant.RIICHI) {
            try {
                var rules = match.rules(RiichiRules.class);
                if (rules != null) return I18n.format(rules.translationKey());
            } catch (RuntimeException ignored) {}
        }
        String titleKey = match.variant().key() + ".mchjong.title";
        return I18n.format(I18n.hasKey(titleKey) ? titleKey : "variant.mchjong." + match.variant().key());
    }

    private static String standings(ReplayMatch.Header match) {
        if (match.finalRanks().isEmpty()) return "";
        var seats = IntStream.range(0, match.names().size()).boxed()
            .sorted(Comparator.comparingInt(seat -> match.finalRanks().get(seat))).toList();
        var sb = new StringBuilder();
        for (int i = 0; i < seats.size(); i++) {
            int seat = seats.get(i);
            if (i > 0) sb.append("  ");
            sb.append(match.finalRanks().get(seat)).append(". ").append(displayName(match.names().get(seat))).append(' ');
            if (!match.exactScores().isEmpty())
                sb.append(String.format(Locale.ROOT, "%+d", match.exactScores().get(seat)));
            else if (!match.finalScores().isEmpty())
                sb.append(String.format(Locale.ROOT, "%+.1f", match.finalScores().get(seat)));
        }
        return sb.toString();
    }

    private static boolean hit(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private boolean anchored(int x, int y) { return menu != null && menu.anchorX == x && menu.anchorY == y; }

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

    private void drawDropdown(int x, int y, int w, int h, String label, boolean enabled, int mx, int my) {
        Style style = enabled ? Style.TILE : Style.DISABLED;
        boolean hover = enabled && menu == null && hit(mx, my, x, y, w, h);
        button(x, y, w, h, "", style, hover);
        int cy = faceCenter(y, h, style);
        StatisticsUi.drawTrimmed(fontRenderer, label, x + 8, cy, w - 28, style.caption, false);
        (anchored(x, y) ? Icon.UP : Icon.DROP).draw(x + w - 17, cy + 2, style.caption);
    }

    private String statusLabel(ReplayMatch.CompletionFilter filter) {
        return I18n.format(switch (filter) {
            case ALL -> "replay.mchjong.all_statuses";
            case FINISHED -> "replay.mchjong.finished";
            case ONGOING -> "replay.mchjong.ongoing";
        });
    }

    private String variantLabel(String key) {
        return I18n.format(key.isEmpty() ? "replay.mchjong.all_variants" : "variant.mchjong." + key);
    }

    private void request(int page, String variant, ReplayMatch.CompletionFilter completion, boolean oldest) {
        String query = search.getText().strip();
        if (!query.equals(index.search())) page = 0;
        if (local) {
            generation++;
            loading = false;
            if (catalog == null) scan();
            else applyLocal(page, query, variant, completion, oldest);
            return;
        }
        mc.player.sendChatMessage("/mchjong replays " + (page + 1) + (oldest ? " oldest " : " newest ")
            + filters(variant, completion, query));
    }

    private static String filters(String variant, ReplayMatch.CompletionFilter completion, String search) {
        return (variant.isEmpty() ? "all" : variant) + " " + completion.name().toLowerCase(Locale.ROOT)
            + (search.isEmpty() ? "" : " " + search);
    }

    void delete(ReplayMatch.Header match) {
        if (local || !server.matches().contains(match)) return;
        mc.player.sendChatMessage("/mchjong replay " + match.id() + (server.oldestFirst() ? " delete oldest " : " delete newest ")
            + filters(server.variant(), server.completion(), server.search()));
    }

    private void search() {
        if (loading) return;
        if (local) scan();
        else request(0, index.variant(), index.completion(), index.oldestFirst());
    }

    private void toggleSource() {
        if (offlineParent != null) return;
        generation++;
        local = !local;
        invalid = loading = false;
        catalog = null;
        entries = List.of();
        selected = 0;
        scroll = 0;
        if (local) {
            index = new ReplayMatch.Index(0, server.search(), server.oldestFirst(), List.of(), false, server.variant(), server.completion());
            scan();
        } else {
            index = server;
            search.setText(server.search());
            initGui();
        }
    }

    private void scan() {
        int request = ++generation;
        loading = true;
        invalid = false;
        var dir = ReplayFiles.directory(mc.gameDir.toPath());
        ReplayFiles.submit(() -> ReplayFiles.scan(dir)).whenCompleteAsync((result, failure) -> {
            if (!local || generation != request) return;
            loading = false;
            if (failure != null) {
                failed(failure);
                return;
            }
            catalog = result;
            applyLocal(0, search.getText().strip(), index.variant(), index.completion(), index.oldestFirst());
        }, mc::addScheduledTask);
    }

    private void applyLocal(int page, String query, String variant, ReplayMatch.CompletionFilter completion, boolean oldest) {
        var result = catalog.page(page, query, oldest, variant, completion);
        index = result.index();
        entries = result.entries();
        invalid = false;
        selected = 0;
        scroll = 0;
        initGui();
    }

    private void open(int row) {
        if (loading || row < 0 || row >= index.matches().size()) return;
        if (!local) {
            mc.player.sendChatMessage("/mchjong replay " + index.matches().get(row).id());
            return;
        }
        var entry = entries.get(row);
        int request = ++generation;
        loading = true;
        invalid = false;
        ReplayFiles.submit(() -> ReplayFiles.open(entry)).whenCompleteAsync((match, failure) -> {
            if (!local || generation != request) return;
            loading = false;
            if (failure != null) failed(failure);
            else {
                try { show(new ReplayScreen(match, this)); }
                catch (RuntimeException rejected) { failed(rejected); }
            }
        }, mc::addScheduledTask);
    }

    private void failed(Throwable failure) {
        LogManager.getLogger("mchjong").warn("Cannot read local replays", failure);
        invalid = true;
        initGui();
    }

    @Override public void drawScreen(int mx, int my, float partialTicks) {
        panel(0, 0, width, height);
        int hx = menu == null ? mx : -1, hy = menu == null ? my : -1;
        String title = I18n.format("replay.mchjong.title");
        int titleW = StatisticsUi.drawBig(fontRenderer, title, left, 10, IVORY, 2, -1);
        String note = I18n.format("replay.mchjong.archive_note", index.page() + 1);
        if (loading) note = "...";
        else if (invalid) note = I18n.format("replay.mchjong.local_invalid");
        else if (local && catalog != null && catalog.skipped() > 0)
            note = I18n.format("replay.mchjong.local_skipped." + (catalog.skipped() == 1 ? "one" : "other"), catalog.skipped());
        StatisticsUi.drawTrimmed(fontRenderer, note, left + titleW + 10, 17,
            Math.max(0, span - titleW - 10), invalid ? NEGATIVE : MUTED, true);

        editBox(search);
        if (!search.isFocused() && search.getText().isEmpty())
            fontRenderer.drawString(I18n.format("replay.mchjong.search_hint"), left + 4, searchY + 6, MUTED, false);
        button(left + span - 136, searchY, 58, 20, I18n.format("replay.mchjong.search"),
            loading ? Style.DISABLED : Style.TILE, !loading && hit(hx, hy, left + span - 136, searchY, 58, 20));
        button(left + span - 74, searchY, 74, 20,
            I18n.format(index.oldestFirst() ? "replay.mchjong.oldest" : "replay.mchjong.newest"),
            loading ? Style.DISABLED : Style.TILE, !loading && hit(hx, hy, left + span - 74, searchY, 74, 20));

        int gap = 4;
        boolean sourceEnabled = offlineParent == null;
        Style sourceStyle = !sourceEnabled ? Style.DISABLED : (local ? Style.SELECTED : Style.TILE);
        button(left, filterY, sourceW, 20,
            I18n.format(local ? "replay.mchjong.source.local" : "replay.mchjong.source.server"),
            sourceStyle, sourceEnabled && hit(hx, hy, left, filterY, sourceW, 20));
        int varX = left + sourceW + gap;
        int stX = varX + variantW + gap;
        drawDropdown(varX, filterY, variantW, 20, variantLabel(index.variant()), !loading, hx, hy);
        drawDropdown(stX, filterY, completionW, 20, statusLabel(index.completion()), !loading, hx, hy);

        int lh = listHeight();
        groove(left, listTop, span, lh, false, false);
        StatisticsUi.beginScissor(mc, left, listTop, left + span, listBottom);
        var matches = index.matches();
        if (matches.isEmpty() && !(local && loading)) {
            boolean filtered = !index.search().isEmpty() || !index.variant().isEmpty()
                || index.completion() != ReplayMatch.CompletionFilter.ALL;
            String empty = invalid ? "replay.mchjong.local_invalid"
                : local && (catalog == null || catalog.files().isEmpty()) ? "replay.mchjong.local_empty"
                : filtered ? "replay.mchjong.no_matches" : "replay.mchjong.empty";
            centered(I18n.format(empty), left + span / 2, listTop + 18, span - 16, invalid ? NEGATIVE : MUTED);
        }
        String hoveredUuid = null;
        for (int i = 0; i < matches.size(); i++) {
            int y = listTop + i * ROW - scroll;
            if (y + ROW < listTop || y > listBottom) continue;
            var match = matches.get(i);
            if (i > 0) drawRect(left + 6, y, left + span - 6, y + 1, INPUT);
            if (i == selected) {
                drawRect(left + 2, y + 2, left + span - 2, y + ROW - 2, HOVER);
                outline(left + 2, y + 2, span - 4, ROW - 4, BRASS);
            } else if (hit(hx, hy, left + 2, y + 2, span - 4, ROW - 4)) {
                drawRect(left + 2, y + 2, left + span - 2, y + ROW - 2, 0x18ffffff);
            }
            if (hit(hx, hy, left + 2, Math.max(listTop, y), span - 4, Math.min(listBottom, y + ROW) - Math.max(listTop, y))) {
                hoveredUuid = match.id().toString();
            }
            var names = new ArrayList<String>(match.names().size());
            for (String n : match.names()) names.add(displayName(n));
            StatisticsUi.drawTrimmed(fontRenderer, String.join("  ", names), left + 9, y + 7, span - 22, IVORY, true);
            String date = DATE.format(Instant.ofEpochMilli(match.startedAt()));
            String info = I18n.format("replay.mchjong.entry." + (match.hands() == 1 ? "one" : "other"),
                date, match.hands(), I18n.format(match.complete() ? "replay.mchjong.finished" : "replay.mchjong.ongoing"));
            StatisticsUi.drawTrimmed(fontRenderer, info, left + 9, y + 21, span - 22, MUTED, true);
            StatisticsUi.drawTrimmed(fontRenderer, replayTitle(match), left + 9, y + 33, span - 22, GOLD, true);
            String rankLine = standings(match);
            if (!rankLine.isEmpty())
                StatisticsUi.drawTrimmed(fontRenderer, rankLine, left + 9, y + 46, span - 22, MUTED, true);
        }
        StatisticsUi.endScissor();
        int content = matches.size() * ROW;
        if (content > lh) {
            int track = lh - 8, thumb = Math.max(16, track * lh / content);
            int ty = listTop + 4 + scroll * (track - thumb) / Math.max(1, content - lh);
            drawRect(left + span - 5, listTop + 4, left + span - 3, listBottom - 4, 0xff3e6b5c);
            drawRect(left + span - 5, ty, left + span - 3, ty + thumb, GOLD);
        }

        int half = (span - 6) / 2;
        boolean canOpen = !loading && !matches.isEmpty();
        boolean canDelete = canOpen && !local;
        button(left, actionsY, half, 22, I18n.format("replay.mchjong.open"),
            canOpen ? Style.PRIMARY : Style.DISABLED, canOpen && hit(hx, hy, left, actionsY, half, 22));
        button(left + (span + 6) / 2, actionsY, half, 22, I18n.format("replay.mchjong.delete"),
            canDelete ? Style.DANGER : Style.DISABLED, canDelete && hit(hx, hy, left + (span + 6) / 2, actionsY, half, 22));

        boolean prev = !loading && index.page() > 0;
        boolean next = !loading && index.more();
        iconButton(left, footerY, 35, 22, Icon.LEFT, prev ? Style.TILE : Style.DISABLED,
            prev && hit(hx, hy, left, footerY, 35, 22));
        button(width / 2 - 55, footerY, 110, 22, I18n.format("gui.done"),
            Style.TILE, hit(hx, hy, width / 2 - 55, footerY, 110, 22));
        iconButton(left + span - 35, footerY, 35, 22, Icon.RIGHT, next ? Style.TILE : Style.DISABLED,
            next && hit(hx, hy, left + span - 35, footerY, 35, 22));

        if (menu != null) {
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
        } else {
            if (hit(mx, my, varX, filterY, variantW, 20))
                drawHoveringText(I18n.format("replay.mchjong.filter_variant"), mx, my);
            else if (hit(mx, my, stX, filterY, completionW, 20))
                drawHoveringText(I18n.format("replay.mchjong.filter_status"), mx, my);
            else if (hoveredUuid != null && hit(mx, my, left, listTop, span, lh))
                drawHoveringText(hoveredUuid, mx, my);
        }
    }

    @Override protected void mouseClicked(int mx, int my, int button) throws IOException {
        if (button != 0) return;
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
        search.mouseClicked(mx, my, button);
        if (!loading && hit(mx, my, left + span - 136, searchY, 58, 20)) {
            playClick();
            search();
            return;
        }
        if (!loading && hit(mx, my, left + span - 74, searchY, 74, 20)) {
            playClick();
            request(0, index.variant(), index.completion(), !index.oldestFirst());
            return;
        }
        if (offlineParent == null && hit(mx, my, left, filterY, sourceW, 20)) {
            playClick();
            toggleSource();
            return;
        }
        int gap = 4;
        int varX = left + sourceW + gap;
        int stX = varX + variantW + gap;
        if (!loading && hit(mx, my, varX, filterY, variantW, 20)) {
            playClick();
            var items = new ArrayList<MenuItem>();
            for (String v : variants) items.add(new MenuItem(variantLabel(v), v.equals(index.variant()),
                () -> request(0, v, index.completion(), index.oldestFirst())));
            openMenu(varX, filterY, variantW, 20, items);
            return;
        }
        if (!loading && hit(mx, my, stX, filterY, completionW, 20)) {
            playClick();
            var items = new ArrayList<MenuItem>();
            for (var c : ReplayMatch.CompletionFilter.values())
                items.add(new MenuItem(statusLabel(c), c == index.completion(),
                    () -> request(0, index.variant(), c, index.oldestFirst())));
            openMenu(stX, filterY, completionW, 20, items);
            return;
        }
        if (hit(mx, my, left, listTop, span, listHeight())) {
            int row = (my - listTop + scroll) / ROW;
            if (row >= 0 && row < index.matches().size()) {
                long now = Minecraft.getSystemTime();
                boolean doubleClick = row == selected && now - lastClickAt < 250L;
                selected = row;
                lastClickAt = now;
                playClick();
                if (doubleClick) open(row);
                return;
            }
        }
        int half = (span - 6) / 2;
        if (!loading && !index.matches().isEmpty()) {
            if (hit(mx, my, left, actionsY, half, 22)) {
                playClick();
                open(selected);
                return;
            }
            if (!local && hit(mx, my, left + (span + 6) / 2, actionsY, half, 22)) {
                playClick();
                show(new DeleteReplayScreen(this, index.matches().get(selected)));
                return;
            }
        }
        if (!loading && index.page() > 0 && hit(mx, my, left, footerY, 35, 22)) {
            playClick();
            request(index.page() - 1, index.variant(), index.completion(), index.oldestFirst());
            return;
        }
        if (!loading && index.more() && hit(mx, my, left + span - 35, footerY, 35, 22)) {
            playClick();
            request(index.page() + 1, index.variant(), index.completion(), index.oldestFirst());
            return;
        }
        if (hit(mx, my, width / 2 - 55, footerY, 110, 22)) {
            playClick();
            back();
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
        scroll += delta * ROW;
        clampScroll();
    }

    @Override protected void keyTyped(char character, int key) throws IOException {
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
        if (search.isFocused()) {
            if (key == Keyboard.KEY_ESCAPE) back();
            else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) search();
            else if (key == Keyboard.KEY_DOWN) {
                search.setFocused(false);
                moveSelection(1);
            } else search.textboxKeyTyped(character, key);
            return;
        }
        switch (key) {
            case Keyboard.KEY_ESCAPE -> back();
            case Keyboard.KEY_UP -> moveSelection(-1);
            case Keyboard.KEY_DOWN -> moveSelection(1);
            case Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER, Keyboard.KEY_SPACE -> open(selected);
            case Keyboard.KEY_DELETE -> {
                if (!local && !loading && !index.matches().isEmpty())
                    show(new DeleteReplayScreen(this, index.matches().get(selected)));
            }
            default -> super.keyTyped(character, key);
        }
    }
}
