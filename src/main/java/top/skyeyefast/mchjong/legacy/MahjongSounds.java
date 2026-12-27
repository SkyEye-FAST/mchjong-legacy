package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.stream.Stream;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;

/** Resource-pack event names are shared by the main mod and Legacy. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class MahjongSounds {
    static final List<String> EFFECTS = List.of("tile_draw", "tile_discard", "tile_call", "tile_kong",
        "riichi_stick", "dice", "table_mechanical", "score_reveal", "grade_reveal", "ui_accent",
        "ron", "tsumo", "draw_end", "match_end", "countdown");
    public static final List<String> VOICES = Stream.concat(
        Stream.of("riichi", "double_riichi", "chi", "pon", "kan", "nuki", "ron", "tsumo", "draw_end", "match_end"),
        ScoreAnnouncements.SUBTITLES.keySet().stream()).toList();
    public static final SoundEvent TILE_THROW = sound("entity.mahjong_tile.throw");
    public static final SoundEvent TILE_HIT = sound("entity.mahjong_tile.hit");

    private MahjongSounds() {}

    private static SoundEvent sound(String path) {
        var id = new ResourceLocation(MchjongLegacy.ID, path);
        return new SoundEvent(id).setRegistryName(id);
    }

    @SubscribeEvent
    public static void register(RegistryEvent.Register<SoundEvent> event) {
        event.getRegistry().registerAll(TILE_THROW, TILE_HIT);
        Stream.concat(EFFECTS.stream().map(name -> "table." + name), VOICES.stream().map(name -> "voice." + name))
            .forEach(name -> event.getRegistry().register(sound(name)));
    }
}
