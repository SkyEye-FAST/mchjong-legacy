package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

final class ReplayListScreen extends ReplayPage {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault());
    private final ReplayMatch.Index server;
    private GuiScreen offlineParent;
    private ReplayMatch.Index index;
    private ReplayFiles.Catalog catalog;
    private List<ReplayFiles.Entry> entries = List.of();
    private boolean local, loading, invalid;
    private int generation;
    private final List<String> variants = new ArrayList<>();
    private GuiTextField search;
    private int left, span;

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
        span = Math.min(480, width - 24);
        left = (width - span) / 2;
        String text = search == null ? index.search() : search.getText();
        search = new GuiTextField(0, fontRenderer, left, 10, span - 82, 19);
        search.setMaxStringLength(80);
        search.setTextColor(MahjongUi.IVORY);
        search.setText(text);
        Keyboard.enableRepeatEvents(true);
        addButton(new MahjongUi.Button(15, left + span - 78, 10, 78, 19, I18n.format("replay.mchjong.search")));
        int fourth = (span - 9) / 4;
        var source = addButton(new MahjongUi.Button(19, left, 32, fourth, 19,
            I18n.format(local ? "replay.mchjong.source.local" : "replay.mchjong.source.server"),
            local ? MahjongUi.Style.PRIMARY : MahjongUi.Style.TILE));
        String variant = index.variant().isEmpty() ? "replay.mchjong.all_variants" : "variant.mchjong." + index.variant();
        addButton(new MahjongUi.Button(16, left + fourth + 3, 32, fourth, 19, I18n.format(variant)));
        String status = switch (index.completion()) {
            case ALL -> "all_statuses";
            case FINISHED -> "finished";
            case ONGOING -> "ongoing";
        };
        addButton(new MahjongUi.Button(17, left + 2 * fourth + 6, 32, fourth, 19, I18n.format("replay.mchjong." + status)));
        addButton(new MahjongUi.Button(18, left + 3 * fourth + 9, 32, span - 3 * fourth - 9, 19,
            I18n.format(index.oldestFirst() ? "replay.mchjong.oldest" : "replay.mchjong.newest")));
        int row = Math.min(26, (height - 88) / Math.max(1, index.matches().size()));
        String remove = I18n.format("replay.mchjong.delete");
        int entryWidth = local ? span : span - Math.min(76, fontRenderer.getStringWidth(remove) + 16);
        for (int i = 0; i < index.matches().size(); i++) {
            var match = index.matches().get(i);
            String title = I18n.format("replay.mchjong.entry." + (match.hands() == 1 ? "one" : "other"),
                I18n.format("variant.mchjong." + match.variant().key()), match.hands(),
                DATE.format(Instant.ofEpochMilli(match.updatedAt())));
            String names = String.join(", ", match.names());
            String entry = fontRenderer.trimStringToWidth(title + "   " + names, entryWidth - 12);
            addButton(new GuiButton(i, left, 55 + i * row, entryWidth, row - 1, entry) {
                @Override public void drawButton(Minecraft client, int mouseX, int mouseY, float partialTicks) {
                    hovered = mousePressed(client, mouseX, mouseY);
                    MahjongUi.groove(x, y, width, height, false, hovered);
                    drawString(client.fontRenderer, displayString, x + 6, y + (height - 8) / 2, MahjongUi.IVORY);
                }
            });
            if (!local) addButton(new MahjongUi.Button(20 + i, left + entryWidth + 3, 55 + i * row,
                span - entryWidth - 3, row - 1, remove));
        }
        if (index.page() > 0) addButton(new MahjongUi.Button(12, left, height - 29, 28, 19, MahjongUi.Icon.LEFT));
        if (index.more()) addButton(new MahjongUi.Button(13, left + span - 112, height - 29, 28, 19, MahjongUi.Icon.RIGHT));
        addButton(new MahjongUi.Button(14, left + span - 78, height - 29, 78, 19, I18n.format("gui.done")));
        if (loading) for (var button : buttonList) button.enabled = button.id == 14 || button.id == 19;
        if (offlineParent != null) source.enabled = false;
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

    @Override protected void keyTyped(char character, int key) throws IOException {
        if (key == Keyboard.KEY_ESCAPE) back();
        else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            search();
        } else if (!search.textboxKeyTyped(character, key)) super.keyTyped(character, key);
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        search.mouseClicked(x, y, button);
        super.mouseClicked(x, y, button);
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
        if (local) {
            index = new ReplayMatch.Index(0, server.search(), server.oldestFirst(), List.of(), false, server.variant(), server.completion());
            scan();
        } else {
            index = server;
            search.setText(server.search());
            setWorldAndResolution(mc, width, height);
        }
    }

    private void scan() {
        int request = ++generation;
        loading = true;
        invalid = false;
        var dir = ReplayFiles.directory(mc.gameDir.toPath());
        setWorldAndResolution(mc, width, height);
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
        setWorldAndResolution(mc, width, height);
    }

    private void open(int row) {
        if (!local) {
            mc.player.sendChatMessage("/mchjong replay " + index.matches().get(row).id());
            return;
        }
        var entry = entries.get(row);
        int request = ++generation;
        loading = true;
        invalid = false;
        setWorldAndResolution(mc, width, height);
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
        setWorldAndResolution(mc, width, height);
    }

    @Override protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case 12, 13 -> request(index.page() + (button.id == 12 ? -1 : 1), index.variant(), index.completion(), index.oldestFirst());
            case 14 -> back();
            case 15 -> search();
            case 16 -> request(0, variants.get((variants.indexOf(index.variant()) + 1) % variants.size()),
                index.completion(), index.oldestFirst());
            case 17 -> {
                var statuses = ReplayMatch.CompletionFilter.values();
                request(0, index.variant(), statuses[(index.completion().ordinal() + 1) % statuses.length], index.oldestFirst());
            }
            case 18 -> request(0, index.variant(), index.completion(), !index.oldestFirst());
            case 19 -> toggleSource();
            default -> {
                if (button.id < 12) open(button.id);
                else if (!local && button.id >= 20) show(new DeleteReplayScreen(this, index.matches().get(button.id - 20)));
            }
        }
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        MahjongUi.panel(0, 0, width, height);
        MahjongUi.editBox(search);
        if (!search.isFocused() && search.getText().isEmpty())
            drawString(fontRenderer, I18n.format("replay.mchjong.search_hint"), left + 4, 15, MahjongUi.MUTED);
        String note = I18n.format("replay.mchjong.archive_note", index.page() + 1);
        if (loading) note = "...";
        else if (invalid) note = I18n.format("replay.mchjong.local_invalid");
        else if (local && catalog != null && catalog.skipped() > 0)
            note = (index.page() + 1) + "  ·  " + I18n.format("replay.mchjong.local_skipped."
                + (catalog.skipped() == 1 ? "one" : "other"), catalog.skipped());
        MahjongUi.centered(note, left + (span - 84) / 2, height - 24, span - 148,
            invalid ? MahjongUi.NEGATIVE : MahjongUi.GOLD);
        if (index.matches().isEmpty()) {
            boolean filtered = !index.search().isEmpty() || !index.variant().isEmpty()
                || index.completion() != ReplayMatch.CompletionFilter.ALL;
            String empty = local && (catalog == null || catalog.files().isEmpty()) ? "replay.mchjong.local_empty"
                : filtered ? "replay.mchjong.no_matches" : "replay.mchjong.empty";
            if (!loading && !invalid) MahjongUi.centered(I18n.format(empty), width / 2, height / 2, span, MahjongUi.IVORY);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
        for (var button : buttonList) {
            if (button.id < 12 && button.isMouseOver()) {
                var match = index.matches().get(button.id);
                var lines = new ArrayList<String>();
                lines.add(I18n.format(match.complete() ? "replay.mchjong.finished" : "replay.mchjong.ongoing"));
                for (int i = 0; i < match.names().size(); i++) {
                    String name = match.names().get(i);
                    lines.add(match.complete() ? "#" + match.finalRanks().get(i) + "  " + name + "   " + match.score(i) : name);
                }
                lines.add(match.id().toString());
                drawHoveringText(lines, mouseX, mouseY);
            }
        }
    }
}
