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
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

final class ReplayListScreen extends GuiScreen {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault());
    private final ReplayMatch.Index index;
    private final List<String> variants = new ArrayList<>();
    private GuiTextField search;
    private int left, span;

    ReplayListScreen(ReplayMatch.Index index) {
        this.index = index;
        variants.add("");
        for (var variant : MahjongVariant.values()) {
            if (VariantDefinitions.keepsRecords(variant)) variants.add(variant.key());
        }
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void initGui() {
        span = Math.min(480, width - 24);
        left = (width - span) / 2;
        String text = search == null ? index.search() : search.getText();
        search = new GuiTextField(0, fontRenderer, left + 5, 16, span - 92, 10);
        search.setMaxStringLength(80);
        search.setEnableBackgroundDrawing(false);
        search.setText(text);
        Keyboard.enableRepeatEvents(true);
        addButton(new MahjongUi.Button(15, left + span - 78, 10, 78, 19, I18n.format("replay.mchjong.search")));
        int third = (span - 6) / 3;
        String variant = index.variant().isEmpty() ? "replay.mchjong.all_variants" : "variant.mchjong." + index.variant();
        addButton(new MahjongUi.Button(16, left, 32, third, 19, I18n.format(variant)));
        String status = switch (index.completion()) {
            case ALL -> "all_statuses";
            case FINISHED -> "finished";
            case ONGOING -> "ongoing";
        };
        addButton(new MahjongUi.Button(17, left + third + 3, 32, third, 19, I18n.format("replay.mchjong." + status)));
        addButton(new MahjongUi.Button(18, left + 2 * third + 6, 32, span - 2 * third - 6, 19,
            I18n.format(index.oldestFirst() ? "replay.mchjong.oldest" : "replay.mchjong.newest")));
        int row = Math.min(26, (height - 88) / Math.max(1, index.matches().size()));
        for (int i = 0; i < index.matches().size(); i++) {
            var match = index.matches().get(i);
            String title = I18n.format("replay.mchjong.entry." + (match.hands() == 1 ? "one" : "other"),
                I18n.format("variant.mchjong." + match.variant().key()), match.hands(),
                DATE.format(Instant.ofEpochMilli(match.updatedAt())));
            String names = String.join(", ", match.names());
            String entry = fontRenderer.trimStringToWidth(title + "   " + names, span - 12);
            addButton(new GuiButton(i, left, 55 + i * row, span, row - 1, entry) {
                @Override public void drawButton(Minecraft client, int mouseX, int mouseY, float partialTicks) {
                    hovered = mousePressed(client, mouseX, mouseY);
                    MahjongUi.groove(x, y, width, height, false, hovered);
                    drawString(client.fontRenderer, displayString, x + 6, y + (height - 8) / 2, 0xfff9efd4);
                }
            });
        }
        if (index.page() > 0) addButton(new MahjongUi.Button(12, left, height - 29, 28, 19, "<"));
        if (index.more()) addButton(new MahjongUi.Button(13, left + span - 112, height - 29, 28, 19, ">"));
        addButton(new MahjongUi.Button(14, left + span - 78, height - 29, 78, 19, I18n.format("gui.done")));
    }

    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); }
    @Override public void updateScreen() { search.updateCursorCounter(); }

    @Override protected void keyTyped(char character, int key) throws IOException {
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            request(0, index.variant(), index.completion(), index.oldestFirst());
        } else if (!search.textboxKeyTyped(character, key)) super.keyTyped(character, key);
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        search.mouseClicked(x, y, button);
        if (x >= left && x < left + span - 82 && y >= 10 && y < 29) search.setFocused(true);
        super.mouseClicked(x, y, button);
    }

    private void request(int page, String variant, ReplayMatch.CompletionFilter completion, boolean oldest) {
        String query = search.getText().strip();
        if (!query.equals(index.search())) page = 0;
        mc.player.sendChatMessage("/mchjong replays " + (page + 1) + (oldest ? " oldest " : " newest ")
            + (variant.isEmpty() ? "all" : variant) + " " + completion.name().toLowerCase(Locale.ROOT)
            + (query.isEmpty() ? "" : " " + query));
    }

    @Override protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case 12, 13 -> request(index.page() + (button.id == 12 ? -1 : 1), index.variant(), index.completion(), index.oldestFirst());
            case 14 -> mc.displayGuiScreen(null);
            case 15 -> request(0, index.variant(), index.completion(), index.oldestFirst());
            case 16 -> request(0, variants.get((variants.indexOf(index.variant()) + 1) % variants.size()),
                index.completion(), index.oldestFirst());
            case 17 -> {
                var statuses = ReplayMatch.CompletionFilter.values();
                request(0, index.variant(), statuses[(index.completion().ordinal() + 1) % statuses.length], index.oldestFirst());
            }
            case 18 -> request(0, index.variant(), index.completion(), !index.oldestFirst());
            default -> mc.player.sendChatMessage("/mchjong replay " + index.matches().get(button.id).id());
        }
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        MahjongUi.panel(0, 0, width, height);
        MahjongUi.groove(left, 10, span - 82, 19, false, search.isFocused());
        search.drawTextBox();
        if (!search.isFocused() && search.getText().isEmpty())
            drawString(fontRenderer, I18n.format("replay.mchjong.search_hint"), left + 5, 16, 0xffbdd3c7);
        MahjongUi.centered(I18n.format("replay.mchjong.archive_note", index.page() + 1),
            left + (span - 84) / 2, height - 24, span - 148, MahjongUi.GOLD);
        if (index.matches().isEmpty()) {
            boolean filtered = !index.search().isEmpty() || !index.variant().isEmpty()
                || index.completion() != ReplayMatch.CompletionFilter.ALL;
            drawCenteredString(fontRenderer, I18n.format(filtered ? "replay.mchjong.no_matches" : "replay.mchjong.empty"),
                width / 2, height / 2, MahjongUi.IVORY);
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
