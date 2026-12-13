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
}
