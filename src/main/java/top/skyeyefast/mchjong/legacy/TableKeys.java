package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.input.Keyboard;

/** Only the camera binding is available while an unobstructed result page is showing. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class TableKeys {
    private record TableContext(boolean camera) implements IKeyConflictContext {
        @Override public boolean isActive() {
            return Minecraft.getMinecraft().currentScreen instanceof TableScreen screen
                && (camera ? screen.acceptsViewKey() : screen.acceptsKeys());
        }
        @Override public boolean conflicts(IKeyConflictContext other) {
            return other instanceof TableContext || other == KeyConflictContext.GUI;
        }
    }
    private static final IKeyConflictContext TABLE = new TableContext(false);
    static final KeyBinding VIEW = new KeyBinding("key.mchjong.toggle_view", new TableContext(true),
        Keyboard.KEY_V, "key.categories.mchjong");
    static final KeyBinding PASS = key("pass", Keyboard.KEY_X);
    static final KeyBinding WIN = key("auto_win", Keyboard.KEY_NONE);
    static final KeyBinding NO_CALLS = key("no_calls", Keyboard.KEY_NONE);
    static final KeyBinding DISCARD = key("auto_discard", Keyboard.KEY_NONE);
    private static boolean registered;

    private TableKeys() {}

    private static KeyBinding key(String name, int code) {
        return new KeyBinding("key.mchjong." + name, TABLE, code, "key.categories.mchjong");
    }

    @SubscribeEvent public static void register(ModelRegistryEvent event) {
        if (registered) return;
        registered = true;
        for (var binding : new KeyBinding[] {VIEW, PASS, WIN, NO_CALLS, DISCARD}) ClientRegistry.registerKeyBinding(binding);
    }
}
