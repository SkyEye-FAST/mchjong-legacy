package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IContainerListener;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

public final class MonitorMenu extends Container {
    private final MatchMonitor.MonitorEntity monitor;
    private final int[] fields = new int[4];

    MonitorMenu(MatchMonitor.MonitorEntity monitor) { this.monitor = monitor; }

    @Override public boolean canInteractWith(EntityPlayer player) {
        return !player.isSpectator() && player.isEntityAlive() && !monitor.isInvalid()
            && player.world == monitor.getWorld() && player.getDistanceSq(monitor.getPos()) <= 64
            && player.world.getTileEntity(monitor.getPos()) == monitor;
    }

    private int value(int slot) {
        return switch (slot) {
            case 0 -> monitor.signal.ordinal();
            case 1 -> monitor.seat.ordinal();
            case 2 -> monitor.comparator.ordinal();
            case 3 -> monitor.status.ordinal();
            default -> 0;
        };
    }

    @Override public void addListener(IContainerListener listener) {
        super.addListener(listener);
        for (int slot = 0; slot < fields.length; slot++) listener.sendWindowProperty(this, slot, value(slot));
    }

    @Override public void detectAndSendChanges() {
        super.detectAndSendChanges();
        for (int slot = 0; slot < fields.length; slot++) {
            int value = value(slot);
            if (fields[slot] != value) {
                for (var listener : listeners) listener.sendWindowProperty(this, slot, value);
                fields[slot] = value;
            }
        }
    }

    @Override public void updateProgressBar(int slot, int value) {
        if (slot >= 0 && slot < fields.length) fields[slot] = value;
    }

    @Override public boolean enchantItem(EntityPlayer player, int setting) {
        if (!canInteractWith(player) || setting < 0 || setting > 2) return false;
        monitor.cycle(setting);
        return true;
    }

    @SideOnly(Side.CLIENT)
    static final class Screen extends GuiContainer {
        private final MonitorMenu menu;
        Screen(MonitorMenu menu) {
            super(menu);
            this.menu = menu;
            xSize = 218;
            ySize = 140;
        }

        @Override public void initGui() {
            super.initGui();
            for (int i = 0; i < 3; i++)
                addButton(new MahjongUi.Button(i, guiLeft + 12, guiTop + 34 + i * 23, xSize - 24, 20, ""));
            addButton(new MahjongUi.Button(3, guiLeft + xSize - 76, guiTop + ySize - 25, 64, 18, I18n.format("gui.done")));
        }

        @Override public void drawScreen(int x, int y, float partial) {
            drawDefaultBackground();
            String[] keys = {
                "signal." + MatchMonitor.key(MatchMonitor.Signal.values()[menu.fields[0]]),
                "seat." + MatchMonitor.key(MatchMonitor.Seat.values()[menu.fields[1]]),
                "comparator." + MatchMonitor.key(MatchMonitor.ComparatorMode.values()[menu.fields[2]])
            };
            String[] captions = {"signal", "seat", "comparator"};
            for (int i = 0; i < keys.length; i++) {
                String text = I18n.format("monitor.mchjong." + captions[i]) + ": " + I18n.format("monitor.mchjong." + keys[i]);
                buttonList.get(i).displayString = fontRenderer.trimStringToWidth(text, xSize - 35);
            }
            super.drawScreen(x, y, partial);
        }

        @Override protected void drawGuiContainerBackgroundLayer(float partial, int x, int y) {
            MahjongUi.panel(guiLeft, guiTop, xSize, ySize);
            drawCenteredString(fontRenderer, I18n.format("tile.mchjong.match_monitor.name"), width / 2, guiTop + 9, MahjongUi.GOLD);
            String status = I18n.format("monitor.mchjong.status." + MatchMonitor.key(MatchMonitor.Status.values()[menu.fields[3]]));
            drawCenteredString(fontRenderer, fontRenderer.trimStringToWidth(status, xSize - 20), width / 2, guiTop + 21, MahjongUi.IVORY);
        }

        @Override protected void actionPerformed(net.minecraft.client.gui.GuiButton button) {
            if (button.id == 3) mc.player.closeScreen();
            else if (button.id >= 0 && button.id < 3)
                mc.playerController.sendEnchantPacket(menu.windowId, button.id);
        }
    }

    @Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
    public static final class ClientModels {
        @SubscribeEvent public static void models(ModelRegistryEvent event) {
            ModelLoader.setCustomModelResourceLocation(MatchMonitor.ITEM, 0,
                new ModelResourceLocation(MatchMonitor.ITEM.getRegistryName(), "inventory"));
        }
    }
}
