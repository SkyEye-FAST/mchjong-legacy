package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.block.model.ItemTransformVec3f;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.util.EnumHand;
import net.minecraft.util.EnumHandSide;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.client.event.RenderSpecificHandEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.util.vector.Quaternion;
import org.lwjgl.util.vector.Vector3f;

/** Attaches the player's first-person skin and sleeve to held tiles and point sticks. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class HeldSupplyArm {
    private static final float STICK_HALF_LENGTH = 0.35F;

    private HeldSupplyArm() {}

    @SubscribeEvent public static void renderHand(RenderSpecificHandEvent event) {
        var mc = Minecraft.getMinecraft();
        var player = mc.player;
        var stack = event.getItemStack();
        if (player == null || player.isInvisible() || player.isSpectator()
            || (stack.getItem() != Equipment.TILE && stack.getItem() != Equipment.STICK)) return;

        event.setCanceled(true);
        var handSide = event.getHand() == EnumHand.MAIN_HAND
            ? player.getPrimaryHand() : player.getPrimaryHand().opposite();
        boolean leftHand = handSide == EnumHandSide.LEFT;
        float side = leftHand ? -1.0F : 1.0F;
        float equip = event.getEquipProgress();
        float swing = event.getSwingProgress();
        var context = leftHand
            ? ItemCameraTransforms.TransformType.FIRST_PERSON_LEFT_HAND
            : ItemCameraTransforms.TransformType.FIRST_PERSON_RIGHT_HAND;

        GlStateManager.pushMatrix();
        if (swing > 0.0F) {
            float f = -0.4F * MathHelper.sin(MathHelper.sqrt(swing) * (float) Math.PI);
            float f1 = 0.2F * MathHelper.sin(MathHelper.sqrt(swing) * ((float) Math.PI * 2F));
            float f2 = -0.2F * MathHelper.sin(swing * (float) Math.PI);
            GlStateManager.translate(side * f, f1, f2);
        }
        GlStateManager.translate(side * 0.56F, -0.52F + equip * -0.6F, -0.72F);
        if (swing > 0.0F) {
            float f = MathHelper.sin(swing * swing * (float) Math.PI);
            float f1 = MathHelper.sin(MathHelper.sqrt(swing) * (float) Math.PI);
            GlStateManager.rotate(side * (45.0F + f * -20.0F), 0.0F, 1.0F, 0.0F);
            GlStateManager.rotate(side * f1 * -20.0F, 0.0F, 0.0F, 1.0F);
            GlStateManager.rotate(f1 * -80.0F, 1.0F, 0.0F, 0.0F);
            GlStateManager.rotate(side * -45.0F, 0.0F, 1.0F, 0.0F);
        }

        mc.getItemRenderer().renderItemSide(player, stack, context, leftHand);

        Object entityRenderer = mc.getRenderManager().getEntityRenderObject(player);
        if (entityRenderer instanceof RenderPlayer playerRenderer) {
            var model = mc.getRenderItem().getItemModelWithOverrides(stack, player.world, player);
            var transform = model.getItemCameraTransforms().getTransform(context);
            float[] grip = stack.getItem() == Equipment.TILE
                ? new float[]{0.0F, -TileDimensions.CANONICAL.height() * 4.5F / 2.0F, 0.0F}
                : new float[]{(leftHand ? 1.0F : -1.0F) * STICK_HALF_LENGTH * 0.75F, -0.05F, 0.0F};
            applyTransform(grip, transform, leftHand);

            boolean slim = "slim".equals(player.getSkinType());
            GlStateManager.translate(grip[0], grip[1], grip[2]);
            // Keep the arm at player scale; only the grip follows the item transform.
            GlStateManager.rotate(side * 20.0F, 0.0F, 0.0F, 1.0F);
            GlStateManager.rotate(-15.0F, 1.0F, 0.0F, 0.0F);
            GlStateManager.translate(side * (slim ? 5.5F : 6.0F) / 16.0F, -(slim ? 12.5F : 12.0F) / 16.0F, 0.0F);
            mc.getTextureManager().bindTexture(player.getLocationSkin());
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.disableCull();
            if (leftHand) playerRenderer.renderLeftArm(player);
            else playerRenderer.renderRightArm(player);
            GlStateManager.enableCull();
        }
        GlStateManager.popMatrix();
    }

    private static void applyTransform(float[] point, ItemTransformVec3f transform, boolean leftHand) {
        if (transform == ItemTransformVec3f.DEFAULT) return;
        float x = point[0] * transform.scale.x;
        float y = point[1] * transform.scale.y;
        float z = point[2] * transform.scale.z;
        int sign = leftHand ? -1 : 1;
        float rx = transform.rotation.x * ((float) Math.PI / 180.0F);
        float ry = sign * transform.rotation.y * ((float) Math.PI / 180.0F);
        float rz = sign * transform.rotation.z * ((float) Math.PI / 180.0F);
        Quaternion q = quat(rx, ry, rz);
        Vector3f v = rotate(q, x, y, z);
        point[0] = v.x + sign * transform.translation.x;
        point[1] = v.y + transform.translation.y;
        point[2] = v.z + transform.translation.z;
    }

    private static Quaternion quat(float x, float y, float z) {
        float sx = MathHelper.sin(0.5F * x), cx = MathHelper.cos(0.5F * x);
        float sy = MathHelper.sin(0.5F * y), cy = MathHelper.cos(0.5F * y);
        float sz = MathHelper.sin(0.5F * z), cz = MathHelper.cos(0.5F * z);
        return new Quaternion(
            sx * cy * cz + cx * sy * sz,
            cx * sy * cz - sx * cy * sz,
            sx * sy * cz + cx * cy * sz,
            cx * cy * cz - sx * sy * sz
        );
    }

    private static Vector3f rotate(Quaternion q, float x, float y, float z) {
        float tx = 2.0F * (q.y * z - q.z * y);
        float ty = 2.0F * (q.z * x - q.x * z);
        float tz = 2.0F * (q.x * y - q.y * x);
        return new Vector3f(
            x + q.w * tx + (q.y * tz - q.z * ty),
            y + q.w * ty + (q.z * tx - q.x * tz),
            z + q.w * tz + (q.x * ty - q.y * tx)
        );
    }
}
