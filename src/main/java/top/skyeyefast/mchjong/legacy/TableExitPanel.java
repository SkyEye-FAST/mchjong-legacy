package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;
import static top.skyeyefast.mchjong.legacy.TableNetwork.Kind.*;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;

/** In-screen exit confirmation modal (keeping TableContainer open) and exit-vote overlay. */
final class TableExitPanel extends Gui {
    private final TableScreen screen;
    private boolean confirming;
    private boolean confirmLobby;
    private UUID confirmIncarnation;
    private long confirmDecision;
    private boolean focusConfirm;

    TableExitPanel(TableScreen screen) { this.screen = screen; }

    boolean confirming() { return confirming; }

    void request(TableView view) {
        if (view == null) return;
        boolean needsConfirm = view.lobby() != null
            ? view.viewer() >= 0 && view.viewer() == view.host()
            : view.members().stream().filter(m -> !m.name().isEmpty() && !m.bot() && !m.maid()).count() == 1;
        if (!needsConfirm) {
            screen.choose(EXIT, view.roomDecision(), 0);
            return;
        }
        confirming = true;
        confirmLobby = view.lobby() != null;
        confirmIncarnation = view.incarnation();
        confirmDecision = view.roomDecision();
        focusConfirm = false;
    }

    void sync(TableView next) {
        if (!confirming) return;
        if (next == null || !confirmIncarnation.equals(next.incarnation())
                || confirmLobby != (next.lobby() != null)
                || next.exitVote() != null || next.finished()) {
            confirming = false;
        }
    }

    void drawConfirm() {
        var font = Minecraft.getMinecraft().fontRenderer;
        drawRect(0, 0, screen.width, screen.height, 0xa0060c0a);
        int span = Math.min(320, screen.width - 32);
        int left = (screen.width - span) / 2;
        int top = screen.height / 2 - 44;
        panel(left - 12, top - 12, span + 24, 108);
        String title = I18n.format(confirmLobby ? "room.mchjong.dissolve" : "ui.mchjong.exit");
        centered(title, screen.width / 2, top + 4, span, IVORY);
        String note = I18n.format(confirmLobby ? "ui.mchjong.exit_confirm_note" : "ui.mchjong.exit_confirm_match_note");
        int lineY = top + 22;
        for (String line : font.listFormattedStringToWidth(note, span)) {
            if (lineY + 10 > top + 58) break;
            font.drawStringWithShadow(line, left, lineY, MUTED);
            lineY += 10;
        }
        int btnY = top + 64;
        int half = (span - 6) / 2;
        screen.button(left, btnY, half, I18n.format("gui.cancel"), Style.TILE, () -> confirming = false);
        if (!focusConfirm) outline(left - 1, btnY - 1, half + 2, 21, BRASS);
        int rightX = left + span - half;
        screen.button(rightX, btnY, half, title, Style.DANGER, () -> {
            long token = confirmDecision;
            confirming = false;
            screen.choose(EXIT, token, 0);
        });
        if (focusConfirm) outline(rightX - 1, btnY - 1, half + 2, 21, BRASS);
    }

    boolean keyTyped(int key) {
        if (!confirming) return false;
        if (key == Keyboard.KEY_ESCAPE) {
            confirming = false;
            return true;
        }
        if (key == Keyboard.KEY_TAB || key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) {
            focusConfirm = !focusConfirm;
            return true;
        }
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER || key == Keyboard.KEY_SPACE) {
            long token = confirmDecision;
            boolean send = focusConfirm;
            confirming = false;
            if (send) screen.choose(EXIT, token, 0);
            return true;
        }
        return true;
    }

    void drawVote(TableView view) {
        var vote = view.exitVote();
        if (vote == null || view.viewer() < 0) return;
        var font = Minecraft.getMinecraft().fontRenderer;
        int span = Math.min(320, screen.width - 24);
        int left = (screen.width - span) / 2;
        int top = screen.height / 2 - 64;
        drawRect(left - 6, top, left + span + 6, top + 120, 0xff1f4d42);
        outline(left - 6, top, span + 12, 120, GOLD);
        centered(I18n.format("ui.mchjong.exit_title"), screen.width / 2, top + 9, span - 12, GOLD);
        int requesterY = top + 25;
        String requester = I18n.format("ui.mchjong.exit_requester", screen.name(vote.requester()));
        for (String line : font.listFormattedStringToWidth(requester, span - 12)) {
            if (requesterY > top + 38) break;
            centered(line, screen.width / 2, requesterY, span - 12, IVORY);
            requesterY += 10;
        }
        String statusKey = vote.secondsLeft() == 1 ? "ui.mchjong.exit_status.one" : "ui.mchjong.exit_status.other";
        String status = I18n.format(statusKey, vote.agreed().size(), vote.required(), vote.secondsLeft());
        centered(status, screen.width / 2, top + 50, span - 12, GOLD);
        int noteY = top + 65;
        for (String line : font.listFormattedStringToWidth(I18n.format("ui.mchjong.exit_paused"), span - 12)) {
            if (noteY + 10 > screen.height / 2 + 26) break;
            centered(line, screen.width / 2, noteY, span - 12, MUTED);
            noteY += 10;
        }
        int y = screen.height / 2 + 30;
        int half = (span - 4) / 2;
        boolean agreed = vote.agreed().contains(view.viewer());
        if (agreed) {
            MahjongUi.button(left, y, half, 19, I18n.format("ui.mchjong.exit_agree"), Style.DISABLED, false);
        } else {
            screen.button(left, y, half, I18n.format("ui.mchjong.exit_agree"), Style.PRIMARY,
                () -> screen.choose(AGREE, vote.id(), 0));
        }
        screen.button(left + (span + 4) / 2, y, half, I18n.format("ui.mchjong.exit_reject"), Style.TILE,
            () -> screen.choose(DECLINE, vote.id(), 0));
    }
}
