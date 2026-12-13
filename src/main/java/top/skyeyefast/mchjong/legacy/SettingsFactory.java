package top.skyeyefast.mchjong.legacy;

import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.fml.client.IModGuiFactory;

/** Forge's Mods / Config entry point, including when no world is open. */
public final class SettingsFactory implements IModGuiFactory {
    @Override public void initialize(Minecraft minecraft) {}
    @Override public boolean hasConfigGui() { return true; }
    @Override public GuiScreen createConfigGui(GuiScreen parent) { return new PersonalSettings(parent); }
    @Override public Set<RuntimeOptionCategoryElement> runtimeGuiCategories() { return Set.of(); }
}
