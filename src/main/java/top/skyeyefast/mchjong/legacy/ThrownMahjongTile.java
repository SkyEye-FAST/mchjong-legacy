package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityThrowable;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.DamageSource;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Throwable mahjong tile preserving its NBT stack and dropping it on impact unless thrown in creative mode. */
public final class ThrownMahjongTile extends EntityThrowable {
    private static final DataParameter<ItemStack> ITEM =
        EntityDataManager.createKey(ThrownMahjongTile.class, DataSerializers.ITEM_STACK);
    private boolean dropsTile;

    public ThrownMahjongTile(World world) {
        super(world);
    }

    public ThrownMahjongTile(World world, EntityLivingBase thrower, ItemStack stack) {
        super(world, thrower);
        dataManager.set(ITEM, Equipment.one(stack));
        dropsTile = !(thrower instanceof EntityPlayer player && player.capabilities.isCreativeMode);
    }

    @Override protected void entityInit() {
        super.entityInit();
        dataManager.register(ITEM, new ItemStack(Equipment.TILE));
    }

    ItemStack item() {
        var stack = dataManager.get(ITEM);
        return stack.isEmpty() ? new ItemStack(Equipment.TILE) : stack;
    }

    @Override public void writeEntityToNBT(NBTTagCompound tag) {
        super.writeEntityToNBT(tag);
        tag.setBoolean("DropsTile", dropsTile);
        tag.setTag("Item", item().writeToNBT(new NBTTagCompound()));
    }

    @Override public void readEntityFromNBT(NBTTagCompound tag) {
        super.readEntityFromNBT(tag);
        dropsTile = tag.getBoolean("DropsTile");
        if (tag.hasKey("Item", 10)) {
            var loaded = new ItemStack(tag.getCompoundTag("Item"));
            if (!loaded.isEmpty()) dataManager.set(ITEM, Equipment.one(loaded));
        }
    }

    @Override protected void onImpact(RayTraceResult result) {
        if (result.entityHit != null) {
            result.entityHit.attackEntityFrom(DamageSource.causeThrownDamage(this, getThrower()), 1.0F);
        }
        if (!world.isRemote) {
            world.playSound(null, posX, posY, posZ, MahjongSounds.TILE_HIT, SoundCategory.NEUTRAL, 1.0F, 1.0F);
            if (dropsTile) entityDropItem(item().copy(), 0.0F);
            setDead();
        }
    }

    @SideOnly(Side.CLIENT)
    static final class Renderer extends Render<ThrownMahjongTile> {
        private final RenderItem items;

        Renderer(RenderManager manager, RenderItem items) {
            super(manager);
            this.items = items;
        }

        @Override public void doRender(ThrownMahjongTile entity, double x, double y, double z, float yaw, float partialTicks) {
            GlStateManager.pushMatrix();
            GlStateManager.translate((float) x, (float) y, (float) z);
            GlStateManager.enableRescaleNormal();
            GlStateManager.rotate(-renderManager.playerViewY, 0.0F, 1.0F, 0.0F);
            GlStateManager.rotate((renderManager.options.thirdPersonView == 2 ? -1 : 1) * renderManager.playerViewX,
                1.0F, 0.0F, 0.0F);
            GlStateManager.rotate(180.0F, 0.0F, 1.0F, 0.0F);
            bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
            items.renderItem(entity.item(), ItemCameraTransforms.TransformType.GROUND);
            GlStateManager.disableRescaleNormal();
            GlStateManager.popMatrix();
            super.doRender(entity, x, y, z, yaw, partialTicks);
        }

        @Override protected ResourceLocation getEntityTexture(ThrownMahjongTile entity) {
            return TextureMap.LOCATION_BLOCKS_TEXTURE;
        }
    }
}
