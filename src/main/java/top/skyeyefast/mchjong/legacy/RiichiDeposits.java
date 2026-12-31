package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;

/** Physical declarations and independently placed Free Play sticks. */
final class RiichiDeposits {
    record Placement(int seat, int layer) {}

    // Between the wind labels and the turn lamp, including their perspective projection.
    static final double IMMERSIVE_LANE = 74.75, IMMERSIVE_WIDTH = 5.5, IMMERSIVE_HEIGHT = 2;
    private RiichiDeposits() {}

    static List<Placement> placements(TableBoardState view) {
        if (view.tableDepositCount() == 0) return List.of();
        var result = new ArrayList<Placement>();
        if (view.freePlaySticks() > 0) {
            // Manual centre sticks have no declaring seat; lay them out evenly and stack where needed.
            for (int i = 0; i < Math.min(128, view.freePlaySticks()); i++)
                result.add(new Placement(i % view.players(), i / view.players()));
        } else {
            for (int seat = 0; seat < view.players(); seat++) {
                if ((view.depositSeats() & (1 << seat)) != 0) result.add(new Placement(seat, 0));
            }
        }
        return List.copyOf(result);
    }

    static void render(ImmersiveTable mesh, TableBoardState view, boolean console, boolean immersive) {
        render(mesh, view, console, immersive, null, false, 0);
    }

    static void render(ImmersiveTable mesh, TableBoardState view, boolean console, boolean immersive,
                       TableAnimator animator, boolean animated, long now) {
        render(mesh, view, console, immersive, animator, animated, now, null);
    }

    static void render(ImmersiveTable mesh, TableBoardState view, boolean console, boolean immersive,
                       TableAnimator animator, boolean animated, long now, List<String> publicSticks) {
        for (var deposit : placements(view)) {
            boolean own = deposit.seat() == view.viewerSeat();
            var stick = ClientPresets.stick(own);
            if (view.viewerSeat() < 0) {
                String id = publicSticks != null && deposit.seat() < publicSticks.size()
                    ? publicSticks.get(deposit.seat()) : VoicePresets.DEFAULT;
                stick = ClientPresets.stick(id);
            } else if (!own && Minecraft.getMinecraft().currentScreen instanceof TableScreen screen
                && screen.currentView() != null && deposit.seat() < screen.currentView().members().size()) {
                String name = screen.currentView().members().get(deposit.seat()).name();
                stick = ClientPresets.stick(ClientVoices.forPlayer(Kind.STICK, name));
            }
            int side = immersive ? TableBoard.side(deposit.seat(), view.viewerSeat(), view.players()) : deposit.seat();
            double length = .22 * 320 * stick.length() / 11.2;
            double width = .022 * 320 * stick.width() / .96;
            double height = .012 * 320 * stick.height() / .4;
            double surface = immersive ? 9 : (console ? .044 : .002) * 320;
            double lane = .136 * 320;
            double progress = view.freePlaySticks() == 0 && animator != null && animated
                ? animator.riichiProgress(deposit.seat(), now, true) : 1.0;
            if (immersive) {
                double targetLane = view.freePlaySticks() > 0 ? 58 : IMMERSIVE_LANE;
                if (view.freePlaySticks() == 0) {
                    width = Math.min(width, IMMERSIVE_WIDTH);
                    height = Math.min(height, IMMERSIVE_HEIGHT);
                    double startLane = TableImmersiveTable.outerRail(side);
                    lane = startLane + (targetLane - startLane) * progress;
                    surface += Math.sin(progress * Math.PI) * 28;
                } else {
                    lane = targetLane;
                }
            } else if (view.freePlaySticks() == 0) {
                double startLane = RiichiTableScene.HAND_Z * 320;
                lane = startLane + (lane - startLane) * progress;
                surface += Math.sin(progress * Math.PI) * 0.09 * 320;
            }
            double bottom = surface + deposit.layer() * (height + .64);
            if (stick.endRod()) mesh.endRodStick(side, lane, length, width, bottom, height);
            else mesh.stick(side, lane, length, width, bottom, height, stick.texture());
        }
    }
}
