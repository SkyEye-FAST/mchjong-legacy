package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.item.ItemStack;
import top.skyeyefast.mchjong.engine.FreePlayProfile;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

/** Dice use the same public roll and six-sided item as the main client's seated table. */
final class TableDice {
    private final ItemStack stack = new ItemStack(MchjongLegacy.DICE);
    private final int[] faces = new int[3];
    private int count;

    void update(TableView view, TableBoardState state) {
        count = 0;
        int allSides = (1 << state.players()) - 1;
        var free = view.freePlay();
        if (free != null) {
            if (free.diceHeld() || free.builtSides() != allSides) return;
            count = free.diceCount();
            for (int i = 0; i < count; i++) faces[i] = i < free.dice().size() ? free.dice().get(i) : 0;
            return;
        }
        var riichi = view.riichi();
        if (riichi != null && riichi.washizu() != null) return;
        var roll = riichi != null ? riichi.handling() : view.scored().handling();
        if (roll == null || roll.diceHeld()) return;
        String phase = riichi != null ? riichi.phase().name() : view.scored().phase();
        if (phase.equals("SHUFFLE") || phase.equals("MATCH_END")
                || phase.equals("BUILD_WALL") && roll.builtWalls() != allSides) return;
        // Before the first roll all faces are zero. The matching profile carries the variant's die count.
        count = roll.diceOne() == 0 ? VariantDefinitions.freePlayProfiles().stream()
            .filter(profile -> profile.variant() == state.seats().getFirst().variant())
            .mapToInt(FreePlayProfile::dice).findFirst().orElse(2) : roll.diceThree() == 0 ? 2 : 3;
        faces[0] = roll.diceOne();
        faces[1] = roll.diceTwo();
        faces[2] = roll.diceThree();
    }

    void render(boolean console, int dealer) {
        float scale = console ? .09f : .12f;
        for (int i = 0; i < count; i++) {
            int face = Math.max(1, faces[i]);
            GlStateManager.pushMatrix();
            if (console) {
                var p = TableGeometry.orient(i == 0 ? -.2 : .2, TableIndicator.CONSOLE_HEIGHT, i == 2 ? -.2 : .2, dealer);
                GlStateManager.translate(p.x, p.y + .3125 * scale, p.z);
            } else {
                GlStateManager.translate(i == 2 ? 0 : i == 0 ? -.065 : .065, .3125 * scale,
                    count == 3 ? i == 2 ? .05 : -.075 : -.06);
            }
            GlStateManager.scale(scale, scale, scale);
            GlStateManager.rotate(face * 17 + i * 23, 0, 1, 0);
            if (face == 2 || face == 5 || face == 6)
                GlStateManager.rotate(face == 2 ? 90 : face == 5 ? -90 : 180, 1, 0, 0);
            if (face == 3 || face == 4) GlStateManager.rotate(face == 3 ? 90 : -90, 0, 0, 1);
            Minecraft.getMinecraft().getRenderItem().renderItem(stack, ItemCameraTransforms.TransformType.NONE);
            GlStateManager.popMatrix();
        }
    }
}
