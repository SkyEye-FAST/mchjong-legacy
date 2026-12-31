package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;

/** Sends a one-time chat recommendation for Patchouli 1.12.2 when it is not installed. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class ManualNotice {
    private static final String PATCHOULI_URL = "https://modrinth.com/mod/patchouli/versions?g=1.12.2";
    private static boolean recommended;

    private ManualNotice() {}

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || recommended || Loader.isModLoaded("patchouli")) return;
        var mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.world == null || mc.currentScreen != null) return;
        recommended = true;
        if (!new TableSettings().recommendPatchouli) return;
        var message = new TextComponentTranslation("manual.mchjong.recommend.text");
        message.appendText(" ");
        var link = new TextComponentTranslation("manual.mchjong.recommend.download");
        link.getStyle().setColor(TextFormatting.AQUA).setUnderlined(true)
            .setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, PATCHOULI_URL));
        message.appendSibling(link);
        mc.ingameGUI.getChatGUI().printChatMessage(message);
    }
}
