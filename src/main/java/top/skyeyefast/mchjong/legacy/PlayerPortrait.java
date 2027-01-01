package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.gui.Gui.drawModalRectWithCustomSizedTexture;
import static net.minecraft.client.gui.Gui.drawScaledCustomSizeModalRect;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;

/**
 * Faces that fill their square. Online players show their skin's face from Minecraft's player list and offline players
 * resolve their skin asynchronously from their UUID; practice bots have a drawn portrait.
 */
final class PlayerPortrait {
    /** A computer player is a mahjong tile with a face, drawn as an image. */
    private static final ResourceLocation BOT = new ResourceLocation("mchjong:textures/gui/sprites/portrait/bot.png");
    private static final long RETRY_MILLIS = 60_000L;
    private static final Map<UUID, ResourceLocation> SKINS = new ConcurrentHashMap<>();
    private static final Set<UUID> FETCHING = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> FAILED = new ConcurrentHashMap<>();

    private PlayerPortrait() {}

    static int draw(TableView.Member member, int x, int y, int size) {
        return draw(member.id(), member.bot(), member.name(), x, y, size, 1);
    }

    static int draw(UUID id, String name, int x, int y, int size) { return draw(id, false, name, x, y, size, 1); }

    /** Returns the width the portrait takes, including the gap to the text beside it. */
    static int draw(UUID id, boolean bot, String name, int x, int y, int size, float alpha) {
        if (alpha <= .03f) return size + 4;
        var textures = Minecraft.getMinecraft().getTextureManager();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        GlStateManager.color(1, 1, 1, alpha);
        if (bot) {
            textures.bindTexture(BOT);
            drawModalRectWithCustomSizedTexture(x, y, 0, 0, size, size, size, size);
        } else {
            textures.bindTexture(skin(id, name));
            drawScaledCustomSizeModalRect(x, y, 8, 8, 8, 8, size, size, 64, 64);
            drawScaledCustomSizeModalRect(x, y, 40, 8, 8, 8, size, size, 64, 64);
        }
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.disableBlend();
        return size + 4;
    }

    private static ResourceLocation skin(UUID id, String name) {
        var client = Minecraft.getMinecraft();
        var connection = client.getConnection();
        if (connection != null) {
            var info = id == null ? null : connection.getPlayerInfo(id);
            if (info == null && name != null) info = connection.getPlayerInfo(name);
            if (info != null) return info.getLocationSkin();
        }
        if (id == null) return DefaultPlayerSkin.getDefaultSkin(
            UUID.nameUUIDFromBytes(("OfflinePlayer:" + (name == null ? "" : name)).getBytes(StandardCharsets.UTF_8)));
        var known = SKINS.get(id);
        if (known != null) return known;
        Long failed = FAILED.get(id);
        if ((failed == null || Minecraft.getSystemTime() - failed >= RETRY_MILLIS) && FETCHING.add(id))
            CompletableFuture.runAsync(() -> fetch(client, id));
        return DefaultPlayerSkin.getDefaultSkin(id);
    }

    private static void fetch(Minecraft client, UUID id) {
        // Until a skin arrives the attempt counts as failed; a profile without a skin never reports back.
        FAILED.put(id, Minecraft.getSystemTime());
        try {
            var profile = client.getSessionService().fillProfileProperties(new GameProfile(id, null), false);
            if (!profile.getProperties().isEmpty()) client.addScheduledTask(() ->
                client.getSkinManager().loadProfileTextures(profile, (type, location, texture) -> {
                    if (type != MinecraftProfileTexture.Type.SKIN) return;
                    SKINS.put(id, location);
                    FAILED.remove(id);
                }, false));
        } catch (RuntimeException ignored) {
            // Keep the default face and try again later.
        } finally {
            FETCHING.remove(id);
        }
    }
}
