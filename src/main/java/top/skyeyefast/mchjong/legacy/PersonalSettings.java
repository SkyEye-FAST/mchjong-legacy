package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.SpectatorHandVisibility;

/** The table can also show its live world policy without closing the server container. */
final class PersonalSettings extends ReplayPage implements SettingsHost {
    private record Hit(int x, int y, int w, int h, Runnable click) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final GuiScreen parent;
    private final TableScreen table;
    private final TableSettings settings;
    private final AudioPanel sound = new AudioPanel(this);
    private final List<Hit> targets = new ArrayList<>();
    private int tab, mouseX, mouseY, left, span, dragging;
    private int worldPage = -1, roomPage = -1, page, content, rows, pages;
    private boolean showParticipants, saveFailed;
    private RulesEditor rulesEditor;
    private LobbyUi rulesUi;
    private String tooltip;
    private String worldChoice;

    PersonalSettings(GuiScreen parent) {
        this.parent = parent;
        table = parent instanceof TableScreen screen ? screen : null;
        settings = TableSettings.get();
    }

    @Override public boolean doesGuiPauseGame() { return table == null; }
    @Override public TableSettings settings() { return settings; }
    @Override public void clearTargets() { targets.clear(); }

    @Override public boolean target(int x, int y, int w, int h, Runnable click) {
        var hit = new Hit(x, y, w, h, click);
        targets.add(hit);
        return hit.contains(mouseX, mouseY);
    }

    private void button(int x, int y, int w, String text, Style style, Runnable click) {
        boolean hover = target(x, style == Style.SELECTED ? y - 2 : y, w, 20, click);
        MahjongUi.button(x, y, w, 20, text, style, hover);
    }

    @Override public void initGui() {
        releaseSliders();
        clearTargets();
    }

    @Override public void onGuiClosed() {
        super.onGuiClosed();
        releaseSliders();
        if (!settings.save()) saveFailed = true;
        if (table == null) TableAudio.settingsChanged();
        ClientTable.refreshAll();
    }

    private void close() {
        releaseSliders();
        clearTargets();
        if (rulesEditor != null) { rulesEditor = null; rulesUi = null; return; }
        if (showParticipants) { showParticipants = false; return; }
        if (worldChoice != null) { worldChoice = null; return; }
        if (worldPage >= 0 || roomPage >= 0) { worldPage = -1; roomPage = -1; return; }
        if (!settings.save() && !saveFailed) { saveFailed = true; return; }
        if (table == null) mc.displayGuiScreen(parent);
        else show(null);
    }

    @Override public void drawScreen(int mx, int my, float partialTicks) {
        if (mc.world == null) drawDefaultBackground();
        mouseX = mx;
        mouseY = my;
        clearTargets();
        tooltip = null;
        var view = table == null ? null : table.currentView();
        if (view == null) { worldPage = -1; roomPage = -1; showParticipants = false; rulesEditor = null; rulesUi = null; }
        if (view == null || worldPage < 0 || !view.canEditWorld()) worldChoice = null;
        if (rulesEditor != null && view != null && rulesUi != null) {
            table.clearTargets();
            rulesUi.begin(mx, my);
            rulesEditor.draw();
            rulesUi.finish(mx, my);
            return;
        }
        int total = worldChoice != null ? 5 : showParticipants ? view.members().size()
            : roomPage >= 0 ? roomRows(view) : worldPage >= 0 ? 11 : switch (tab) {
            case 0 -> TableSettings.Information.values().length;
            case 1 -> 8;
            case 2 -> 5;
            default -> 6;
        };
        // Same scaled-pixel grid as SettingsLayout in the main mod.
        int inner = Math.min(464, width - 40);
        int height = Math.min(Math.min(300, this.height - 16), 94 + Math.max(5, total) * 22);
        int x = (width - inner) / 2, y = (this.height - height) / 2;
        int rail = Math.min(104, Math.max(76, inner / 4));
        left = x + rail + 8;
        span = inner - rail - 8;
        content = y + 36;
        int footer = y + height - 32, paging = footer - 26;
        rows = Math.max(1, (paging - content) / 22);
        pages = (total + rows - 1) / rows;
        if (worldChoice == null && !showParticipants) setPage(currentPage());
        panel(x - 12, y, inner + 24, height);
        String title = worldChoice != null ? "settings.mchjong." + worldChoice + ".label"
            : showParticipants ? "room.mchjong.participants"
            : roomPage >= 0 ? "settings.mchjong.scope.room"
            : worldPage >= 0 ? "settings.mchjong.scope.world" : "settings.mchjong.title";
        String heading = format(title);
        boolean large = fontRenderer.getStringWidth(heading) * 2 <= inner;
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y + (large ? 10 : 13), 0);
        if (large) GlStateManager.scale(2, 2, 1);
        fontRenderer.drawStringWithShadow(fontRenderer.trimStringToWidth(heading, large ? inner / 2 : inner), 0, 0, IVORY);
        GlStateManager.popMatrix();
        for (int i = 0; i < 4; i++) {
            int current = i;
            int top = content + i * 22;
            boolean selected = i == tab && worldPage < 0 && roomPage < 0;
            Style style = selected ? Style.SELECTED : Style.DOWN;
            boolean hover = target(x + 4, selected ? top - 2 : top, rail - 4, 20, () -> {
                releaseSliders();
                worldPage = -1;
                roomPage = -1;
                showParticipants = false;
                worldChoice = null;
                tab = current;
                page = 0;
            });
            MahjongUi.button(x + 4, top, rail - 4, 20, "", style, hover);
            caption(format("settings.mchjong.tab." + i), x + 12, faceCenter(top, 20, style), rail - 20, style.caption);
        }
        // Legacy opens these directly, without the intermediate scope screen.
        boolean hasRoomTab = view != null && view.lobby() == null && view.effectiveRoom() != null;
        // Replays stay closed while the player is seated at a table.
        boolean replays = table == null && !(mc.player != null && mc.player.getRidingEntity() instanceof SeatEntity);
        int linkCount = hasRoomTab ? 5 : table == null && !replays ? 3 : 4;
        int bottom = footer + 20;
        int step = Math.clamp((bottom - content - 88) / linkCount, 12, 18);
        int ly = bottom - step * linkCount;
        if (replays) {
            link(x + 4, ly, rail - 4, step, "replay.mchjong.title", () -> show(new ReplayListScreen(this)));
            ly += step;
        } else if (table != null) {
            link(x + 4, ly, rail - 4, step, "settings.mchjong.scope.world",
                () -> { releaseSliders(); worldPage = 0; roomPage = -1; showParticipants = false; worldChoice = null; });
            ly += step;
            if (hasRoomTab) {
                link(x + 4, ly, rail - 4, step, "settings.mchjong.scope.room",
                    () -> { releaseSliders(); worldPage = -1; roomPage = 0; showParticipants = false; worldChoice = null; });
                ly += step;
            }
        }
        link(x + 4, ly, rail - 4, step, "manual.mchjong.name",
            () -> show(new ManualPage(() -> show(this))));
        ly += step;
        link(x + 4, ly, rail - 4, step, "settings.mchjong.personal_presets",
            () -> show(new PresetsPage(this)));
        ly += step;
        link(x + 4, ly, rail - 4, step, "options.controls",
            () -> {
                if (table == null) mc.displayGuiScreen(new net.minecraft.client.gui.GuiControls(this, mc.gameSettings));
                else show(new KeybindsPage(this, mc.gameSettings));
            });

        if (view != null && showParticipants) participants(view, footer - content - 4);
        else if (view != null && roomPage >= 0) roomOptions(view);
        else if (view != null && worldChoice != null) worldOptions(content, view.worldPolicy());
        else if (view != null && worldPage >= 0) world(view);
        else switch (tab) {
            case 0 -> information();
            case 1 -> controls();
            case 2 -> camera();
            case 3 -> sound.draw(left, span, mx);
        }
        if (pages > 1 && worldChoice == null && !showParticipants) {
            int current = currentPage();
            arrow(left, paging, "<", current > 0, 1);
            centered((current + 1) + " / " + pages, left + span / 2, paging + 6, span - 64, MUTED);
            arrow(left + span - 30, paging, ">", current + 1 < pages, -1);
        }
        if (saveFailed) fontRenderer.drawStringWithShadow(format("settings.mchjong.save_failed"), left, footer - 12, NEGATIVE);
        int column = (span - 6) / 2;
        if (showParticipants || roomPage >= 0) {
            button(left + column + 6, footer, column, format(showParticipants ? "gui.back" : "gui.done"), Style.PRIMARY, this::close);
        } else {
            if (worldPage < 0 || view == null) button(left, footer, column, format("settings.mchjong.reset_category"), Style.TILE, this::reset);
            else if (!view.canEditWorld()) centered(format("settings.mchjong.world_locked"), left + column / 2,
                footer + 6, column, MUTED);
            button(left + column + 6, footer, column, format("gui.done"), Style.PRIMARY, this::close);
        }
        if (tooltip != null) drawHoveringText(fontRenderer.listFormattedStringToWidth(tooltip, Math.min(220, span)), mx, my);
    }

    private void caption(String text, int x, int y, int space, int color) {
        int width = fontRenderer.getStringWidth(text);
        float scale = Math.min(1f, space / (float) Math.max(1, width));
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y + (1 - scale) * 4, 0);
        GlStateManager.scale(scale, scale, 1);
        fontRenderer.drawString(text, 0, 0, color, color != INK);
        GlStateManager.popMatrix();
    }

    private void link(int x, int y, int w, int h, String key, Runnable change) {
        boolean hover = target(x, y, w, h, change);
        if (hover) drawRect(x, y, x + w, y + h, HOVER);
        int color = hover ? IVORY : MUTED;
        caption(format(key), x + 4, y + (h - 8) / 2, w - 17, color);
        Icon.RIGHT.draw(x + w - 8, y + (h - 7) / 2, color);
    }

    private void arrow(int x, int y, String label, boolean enabled, int delta) {
        Style style = enabled ? Style.TILE : Style.DISABLED;
        boolean hover = enabled && target(x, y, 30, 20, () -> scroll(delta));
        MahjongUi.button(x, y, 30, 20, "", style, hover);
        caption(label, x + 8, faceCenter(y, 20, style), 14, style.caption);
    }

    private int currentPage() { return worldPage >= 0 ? worldPage : roomPage >= 0 ? roomPage : page; }

    private void setPage(int requested) {
        int next = Math.clamp(requested, 0, Math.max(0, pages - 1));
        if (worldPage >= 0) worldPage = next;
        else if (roomPage >= 0) roomPage = next;
        else page = next;
    }

    @Override void scroll(int delta) {
        if (delta == 0) return;
        if (rulesEditor != null) { rulesEditor.scroll(delta); return; }
        if (worldChoice != null || showParticipants || pages < 2) return;
        releaseSliders();
        clearTargets();
        setPage(currentPage() - Integer.signum(delta));
    }

    @Override public int row(int index) {
        int row = index - currentPage() * rows;
        return row >= 0 && row < rows ? content + row * 22 : -1;
    }

    private void world(TableView view) {
        var policy = view.worldPolicy();
        boolean edit = view.canEditWorld();
        worldToggle(0, "invitations_enabled", "invitationsEnabled", policy.invitationsEnabled(), edit);
        worldToggle(1, "invitation_teleport", "invitationTeleport", policy.invitationTeleport(), edit);
        worldPicker(2, "spectator_hand_visibility", visibility(policy.spectatorHandVisibility()), edit);
        worldToggle(3, "allow_convenience_hints", "allowConvenienceHints", policy.allowConvenienceHints(), edit);
        worldToggle(4, "allow_experience_rewards", "allowExperienceRewards", policy.allowExperienceRewards(), edit);
        worldToggle(5, "deduct_negative_experience", "deductNegativeExperience", policy.deductNegativeExperience(), edit);
        worldPicker(6, "max_experience_change", Integer.toString(policy.maxExperienceChange()), edit);
        worldToggle(7, "replays_enabled", "replaysEnabled", policy.replaysEnabled(), edit);
        worldToggle(8, "allow_bots", "allowBots", policy.allowBots(), edit);
        worldToggle(9, "allow_custom_rules", "allowCustomRules", policy.allowCustomRules(), edit);
        worldPicker(10, "forced_preset", format(policy.forcedPreset() == null
            ? "settings.mchjong.none" : policy.forcedPreset().translationKey()), edit);
    }

    private void worldToggle(int index, String key, String setting, boolean value, boolean edit) {
        toggle(index, key, value, edit ? () -> setWorld(setting, Boolean.toString(!value)) : null);
    }

    private void worldPicker(int index, String key, String value, boolean edit) {
        option(index, key + ".label", value, null, edit ? () -> worldChoice = key : null);
    }

    private static String visibility(SpectatorHandVisibility mode) {
        return format("settings.mchjong.spectator_hand_visibility." + mode.name().toLowerCase(Locale.ROOT));
    }

    private void worldOptions(int y, LegacyWorldSettings.Policy policy) {
        int index = 0;
        switch (worldChoice) {
            case "spectator_hand_visibility" -> {
                for (var mode : SpectatorHandVisibility.values()) worldOption(y, index++, visibility(mode),
                    policy.spectatorHandVisibility() == mode, "spectatorHandVisibility", mode.name().toLowerCase(Locale.ROOT));
            }
            case "max_experience_change" -> {
                for (int limit : new int[]{0, 500, 1000, 2500, 5000, 10000, 25000, 50000, 100000})
                    worldOption(y, index++, Integer.toString(limit), limit == policy.maxExperienceChange(),
                        "maxExperienceChange", Integer.toString(limit));
            }
            case "forced_preset" -> {
                worldOption(y, index++, format("settings.mchjong.none"), policy.forcedPreset() == null, "forcedPreset", "none");
                for (var preset : RiichiPreset.values()) worldOption(y, index++, format(preset.translationKey()),
                    preset == policy.forcedPreset(), "forcedPreset", preset.name().toLowerCase(Locale.ROOT));
            }
        }
    }

    private void worldOption(int y, int index, String label, boolean current, String key, String value) {
        int column = (span - 4) / 2;
        button(left + index % 2 * (column + 4), y + index / 2 * 24, column, label, current ? Style.SELECTED : Style.TILE,
            () -> { if (!current) setWorld(key, value); worldChoice = null; });
    }

    private void setWorld(String key, String value) {
        // The command handles permission checks and updates the save. Never predict an accepted policy client-side.
        if (table.currentView() != null && table.currentView().canEditWorld())
            mc.player.sendChatMessage("/mchjong world " + key + " " + value);
    }

    @Override public void option(int index, String key, String value, Boolean checked, Runnable change) {
        int y = row(index);
        if (y < 0) return;
        boolean over = mouseX >= left && mouseX < left + span && mouseY >= y && mouseY < y + 20;
        boolean hover = change != null && target(left, y, span, 20, change);
        if (hover) {
            drawRect(left, y, left + span, y + 20, HOVER);
            outline(left, y, span, 20, 0xff457568);
        } else drawRect(left + 4, y + 19, left + span - 4, y + 20, INPUT);
        String label = format("settings.mchjong." + key);
        int valueWidth = value == null ? 0 : Math.min(span / 2, fontRenderer.getStringWidth(value));
        int available = span - valueWidth - (checked != null ? 36 : 38);
        caption(label, left + 8, y + 6, available, change == null ? DISABLED : IVORY);
        int end = left + span;
        if (checked != null) checkbox(end - 18, y + 5, checked, change != null);
        else {
            int color = change == null ? DISABLED : hover ? IVORY : MUTED;
            if (value != null) caption(value, end - (change == null && worldPage < 0 ? 16 : 22) - valueWidth, y + 6, valueWidth, color);
            if (change == null && worldPage < 0) { }
            else if (worldPage >= 0) Icon.DROP.draw(end - 17, y + 7, color);
            else Icon.RIGHT.draw(end - 12, y + 6, color);
        }
        if (!over) return;
        // A disabled row is explained too, and why it is.
        String help = help(key, change == null), full = value == null ? label : label + ": " + value;
        if (help != null) tooltip = full + "\n" + help;
        else if (fontRenderer.getStringWidth(label) > available || value != null && fontRenderer.getStringWidth(value) > valueWidth)
            tooltip = full;
    }

    private String help(String key, boolean locked) {
        if (worldPage >= 0 && locked) return format("settings.mchjong.world_locked");
        return switch (key) {
            case "auto_seat" -> format("settings.mchjong.auto_seat_help");
            case "panel_text" -> format("settings.mchjong.panel_text.help");
            case "voice" -> format("settings.mchjong.voice_preset_note");
            case "manual_timeout" -> format("settings.mchjong.manual_timeout.description");
            case "convenience_hints" -> format("settings.mchjong.convenience_hints_help");
            case "spectator_hand_visibility.label" -> format("settings.mchjong.spectator_hand_visibility.help");
            // The room page belongs to a running match, where the display of the hands is settled.
            case "hand_visibility.label" -> format("rules.mchjong.phase_locked");
            case "open_hands" -> format("settings.mchjong.open_hands.description") + "\n" + format("rules.mchjong.phase_locked");
            default -> null;
        };
    }

    private static int roomRows(TableView view) {
        var info = view.effectiveRoom();
        if (info == null) return 1;
        boolean free = view.profile() != null;
        return 1 + (free || info.rules() != null ? 1 : 0) + (!free && info.clock() != null ? info.manual() ? 2 : 1 : 0)
            + (info.visibility() != null ? 2 : 0) + (free ? 0 : 1);
    }

    private void roomOptions(TableView view) {
        var info = view.effectiveRoom();
        if (info == null) return;
        int idx = 0;
        boolean free = view.profile() != null;
        if (free) {
            int rowY = row(idx++);
            if (rowY >= 0) {
                var profile = top.skyeyefast.mchjong.engine.VariantDefinitions.freePlayProfile(view.profile()).orElse(null);
                String val = profile != null ? FreePlayPanel.profileName(profile) : view.profile();
                drawRect(left + 4, rowY + 19, left + span - 4, rowY + 20, INPUT);
                int vw = Math.min(span / 2, fontRenderer.getStringWidth(val));
                caption(format("free_play.mchjong.profile"), left + 8, rowY + 6, span - vw - 24, DISABLED);
                caption(val, left + span - 16 - vw, rowY + 6, vw, DISABLED);
            }
        } else if (info.rules() != null) {
            int rowY = row(idx++);
            if (rowY >= 0) {
                boolean hover = target(left, rowY, span, 20, () -> {
                    rulesUi = new LobbyUi(table);
                    rulesEditor = new RulesEditor(rulesUi, view, () -> { rulesEditor = null; rulesUi = null; });
                });
                if (hover) { drawRect(left, rowY, left + span, rowY + 20, HOVER); outline(left, rowY, span, 20, 0xff457568); }
                else drawRect(left + 4, rowY + 19, left + span - 4, rowY + 20, INPUT);
                String lbl = format("rules.mchjong.title");
                String val = RulesEditor.summary(info.rules());
                int vw = Math.min(span / 2, fontRenderer.getStringWidth(val));
                caption(lbl, left + 8, rowY + 6, span - vw - 30, IVORY);
                caption(val, left + span - 22 - vw, rowY + 6, vw, hover ? IVORY : MUTED);
                Icon.RIGHT.draw(left + span - 12, rowY + 6, hover ? IVORY : MUTED);
            }
        }
        int memberY = row(idx++);
        if (memberY >= 0) {
            boolean hover = target(left, memberY, span, 20, () -> showParticipants = true);
            if (hover) { drawRect(left, memberY, left + span, memberY + 20, HOVER); outline(left, memberY, span, 20, 0xff457568); }
            else drawRect(left + 4, memberY + 19, left + span - 4, memberY + 20, INPUT);
            caption(format("room.mchjong.participants"), left + 8, memberY + 6, span - 24, IVORY);
            Icon.RIGHT.draw(left + span - 12, memberY + 6, hover ? IVORY : MUTED);
        }
        if (!free && info.clock() != null) {
            int clockY = row(idx++);
            if (clockY >= 0) {
                drawRect(left + 4, clockY + 19, left + span - 4, clockY + 20, INPUT);
                String val = format("lobby.mchjong.clock_summary", info.clock().moveSeconds(), info.clock().reserveSeconds());
                int vw = Math.min(span / 2, fontRenderer.getStringWidth(val));
                caption(format("ui.mchjong.clock_settings"), left + 8, clockY + 6, span - vw - 24, DISABLED);
                caption(val, left + span - 16 - vw, clockY + 6, vw, DISABLED);
            }
            if (info.manual()) toggle(idx++, "manual_timeout", info.manualTimeout(), null);
        }
        if (info.visibility() != null) {
            option(idx++, "hand_visibility.label", RoomLobby.visibility(info.visibility()), null, null);
            toggle(idx++, "open_hands", info.openHands(), null);
        }
        if (!free) {
            toggle(idx++, "convenience_hints", view.hints(), null);
        }
    }

    private void participants(TableView view, int availableHeight) {
        int count = view.members().size();
        int pitch = Math.max(24, availableHeight / Math.max(1, count));
        boolean isHost = view.viewer() >= 0 && view.viewer() == view.host() && view.exitVote() == null;
        boolean hostSeated = view.viewer() >= 0 && view.viewer() < count && view.members().get(view.viewer()).seated();
        boolean washizu = view.riichi() != null && view.riichi().washizu() != null;
        for (int seat = 0; seat < count; seat++) {
            int y = content + seat * pitch;
            var m = view.members().get(seat);
            boolean empty = m.name().isEmpty();
            boolean disconnected = !empty && !m.bot()
                && m.presence() == top.skyeyefast.mchjong.engine.PlayerPresence.DISCONNECTED;
            int btnW = 0;
            if (isHost && !empty && !m.bot() && seat != view.host()) {
                String lbl = format("room.mchjong.transfer");
                btnW = Math.min(86, Math.max(54, fontRenderer.getStringWidth(lbl) + 14));
                boolean canTransfer = !disconnected && hostSeated;
                int bx = left + span - btnW;
                if (canTransfer) {
                    String targetName = m.name();
                    button(bx, y + 2, btnW, lbl, Style.TILE,
                        () -> mc.player.sendChatMessage("/mchjong host " + targetName));
                } else {
                    MahjongUi.button(bx, y + 2, btnW, 20, lbl, Style.DISABLED, false);
                }
                if (mouseX >= bx && mouseX < bx + btnW && mouseY >= y + 2 && mouseY < y + 22) {
                    tooltip = format(hostSeated ? "room.mchjong.transfer_host" : "message.mchjong.seat_required", m.name());
                }
                btnW += 6;
            }
            int textW = span - btnW - 4;
            int inset = 0;
            if (!empty) {
                PlayerPortrait.draw(m, left, y + 2, 10);
                inset = 14;
            }
            String displayName = empty ? format("room.mchjong.empty")
                : m.externalBotId() != null ? view.botName(m)
                : m.bot() ? format("ui.mchjong.bot", seat + 1) : RoomMembers.name(m.name());
            caption(displayName, left + inset, y + 3, textW - inset, disconnected ? NEGATIVE : empty ? MUTED : IVORY);
            var statusParts = new ArrayList<String>();
            if (washizu) statusParts.add(format(TableHud.washizuRoleKey(seat)));
            if (!empty) {
                if (seat == view.host()) statusParts.add(format("room.mchjong.host.short"));
                if (m.bot()) statusParts.add(format(m.difficulty()));
                else statusParts.add(format("room.mchjong." + switch (m.presence()) {
                    case SEATED -> "present";
                    case AWAY -> "away.short";
                    case DISCONNECTED -> "disconnected.short";
                }));
            }
            String statusText = String.join("  ", statusParts);
            if (!statusText.isEmpty()) caption(statusText, left, y + 14, textW, MUTED);
            if (mouseX >= left && mouseX < left + textW && mouseY >= y && mouseY < y + pitch) {
                tooltip = statusText.isEmpty() ? displayName : displayName + "\n" + statusText;
            }
        }
    }

    private void toggle(int index, String key, boolean value, Runnable change) {
        option(index, key, null, value, change);
    }

    private void information() {
        for (var info : TableSettings.Information.values()) {
            toggle(info.ordinal(), "info." + info.key(), settings.show(info),
                info == TableSettings.Information.REMAINING && !settings.showRiver ? null : () -> {
                    if (!settings.hidden.remove(info)) settings.hidden.add(info);
                });
        }
    }

    private void choice(int index, String key, String value, Runnable change) {
        option(index, key, format("settings.mchjong." + key + "." + value), null, change);
    }

    private void controls() {
        choice(0, "discard", settings.doubleClick ? "double_click" : "single_click", () -> settings.doubleClick = !settings.doubleClick);
        choice(1, "guides", settings.guideLines.name().toLowerCase(Locale.ROOT),
            () -> settings.guideLines = TableSettings.GuideLines.values()[(settings.guideLines.ordinal() + 1) % TableSettings.GuideLines.values().length]);
        toggle(2, "action_tiles", settings.actionTiles, () -> settings.actionTiles = !settings.actionTiles);
        toggle(3, "highlight", settings.highlightTiles, () -> settings.highlightTiles = !settings.highlightTiles);
        toggle(4, "highlight_matching", settings.highlightMatching, () -> settings.highlightMatching = !settings.highlightMatching);
        toggle(5, "animations", settings.animations, () -> settings.animations = !settings.animations);
        choice(6, "tile_labels", settings.notation ? "mpsz" : "name", () -> settings.notation = !settings.notation);
        toggle(7, "auto_seat", settings.autoSeat, () -> settings.autoSeat = !settings.autoSeat);
    }

    private void camera() {
        for (int i = 1; i <= 2; i++) {
            int index = i, top = row(i - 1);
            if (top < 0) continue;
            double value = i == 1 ? settings.cameraDistance : settings.cameraHeight;
            double progress = i == 1 ? (value - 1.6) / 1.2 : (value - 1.35) / 1.15;
            String key = i == 1 ? "settings.mchjong.camera_distance" : "settings.mchjong.camera_height";
            boolean hover = target(left, top, span, 20, () -> { dragging = index; slide(mouseX); });
            slider(left, top, span, 20, progress, format(key, String.format(Locale.ROOT, "%.2f", value)), hover, dragging == i);
        }
        option(2, "reset_view", null, null, () -> {
            if (table != null) table.renderer.controller.reset();
            else settings.camera().reset(settings.cameraDistance, settings.cameraHeight);
        });
        toggle(3, "river", settings.showRiver, () -> settings.showRiver = !settings.showRiver);
        choice(4, "panel_text", settings.faceViewer ? "viewer" : "seats", () -> settings.faceViewer = !settings.faceViewer);
    }

    private void resetCamera() {
        settings.cameraDistance = 2;
        settings.cameraHeight = 2.10;
        if (table != null) table.renderer.controller.reset();
        else settings.camera().reset(settings.cameraDistance, settings.cameraHeight);
    }

    private void reset() {
        releaseSliders();
        switch (tab) {
            case 0 -> settings.hidden.clear();
            case 1 -> {
                settings.doubleClick = settings.notation = false;
                settings.guideLines = TableSettings.GuideLines.HOVER;
                settings.actionTiles = settings.highlightTiles = settings.highlightMatching = settings.animations = settings.autoSeat = true;
            }
            case 2 -> {
                resetCamera();
                settings.showRiver = true;
                settings.faceViewer = false;
            }
            case 3 -> sound.reset();
        }
    }

    private void slide(int x) {
        double value = Math.clamp((x - left - 6) / (double) (span - 12), 0, 1);
        if (dragging == 1) settings.cameraDistance = 1.6 + value * 1.2;
        else settings.cameraHeight = 1.35 + value * 1.15;
        settings.camera().configure(settings.cameraDistance, settings.cameraHeight);
        if (table != null) table.renderer.controller.sync();
    }

    private void releaseSliders() {
        dragging = 0;
        sound.release();
    }

    @Override protected void keyTyped(char character, int key) throws IOException {
        if (rulesEditor != null) { rulesEditor.keyTyped(character, key); return; }
        if (key == Keyboard.KEY_ESCAPE) close();
        else if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_PRIOR) scroll(1);
        else if (key == Keyboard.KEY_RIGHT || key == Keyboard.KEY_NEXT) scroll(-1);
        else super.keyTyped(character, key);
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        if (button != 0) return;
        if (rulesEditor != null && table != null) {
            rulesEditor.focus(x, y);
            table.clickTarget(x, y);
            return;
        }
        for (var hit : targets) if (hit.contains(x, y)) {
            MahjongUi.playClick();
            clearTargets();
            hit.click().run();
            return;
        }
    }

    @Override protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (button != 0) return;
        if (dragging != 0) slide(x);
        else if (tab == 3) sound.drag(x);
    }

    @Override protected void mouseReleased(int x, int y, int button) {
        if (button == 0) releaseSliders();
    }
}
