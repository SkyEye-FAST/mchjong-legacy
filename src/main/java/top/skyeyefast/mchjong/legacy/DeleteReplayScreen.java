package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.ReplayMatch;

/** Removing a server archive entry always takes an explicit second click. */
final class DeleteReplayScreen extends ReplayPage {
    private final ReplayListScreen parent;
    private final ReplayMatch.Header match;

    DeleteReplayScreen(ReplayListScreen parent, ReplayMatch.Header match) {
        this.parent = parent;
        this.match = match;
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void initGui() {
        int half = Math.min(154, width / 2 - 20);
        addButton(new MahjongUi.Button(0, width / 2 - half - 4, height / 2 + 35, half, 20, I18n.format("gui.cancel")));
        addButton(new MahjongUi.Button(1, width / 2 + 4, height / 2 + 35, half, 20, I18n.format("replay.mchjong.delete"),
            MahjongUi.Style.DANGER));
    }

    @Override protected void actionPerformed(GuiButton button) {
        show(parent);
        if (button.id == 1) parent.delete(match);
    }

    @Override protected void keyTyped(char character, int key) throws IOException {
        if (key == Keyboard.KEY_ESCAPE) show(parent);
        else super.keyTyped(character, key);
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        int cx = width / 2, cy = height / 2, span = Math.min(316, width - 32);
        drawDefaultBackground();
        MahjongUi.panel(cx - span / 2 - 8, cy - 65, span + 16, 130);
        MahjongUi.centered(I18n.format("replay.mchjong.delete_title"), cx, cy - 53, span, MahjongUi.GOLD);
        MahjongUi.centered(String.join(", ", match.names()), cx, cy - 33, span, MahjongUi.IVORY);
        MahjongUi.centered(match.id().toString(), cx, cy - 19, span, MahjongUi.MUTED);
        int y = cy;
        for (var line : fontRenderer.listFormattedStringToWidth(I18n.format("replay.mchjong.delete_note"), span)) {
            MahjongUi.centered(line, cx, y, span, MahjongUi.NEGATIVE);
            y += 11;
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
