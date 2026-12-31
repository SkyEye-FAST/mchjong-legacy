package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.settings.GameSettings;
import org.lwjgl.input.Keyboard;

/** Hosts vanilla GuiControls inside TableScreen.archive so opening keybinds never closes the server container. */
final class KeybindsPage extends ReplayPage {
    private final ReplayPage parent;
    private final Inner controls;

    KeybindsPage(ReplayPage parent, GameSettings options) {
        this.parent = parent;
        this.controls = new Inner(this, options);
    }

    @Override public void setWorldAndResolution(Minecraft mc, int width, int height) {
        super.setWorldAndResolution(mc, width, height);
        controls.setWorldAndResolution(mc, width, height);
    }

    @Override public void initGui() {
        controls.initGui();
    }

    @Override public void onGuiClosed() {
        mc.gameSettings.saveOptions();
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        controls.drawScreen(mouseX, mouseY, partialTicks);
    }

    void forwardMouseInput() throws IOException {
        controls.handleMouseInput();
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        controls.forwardMouseClicked(x, y, button);
    }

    @Override protected void mouseReleased(int x, int y, int button) {
        controls.forwardMouseReleased(x, y, button);
    }

    @Override protected void keyTyped(char character, int key) throws IOException {
        controls.forwardKeyTyped(character, key);
    }

    private void close() {
        mc.gameSettings.saveOptions();
        show(parent);
    }

    private final class Inner extends GuiControls {
        private final GameSettings opts;

        Inner(KeybindsPage owner, GameSettings opts) {
            super(owner, opts);
            this.opts = opts;
        }

        @Override protected void actionPerformed(GuiButton button) throws IOException {
            if (button.id == 200) {
                close();
                return;
            }
            if (button.id == 201) {
                for (var binding : opts.keyBindings) binding.setToDefault();
                net.minecraft.client.settings.KeyBinding.resetKeyBindingArrayAndHash();
                return;
            }
            super.actionPerformed(button);
        }

        void forwardMouseClicked(int x, int y, int button) throws IOException {
            super.mouseClicked(x, y, button);
        }

        void forwardMouseReleased(int x, int y, int button) {
            super.mouseReleased(x, y, button);
        }

        void forwardKeyTyped(char character, int key) throws IOException {
            if (this.buttonId == null && key == Keyboard.KEY_ESCAPE) {
                close();
                return;
            }
            super.keyTyped(character, key);
        }
    }
}
