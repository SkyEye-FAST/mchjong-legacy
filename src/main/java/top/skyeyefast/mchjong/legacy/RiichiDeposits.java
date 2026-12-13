package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;

/** Four physical lanes: carry-overs are laid first, then this hand's declarations. */
final class RiichiDeposits {
    record Placement(int seat, int layer) {}

    private RiichiDeposits() {}

    static List<Placement> placements(TableBoardState view) {
        int count = Math.clamp(view.riichiSticks(), 0, 128);
        if (count == 0) return List.of();
        int declared = 0;
        for (int seat = 0; seat < view.players(); seat++)
            if (view.seats().get(seat).river().stream().anyMatch(TableBoardState.Discard::riichi)) declared |= 1 << seat;
        int carried = count - Integer.bitCount(declared);
        int[] layers = new int[view.players()];
        var result = new ArrayList<Placement>(count);
        for (int i = 0; i < carried; i++) {
            int seat = i % view.players();
            result.add(new Placement(seat, layers[seat]++));
        }
        for (int seat = 0; seat < view.players() && result.size() < count; seat++)
            if ((declared & (1 << seat)) != 0) result.add(new Placement(seat, layers[seat]));
        return result;
    }

    static void render(ImmersiveTable mesh, TableBoardState view, boolean console, boolean immersive) {
        for (var deposit : placements(view)) {
            boolean own = deposit.seat() == view.viewerSeat();
            var stick = ClientPresets.stick(own);
            if (!own && Minecraft.getMinecraft().currentScreen instanceof TableScreen screen
                && screen.currentView() != null && deposit.seat() < screen.currentView().members().size()) {
                String name = screen.currentView().members().get(deposit.seat()).name();
                stick = ClientPresets.stick(ClientVoices.forPlayer(Kind.STICK, name));
            }
            int side = immersive ? TableBoard.side(deposit.seat(), view.viewerSeat(), view.players()) : deposit.seat();
            double length = .22 * 320 * stick.length() / 11.2;
            double width = .022 * 320 * stick.width() / .96;
            double height = .012 * 320 * stick.height() / .4;
            double surface = immersive ? 9 : (console ? .044 : .002) * 320;
            mesh.stick(side, immersive ? 58 : .136 * 320, length, width,
                surface + deposit.layer() * (height + .64), height, stick.texture());
        }
    }
}
