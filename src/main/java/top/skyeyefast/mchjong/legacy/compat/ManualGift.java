package top.skyeyefast.mchjong.legacy.compat;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import top.skyeyefast.mchjong.legacy.MchjongLegacy;

/** Give a guide once per player per world. No Patchouli classes are needed on either side. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class ManualGift {
    private static final String RECEIVED = "mchjong:manual_gift";

    private ManualGift() {}

    @SubscribeEvent public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP player) || !Loader.isModLoaded("patchouli")) return;
        var data = player.getEntityData();
        var persisted = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        if (persisted.getBoolean(RECEIVED)) return;

        var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("patchouli", "guide_book"));
        if (item == null || item == Items.AIR) return;
        var guide = new ItemStack(item);
        var tag = new NBTTagCompound();
        tag.setString("patchouli:book", MchjongLegacy.ID + ":guide");
        guide.setTagCompound(tag);
        if (!player.inventory.addItemStackToInventory(guide) && player.dropItem(guide, false) == null) return;
        persisted.setBoolean(RECEIVED, true);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);
    }
}
