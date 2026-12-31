package top.skyeyefast.mchjong.legacy;

import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Vec3d;
import top.skyeyefast.mchjong.engine.FreePlayProfile;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

/** Dice use the same public roll and six-sided item as the main client's seated table. */
final class TableDice {
    private final ItemStack stack = new ItemStack(MchjongLegacy.DICE);
    private final int[] faces = new int[3];
    private int count;
    private int areaX, areaY, areaW, areaH;
    private boolean hasArea;

    boolean hasDice() { return count > 0; }

    void updateArea(boolean console, int dealer, Function<Vec3d, TableProjection.Point> project) {
        hasArea = false;
        if (count <= 0) return;
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        float scale = console ? .09f : .12f;
        double halfSize = .3125 * scale;
        for (int i = 0; i < count; i++) {
            Vec3d p = console
                ? TableGeometry.orient(i == 0 ? -.2 : .2, TableGeometry.FELT_Y + TableIndicator.CONSOLE_HEIGHT + halfSize, i == 2 ? -.2 : .2, dealer)
                : new Vec3d(i == 2 ? 0 : i == 0 ? -.065 : .065, TableGeometry.FELT_Y + halfSize, count == 3 ? i == 2 ? .05 : -.075 : -.06);
            var pt = project.apply(p);
            if (pt == null) return;
            left = Math.min(left, pt.x() - 12);
            right = Math.max(right, pt.x() + 12);
            top = Math.min(top, pt.y() - 10);
            bottom = Math.max(bottom, pt.y() + 10);
        }
        areaX = (int) left;
        areaY = (int) top;
        areaW = (int) Math.ceil(right - left);
        areaH = (int) Math.ceil(bottom - top);
        hasArea = true;
    }

    boolean hit(int x, int y) {
        return hasArea && x >= areaX && x < areaX + areaW && y >= areaY && y < areaY + areaH;
    }

    void renderOverlay(int mouseX, int mouseY, boolean canPickUp) {
        if (!hasArea || !hit(mouseX, mouseY)) return;
        if (canPickUp) MahjongUi.outline(areaX, areaY, areaW, areaH, MahjongUi.GOLD);
        var font = Minecraft.getMinecraft().fontRenderer;
        if (faces[0] == 0) {
            if (canPickUp) {
                String msg = I18n.format("action.mchjong.pick_up_dice");
                int w = font.getStringWidth(msg) + 10;
                int x = Math.max(4, mouseX + 12);
                int y = Math.max(4, mouseY - 18);
                MahjongUi.groove(x, y, w, 16, false, false);
                font.drawStringWithShadow(msg, x + 5, y + 4, MahjongUi.IVORY);
            }
            return;
        }
        int total = 0;
        for (int i = 0; i < count; i++) total += faces[i];
        int width = 28 * count + 10 + font.getStringWidth(Integer.toString(total));
        int x = Math.max(4, Math.min(mouseX + 12, Minecraft.getMinecraft().currentScreen.width - width - 4));
        int y = Math.max(4, Math.min(mouseY - 28, Minecraft.getMinecraft().currentScreen.height - 28));
        MahjongUi.groove(x, y, width, 24, false, false);
        for (int i = 0; i < count; i++) {
            TableScreen.die(faces[i], x + 4 + 28 * i, y + 5);
            if (i > 0) font.drawStringWithShadow("+", x + 28 * i - 5, y + 8, MahjongUi.IVORY);
        }
        font.drawStringWithShadow("= " + total, x + 28 * count - 5, y + 8, MahjongUi.IVORY);
    }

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
        renderWorld(count, faces, console, dealer);
    }

    static void renderWorld(int count, int[] faces, boolean console, int dealer) {
        if (count <= 0) return;
        var stack = new ItemStack(MchjongLegacy.DICE);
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
