package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Mouse;

/** A page that stands alone or is hosted by the open table container. */
abstract class ReplayPage extends GuiScreen {
    final void show(ReplayPage next) {
        if (mc.currentScreen instanceof TableScreen table) table.archive(next);
        else mc.displayGuiScreen(next);
    }

    /** Turns the mouse wheel by {@code delta}, positive away from the player. */
    void scroll(int delta) {}

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int delta = Mouse.getEventDWheel();
        if (delta != 0) scroll(delta);
    }

    final void type(char character, int key) throws IOException { keyTyped(character, key); }
    final void click(int x, int y, int button) throws IOException { mouseClicked(x, y, button); }
    final void drag(int x, int y, int button, long elapsed) { mouseClickMove(x, y, button, elapsed); }
    final void release(int x, int y, int button) { mouseReleased(x, y, button); }
}
