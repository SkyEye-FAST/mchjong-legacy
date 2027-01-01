package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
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
import org.lwjgl.input.Keyboard;

public final class MonitorMenu extends Container {
    static final int ROW_SIGNAL = 0, ROW_SEAT = 1, ROW_COMPARATOR = 2;

    static int buttonId(int row, int value) {
        return row * 16 + value;
    }

    private final MatchMonitor.MonitorEntity monitor;
    private final int[] fields = new int[4];

    MonitorMenu(MatchMonitor.MonitorEntity monitor) { this.monitor = monitor; }

    @Override public boolean canInteractWith(EntityPlayer player) {
        return !player.isSpectator() && player.isEntityAlive() && !monitor.isInvalid()
            && player.world == monitor.getWorld() && player.getDistanceSqToCenter(monitor.getPos()) <= 64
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

    @Override public boolean enchantItem(EntityPlayer player, int id) {
        if (!canInteractWith(player) || id < 0) return false;
        int row = id / 16, value = id % 16;
        int max = switch (row) {
            case ROW_SIGNAL -> MatchMonitor.Signal.values().length;
            case ROW_SEAT -> MatchMonitor.Seat.values().length;
            case ROW_COMPARATOR -> MatchMonitor.ComparatorMode.values().length;
            default -> 0;
        };
        if (value >= max) return false;
        monitor.set(row, value);
        return true;
    }

    @SideOnly(Side.CLIENT)
    static final class Screen extends GuiContainer {
        private static final int INSET = 12;
        private static final int ROW_HEIGHT = 20;
        private static final int ROW_GAP = 4;
        private static final int OPTION_HEIGHT = 18;
        private final MonitorMenu menu;
        private int openRow = -1;
        private int rowsTop;

        Screen(MonitorMenu menu) {
            super(menu);
            this.menu = menu;
        }

        @Override public void initGui() {
            xSize = Math.clamp(width - 16, 240, 304);
            rowsTop = INSET + 32;
            ySize = rowsTop + 3 * ROW_HEIGHT + 2 * ROW_GAP + INSET;
            super.initGui();
        }

        private MatchMonitor.Signal signal() {
            var values = MatchMonitor.Signal.values();
            return values[Math.clamp(menu.fields[0], 0, values.length - 1)];
        }

        private MatchMonitor.Seat seat() {
            var values = MatchMonitor.Seat.values();
            return values[Math.clamp(menu.fields[1], 0, values.length - 1)];
        }

        private MatchMonitor.ComparatorMode comparator() {
            var values = MatchMonitor.ComparatorMode.values();
            return values[Math.clamp(menu.fields[2], 0, values.length - 1)];
        }

        private MatchMonitor.Status status() {
            var values = MatchMonitor.Status.values();
            return values[Math.clamp(menu.fields[3], 0, values.length - 1)];
        }

        private int rowX() { return guiLeft + INSET; }
        private int rowW() { return xSize - 2 * INSET; }
        private int rowY(int row) { return guiTop + rowsTop + row * (ROW_HEIGHT + ROW_GAP); }

        private static boolean inside(int x, int y, int w, int h, int mx, int my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        private String rowLabel(int row) {
            return I18n.format(switch (row) {
                case ROW_SIGNAL -> "monitor.mchjong.signal";
                case ROW_SEAT -> "monitor.mchjong.seat";
                default -> "monitor.mchjong.comparator";
            });
        }

        private String rowValue(int row) {
            return switch (row) {
                case ROW_SIGNAL -> I18n.format("monitor.mchjong.signal." + MatchMonitor.key(signal()));
                case ROW_SEAT -> I18n.format("monitor.mchjong.seat." + MatchMonitor.key(seat()));
                default -> I18n.format("monitor.mchjong.comparator." + MatchMonitor.key(comparator()));
            };
        }

        private String rowTooltip(int row) {
            return I18n.format(switch (row) {
                case ROW_SIGNAL -> "monitor.mchjong.signal." + MatchMonitor.key(signal()) + ".description";
                case ROW_SEAT -> "monitor.mchjong.seat.description";
                default -> "monitor.mchjong.comparator." + MatchMonitor.key(comparator()) + ".description";
            });
        }

        private List<String> options(int row) {
            var list = new ArrayList<String>();
            switch (row) {
                case ROW_SIGNAL -> {
                    for (var value : MatchMonitor.Signal.values())
                        list.add(I18n.format("monitor.mchjong.signal." + MatchMonitor.key(value)));
                }
                case ROW_SEAT -> {
                    for (var value : MatchMonitor.Seat.values())
                        list.add(I18n.format("monitor.mchjong.seat." + MatchMonitor.key(value)));
                }
                default -> {
                    for (var value : MatchMonitor.ComparatorMode.values())
                        list.add(I18n.format("monitor.mchjong.comparator." + MatchMonitor.key(value)));
                }
            }
            return list;
        }

        private int selectedIndex(int row) {
            return switch (row) {
                case ROW_SIGNAL -> signal().ordinal();
                case ROW_SEAT -> seat().ordinal();
                default -> comparator().ordinal();
            };
        }

        private String optionTooltip(int row, int index) {
            return switch (row) {
                case ROW_SIGNAL -> I18n.format("monitor.mchjong.signal."
                    + MatchMonitor.key(MatchMonitor.Signal.values()[index]) + ".description");
                case ROW_COMPARATOR -> I18n.format("monitor.mchjong.comparator."
                    + MatchMonitor.key(MatchMonitor.ComparatorMode.values()[index]) + ".description");
                default -> null;
            };
        }

        private int dropdownTop(int row, int count) {
            int menuH = count * OPTION_HEIGHT + 4;
            int below = rowY(row) + ROW_HEIGHT + 2;
            if (below + menuH <= height - 6) return below;
            int above = rowY(row) - menuH - 2;
            return Math.max(6, above);
        }

        @Override public void drawScreen(int mx, int my, float partial) {
            if (openRow == ROW_SEAT && signal().ignoresSeat()) openRow = -1;
            drawDefaultBackground();
            super.drawScreen(openRow >= 0 ? -1 : mx, openRow >= 0 ? -1 : my, partial);
            String tooltip = null;
            if (openRow >= 0) {
                var items = options(openRow);
                int menuX = rowX(), menuW = rowW();
                int menuH = items.size() * OPTION_HEIGHT + 4;
                int menuY = dropdownTop(openRow, items.size());
                MahjongUi.panel(menuX, menuY, menuW, menuH);
                int selected = selectedIndex(openRow);
                for (int i = 0; i < items.size(); i++) {
                    int iy = menuY + 2 + i * OPTION_HEIGHT;
                    boolean hovered = inside(menuX + 2, iy, menuW - 4, OPTION_HEIGHT, mx, my);
                    MahjongUi.button(menuX + 2, iy, menuW - 4, OPTION_HEIGHT, items.get(i),
                        i == selected ? MahjongUi.Style.SELECTED : MahjongUi.Style.TILE, hovered);
                    if (hovered) tooltip = optionTooltip(openRow, i);
                }
            } else {
                for (int row = 0; row < 3; row++) {
                    if (inside(rowX(), rowY(row), rowW(), ROW_HEIGHT, mx, my)) {
                        tooltip = rowTooltip(row);
                        break;
                    }
                }
            }
            if (tooltip != null && !tooltip.isEmpty()) {
                drawHoveringText(fontRenderer.listFormattedStringToWidth(tooltip, Math.min(220, rowW())), mx, my);
            }
        }

        @Override protected void drawGuiContainerBackgroundLayer(float partial, int mx, int my) {
            MahjongUi.panel(guiLeft, guiTop, xSize, ySize);
            int w = rowW();
            drawCenteredString(fontRenderer, fontRenderer.trimStringToWidth(I18n.format("tile.mchjong.match_monitor.name"), w),
                width / 2, guiTop + INSET, MahjongUi.IVORY);
            var st = status();
            int statusColor = switch (st) {
                case BELOW, LINKED -> MahjongUi.POSITIVE;
                case MISSING -> MahjongUi.GOLD;
                case UNLINKED -> MahjongUi.MUTED;
            };
            String statusText = I18n.format("monitor.mchjong.status." + MatchMonitor.key(st));
            drawCenteredString(fontRenderer, fontRenderer.trimStringToWidth(statusText, w),
                width / 2, guiTop + INSET + 15, statusColor);

            boolean seatEnabled = !signal().ignoresSeat();
            for (int row = 0; row < 3; row++) {
                boolean enabled = row != ROW_SEAT || seatEnabled;
                int x = rowX(), y = rowY(row);
                boolean hovered = enabled && openRow < 0 && inside(x, y, w, ROW_HEIGHT, mx, my);
                var style = !enabled ? MahjongUi.Style.DISABLED : openRow == row ? MahjongUi.Style.SELECTED : MahjongUi.Style.TILE;
                MahjongUi.button(x, y, w, ROW_HEIGHT, "", style, hovered);
                String lbl = rowLabel(row);
                String val = rowValue(row);
                // The rows are ivory tiles, which carry dark text without a shadow.
                int textColor = enabled ? MahjongUi.INK : MahjongUi.DISABLED;
                int valW = Math.min(w / 2, fontRenderer.getStringWidth(val));
                fontRenderer.drawString(fontRenderer.trimStringToWidth(lbl, w - valW - 28), x + 8, y + 6, textColor);
                fontRenderer.drawString(fontRenderer.trimStringToWidth(val, valW), x + w - 18 - valW, y + 6, textColor);
                MahjongUi.Icon.DROP.draw(x + w - 13, y + 7, textColor);
            }
        }

        @Override protected void keyTyped(char typedChar, int keyCode) throws IOException {
            if (openRow >= 0 && keyCode == Keyboard.KEY_ESCAPE) {
                openRow = -1;
                return;
            }
            super.keyTyped(typedChar, keyCode);
        }

        @Override protected void mouseClicked(int mx, int my, int button) throws IOException {
            if (button == 0) {
                if (openRow >= 0) {
                    var items = options(openRow);
                    int menuX = rowX(), menuW = rowW();
                    int menuY = dropdownTop(openRow, items.size());
                    for (int i = 0; i < items.size(); i++) {
                        int iy = menuY + 2 + i * OPTION_HEIGHT;
                        if (inside(menuX + 2, iy, menuW - 4, OPTION_HEIGHT, mx, my)) {
                            MahjongUi.playClick();
                            mc.playerController.sendEnchantPacket(menu.windowId, buttonId(openRow, i));
                            openRow = -1;
                            return;
                        }
                    }
                    openRow = -1;
                    return;
                }
                for (int row = 0; row < 3; row++) {
                    if (row == ROW_SEAT && signal().ignoresSeat()) continue;
                    if (inside(rowX(), rowY(row), rowW(), ROW_HEIGHT, mx, my)) {
                        MahjongUi.playClick();
                        openRow = row;
                        return;
                    }
                }
            }
            super.mouseClicked(mx, my, button);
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
