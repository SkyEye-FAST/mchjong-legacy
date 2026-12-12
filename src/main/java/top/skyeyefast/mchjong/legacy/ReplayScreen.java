package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.text.TextComponentTranslation;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.CalculatorImports;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;

final class ReplayScreen extends GuiScreen {
    private final ReplayMatch match;
    private final ReplayListScreen parent;
    private List<ReplayFrame> frames;
    private int hand;
    private int step;
    private int ticks;
    private boolean playing;
    private GuiButton play;
    private GuiButton calculate;
    private List<CalculatorInput> wins;

    private ReplayScreen(ReplayMatch match, ReplayListScreen parent) {
        this.match = match;
        this.parent = parent;
        frames = ReplayFrame.timeline(match, 0);
    }

    static void receive(TableNetwork.Replay packet) {
        var client = Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.player == null || client.player.openContainer != client.player.inventoryContainer) return;
            try {
                if (packet.index) client.displayGuiScreen(new ReplayListScreen(ReplayCodec.decode(packet.json, ReplayMatch.Index.class)));
                else client.displayGuiScreen(new ReplayScreen(ReplayCodec.decode(packet.json, ReplayMatch.class),
                    client.currentScreen instanceof ReplayListScreen list ? list : null));
            } catch (RuntimeException invalid) {
                client.player.sendMessage(new TextComponentTranslation("message.mchjong.replay_unavailable"));
            }
        });
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void initGui() {
        int x = width / 2 - 149;
        int y = height - 28;
        addButton(new MahjongUi.Button(0, x, y, 34, 20, "<<"));
        addButton(new MahjongUi.Button(1, x + 37, y, 30, 20, "<"));
        play = addButton(new MahjongUi.Button(2, x + 70, y, 70, 20, ""));
        addButton(new MahjongUi.Button(3, x + 143, y, 30, 20, ">"));
        addButton(new MahjongUi.Button(4, x + 176, y, 34, 20, ">>"));
        addButton(new MahjongUi.Button(5, x + 218, y, 80, 20, I18n.format("gui.done")));
        String label = I18n.format("calculator.mchjong.open");
        int size = fontRenderer.getStringWidth(label) + 14;
        calculate = addButton(new MahjongUi.Button(6, width - 12 - size, 7, size, 19, label));
        refresh();
    }

    private void refresh() {
        play.displayString = I18n.format(playing ? "replay.mchjong.pause" : "replay.mchjong.play");
        buttonList.get(0).enabled = hand > 0;
        buttonList.get(1).enabled = step > 0;
        buttonList.get(3).enabled = step + 1 < frames.size();
        buttonList.get(4).enabled = hand + 1 < match.handCount();
        boolean last = step == frames.size() - 1;
        if (last && wins == null) wins = CalculatorImports.fromReplay(match, hand);
        calculate.visible = last && !wins.isEmpty();
    }

    private void move(int action) {
        ticks = 0;
        if (action != 2) playing = false;
        switch (action) {
            case 0, 4 -> {
                int next = hand + (action == 0 ? -1 : 1);
                if (next >= 0 && next < match.handCount()) {
                    frames = ReplayFrame.timeline(match, next);
                    wins = null;
                    hand = next;
                    step = 0;
                }
            }
            case 1 -> step = Math.max(0, step - 1);
            case 2 -> {
                if (step == frames.size() - 1) step = 0;
                playing = !playing;
            }
            case 3 -> step = Math.min(frames.size() - 1, step + 1);
            case 5 -> mc.displayGuiScreen(parent);
            case 6 -> mc.displayGuiScreen(new CalculatorScreen(this, wins));
        }
        refresh();
    }

    @Override public void updateScreen() {
        if (playing && ++ticks >= 10) {
            ticks = 0;
            if (++step == frames.size() - 1) playing = false;
            refresh();
        }
    }

    @Override protected void actionPerformed(GuiButton button) { move(button.id); }

    @Override protected void keyTyped(char character, int code) throws IOException {
        switch (code) {
            case Keyboard.KEY_LBRACKET -> move(0);
            case Keyboard.KEY_LEFT -> move(1);
            case Keyboard.KEY_SPACE -> move(2);
            case Keyboard.KEY_RIGHT -> move(3);
            case Keyboard.KEY_RBRACKET -> move(4);
            case Keyboard.KEY_ESCAPE -> move(5);
            default -> super.keyTyped(character, code);
        }
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        if (button == 0 && y >= height - 44 && y < height - 30 && x >= 12 && x <= width - 12) {
            playing = false;
            step = Math.round((x - 12f) * (frames.size() - 1) / (width - 24));
            refresh();
        } else super.mouseClicked(x, y, button);
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        MahjongUi.panel(0, 0, width, height);
        String variant = I18n.format("variant.mchjong." + match.variant().key());
        fontRenderer.drawStringWithShadow(variant + "   " + (hand + 1) + " / " + match.handCount(), 12, 9, 0xffffd476);
        String progress = I18n.format("replay.mchjong.step", step + 1, frames.size());
        if (!calculate.visible)
            fontRenderer.drawStringWithShadow(progress, width - 12 - fontRenderer.getStringWidth(progress), 9, 0xfff9efd4);
        var players = frames.get(step).players();
        int row = (height - 74) / players.size();
        int size = Math.min(22, (row - 5) / 3);
        for (int i = 0; i < players.size(); i++) {
            int y = 29 + i * row;
            var p = players.get(i);
            var seat = p.seat();
            MahjongUi.groove(10, y, width - 20, row - 2, false, false);
            var member = match.participants().get(i);
            String name = member.bot() ? I18n.format("legacy.mchjong.bot", i + 1) : member.name();
            fontRenderer.drawStringWithShadow(fontRenderer.trimStringToWidth(name, 71), 15, y + 5, 0xfff9efd4);
            fontRenderer.drawStringWithShadow(Long.toString(seat.points()), 15, y + 18, 0xffffd476);
            int space = width - 105;
            int w = Math.min(size, (space - 6) / Math.max(1, p.hand().size() + seat.publicTiles().size()));
            TableScreen.line(p.hand(), 90, y + 1, space, w);
            TableScreen.line(seat.publicTiles(), 96 + w * p.hand().size(), y + 1, space, w);
            TableScreen.line(seat.river(), 90, y + 2 + size * 3 / 2, space, size);
        }
        int cursor = 12 + (width - 24) * step / Math.max(1, frames.size() - 1);
        drawRect(12, height - 39, width - 12, height - 36, 0xff66877c);
        drawRect(12, height - 39, cursor, height - 36, 0xffffd476);
        drawRect(cursor - 2, height - 42, cursor + 2, height - 33, 0xfff9efd4);
        super.drawScreen(mouseX, mouseY, partialTicks);
        for (var button : buttonList) {
            if (!button.isMouseOver() || button.id == 2 || button.id >= 5) continue;
            String direction = button.id < 2 ? "previous_" : "next_";
            String unit = button.id == 0 || button.id == 4 ? "hand" : "step";
            drawHoveringText(I18n.format("replay.mchjong." + direction + unit), mouseX, mouseY);
        }
    }
}
