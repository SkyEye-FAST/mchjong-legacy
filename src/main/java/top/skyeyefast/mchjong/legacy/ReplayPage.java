package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import net.minecraft.client.gui.GuiScreen;

/** Replays can be standalone or hosted by the open table container. */
abstract class ReplayPage extends GuiScreen {
    final void show(ReplayPage next) {
        if (mc.currentScreen instanceof TableScreen table) table.archive(next);
        else mc.displayGuiScreen(next);
    }

    final void type(char character, int key) throws IOException { keyTyped(character, key); }
    final void click(int x, int y, int button) throws IOException { mouseClicked(x, y, button); }
    final void drag(int x, int y, int button, long elapsed) { mouseClickMove(x, y, button, elapsed); }
    final void release(int x, int y, int button) { mouseReleased(x, y, button); }
}
