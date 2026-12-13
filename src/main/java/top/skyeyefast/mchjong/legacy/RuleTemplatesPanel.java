package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;

final class RuleTemplatesPanel {
    private final LobbyUi ui;
    private final MatchRules draft;
    private final RuleTemplates store;
    private final Function<MatchRules, String> reason;
    private final Consumer<MatchRules> done;
    private List<Map.Entry<String, MatchRules>> entries = List.of();
    private GuiTextField name;
    private int page, pages;
    private String notice;
    private boolean unreadable;

    RuleTemplatesPanel(LobbyUi ui, MatchRules draft, Function<MatchRules, String> reason, Consumer<MatchRules> done) {
        this.ui = ui;
        this.draft = draft;
        this.reason = reason;
        this.done = done;
        store = new RuleTemplates(ui.mc.gameDir.toPath().resolve("config/mchjong/rule-templates"), draft);
        refresh();
    }

    private void refresh() {
        try {
            entries = new ArrayList<>(store.list().entrySet());
            unreadable = false;
        } catch (IOException e) {
            notice = format("rules.mchjong.templates.invalid");
            unreadable = true;
        }
    }

    private void save(String key) {
        try {
            store.save(key, draft);
            name.setText("");
            notice = format("rules.mchjong.templates.saved", key);
            refresh();
        } catch (IOException failure) {
            notice = format("settings.mchjong.save_failed");
        }
    }

    private void load(String key) {
        refresh();
        if (unreadable) return;
        for (var entry : entries) {
            if (!key.equals(entry.getKey())) continue;
            String error = reason.apply(entry.getValue());
            if (error == null) done.accept(entry.getValue());
            else notice = error;
            return;
        }
        notice = format("rules.mchjong.templates.invalid");
    }

    private void delete(String key) {
        try {
            store.delete(key);
            notice = null;
            refresh();
        } catch (IOException failure) {
            notice = format("settings.mchjong.save_failed");
        }
    }

    void draw() {
        int span = Math.min(464, ui.screen.width - 40);
        int desired = Math.clamp(entries.size() + 1, 4, 8) * 24 + 16;
        int height = Math.min(Math.min(300, ui.screen.height - 16), 94 + desired);
        int x = (ui.screen.width - span) / 2, top = (ui.screen.height - height) / 2;
        int content = top + 36, footer = top + height - 32, paging = footer - 26;
        panel(x - 12, top, span + 24, height);
        ui.large(format("rules.mchjong.templates.title"), x, top + 10, IVORY);
        int saveWidth = Math.clamp(span / 4, 54, 76), fieldWidth = span - saveWidth - 4;
        if (name == null || name.width != fieldWidth) {
            String typed = name == null ? "" : name.getText();
            name = new GuiTextField(0, ui.font, x, content, fieldWidth, 20);
            name.setMaxStringLength(RuleTemplates.MAX_NAME);
            name.setText(typed);
            name.setFocused(true);
        }
        ui.field(name, x, content, true);
        if (!name.isFocused() && name.getText().isEmpty())
            ui.text(format("rules.mchjong.templates.name"), x + 5, content + 6, fieldWidth - 10, LobbyUi.MUTED);
        String key = name.getText().trim();
        boolean full = entries.size() >= RuleTemplates.MAX_TEMPLATES && entries.stream().noneMatch(e -> e.getKey().equals(key));
        ui.control(x + span - saveWidth, content, saveWidth, 20, format("rules.mchjong.templates.save"), Style.PRIMARY,
            unreadable || full || key.isEmpty() ? null : () -> save(key));
        if (full && ui.over(x + span - saveWidth, content, saveWidth, 20))
            ui.hint(format("rules.mchjong.templates.limit", RuleTemplates.MAX_TEMPLATES));

        int rows = Math.max(1, (paging - content - 40) / 24);
        pages = Math.max(1, Math.ceilDiv(entries.size(), rows));
        page = Math.clamp(page, 0, pages - 1);
        if (entries.isEmpty() && !unreadable)
            ui.text(format("rules.mchjong.templates.empty"), x, content + 34, span, LobbyUi.MUTED);
        for (int i = 0; i < rows && page * rows + i < entries.size(); i++) {
            var entry = entries.get(page * rows + i);
            String label = entry.getKey(), error = reason.apply(entry.getValue());
            int y = content + 28 + i * 24;
            ui.text(label, x, y + 6, span - 128, IVORY);
            ui.control(x + span - 120, y, 58, 20, format("rules.mchjong.templates.load"), Style.TILE,
                error == null ? () -> load(label) : null);
            if (error != null && ui.over(x + span - 120, y, 58, 20)) ui.hint(error);
            ui.control(x + span - 58, y, 58, 20, format("rules.mchjong.templates.delete"), Style.TILE, () -> delete(label));
        }
        if (notice != null) ui.text(notice, x, paging - 12, span, GOLD);
        ui.control(x, paging, 30, 20, "<", Style.TILE, page > 0 ? () -> page-- : null);
        centered((page + 1) + " / " + pages, ui.screen.width / 2, paging + 6, span - 68, IVORY);
        ui.control(x + span - 30, paging, 30, 20, ">", Style.TILE, page + 1 < pages ? () -> page++ : null);
        ui.control(x, footer, span, 20, format("gui.back"), Style.TILE, () -> done.accept(null));
    }

    void scroll(int delta) { page = Math.clamp(page + delta, 0, Math.max(0, pages - 1)); }
    void focus(int x, int y) { if (name != null) name.mouseClicked(x, y, 0); }

    void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) done.accept(null);
        else if (name != null) name.textboxKeyTyped(character, key);
        ui.screen.clearTargets();
    }
}
