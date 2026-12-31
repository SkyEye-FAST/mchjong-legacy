package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;
import static top.skyeyefast.mchjong.legacy.TableNetwork.Kind.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.*;

final class RoomLobby extends LobbyUi {
    private static final ResourceLocation BOT = new ResourceLocation("mchjong:textures/gui/sprites/portrait/bot.png");
    private static final String[] WINDS = {"east", "south", "west", "north"};
    private TableView view;
    private boolean settings;
    private boolean inviting;
    private boolean equipmentHelp;
    private int equipmentScroll;
    private int invitePage;
    private int first, page, sidebar, links, left, span, footer;
    private GuiTextField reserve, move;
    private RulesEditor editor;
    private LobbyProfile profile;
    private String ruleName;
    private long rosterOpened = net.minecraft.client.Minecraft.getSystemTime();

    RoomLobby(TableScreen screen) { super(screen); }

    void receive(TableView next) {
        if (!next.worldPolicy().invitationsEnabled() && !next.invite()) inviting = false;
        if (next.lobby().equipmentProblems().isEmpty()) {
            equipmentHelp = false;
            equipmentScroll = 0;
        }
        if (view != null && !next.worldPolicy().equals(view.worldPolicy())) dismiss();
        if (editor != null && editor.receive(next)) editor = null;
        ruleName = RulesEditor.summary(next.lobby().rules());
        if (view == null || !next.incarnation().equals(view.incarnation()) || next.roomDecision() != view.roomDecision()) {
            dismiss();
            if (view == null || !next.incarnation().equals(view.incarnation()))
                rosterOpened = net.minecraft.client.Minecraft.getSystemTime();
            if (view == null || !view.variant().equals(next.variant())) {
                first = -1;
                page = 0;
            }
            if (view == null || view.lobby().stage() != next.lobby().stage()) settings = false;
            reserve = move = null;
        }
        view = next;
    }

    private boolean member() { return view.viewer() >= 0 && view.viewer() < view.members().size(); }
    private boolean host() { return member() && view.viewer() == view.host() && view.exitVote() == null; }
    private boolean gathering() { return view.lobby().stage() == RoomSeating.Stage.GATHERING; }

    private Runnable action(String name, Integer... args) {
        for (var option : view.controls()) {
            if (option.name().equals(name) && option.arguments().equals(List.of(args))) return send(option);
        }
        return null;
    }

    private Runnable send(TableView.Option option) {
        return () -> screen.choose(ROOM, view.roomDecision(), option.index());
    }

    void draw(int x, int y) {
        begin(x, y);
        int w = screen.width, h = screen.height;
        sidebar = Math.clamp((w - 32) * 4 / 15, 96, 150);
        links = h - 106;
        left = 26 + sidebar;
        span = w - 16 - left;
        footer = h - 40;
        if (profile != null) profile.draw();
        else if (inviting) invitations();
        else if (equipmentHelp) equipmentHelp();
        else if (editor != null) editor.draw();
        else if (reserve != null) clock();
        else {
            panel(4, 4, w - 8, h - 8);
            header();
            navigation();
            if (settings) settings();
            else roster();
            footer();
        }
        finish(x, y);
    }

    private String subtitle() {
        if (view.profile() != null) return FreePlayPanel.profileName(VariantDefinitions.freePlayProfile(view.profile()).orElseThrow());
        return ruleName;
    }

    private void header() {
        String title = format("lobby.mchjong.stage." + view.lobby().stage().name().toLowerCase(Locale.ROOT));
        String subtitle = subtitle();
        String[] keys = {"settings.mchjong.scopes", "action.mchjong.leave_room", "room.mchjong.dissolve"};
        int w = 56;
        for (String key : keys) w = Math.max(w, font.getStringWidth(format(key)) + 20);
        w = Math.min(w, Math.max(56, (screen.width - 32) / 6));
        int x = screen.width - 16 - 3 * w - 10;
        int space = x - 26;
        int offset = font.getStringWidth(title) * 2 + 10;
        if (offset + font.getStringWidth(subtitle) <= space) {
            large(title, 16, 18, IVORY);
            text(subtitle, 16 + offset, 26, space - offset, MUTED);
        } else {
            text(title, 16, 18, space, IVORY);
            text(subtitle, 16, 29, space, MUTED);
        }
        for (int i = 0; i < keys.length; i++, x += w + 5) {
            String label = format(keys[i]);
            if (i > 0 && font.getStringWidth(label) > w - 10) label = format(keys[i] + ".short");
            Runnable click = switch (i) {
                case 0 -> screen::openSettings;
                case 1 -> action("leave_room");
                default -> host() ? screen::requestExit : null;
            };
            control(x, 16, w, 22, label, i == 0 ? Style.TILE : Style.DANGER, click);
        }
    }

    private int visible() { return Math.max(1, (links - 47 - 8 + 4) / 26); }

    private void navigation() {
        var variants = MahjongVariant.values();
        int rows = visible(), count = variants.size();
        int selected = 0;
        for (int i = 0; i < count; i++) if (variants.get(i).key().equals(view.variant())) selected = i;
        if (first < 0) first = Math.max(0, selected - rows + 1);
        first = Math.clamp(first, 0, Math.max(0, count - rows));
        int w = sidebar - (rows < count ? 6 : 0);
        for (int i = first; i < Math.min(count, first + rows); i++) {
            int y = 47 + (i - first) * 26;
            int index = i;
            boolean active = i == selected, editable = host() && gathering();
            Style style = active ? Style.SELECTED : editable ? Style.DOWN : Style.DOWN_DISABLED;
            boolean hover = !menuOpen() && !active && editable && screen.target(16, y, w, 22,
                () -> screen.choose(VARIANT, view.roomDecision(), index));
            MahjongUi.button(16, y, w, 22, "", style, hover);
            text(format("variant.mchjong." + variants.get(i).key()), 24, faceCenter(y, 22, style), w - 16, style.caption);
            if (!editable && over(16, y, w, 22)) hint(format("lobby.mchjong.variant_host_only"));
        }
        if (rows < count) {
            int track = rows * 26 - 4, x = 16 + sidebar - 3;
            scrollThumb(x, 47, track, first, rows, count);
            if (!menuOpen()) screen.target(x - 2, 47, 6, track, () -> first = Math.clamp((my - 47) * count / track, 0, count - rows));
        }
        groove(16, links, sidebar, 90, false, false);
        for (int i = 1; i < 4; i++) drawRect(21, links + 22 * i, 11 + sidebar, links + 22 * i + 1, 0x55000000);
        link(16, links + 1, sidebar, format(settings ? "room.mchjong.participants" : "lobby.mchjong.match_settings"),
            () -> {
                settings = !settings;
                if (!settings) rosterOpened = net.minecraft.client.Minecraft.getSystemTime();
            });
        link(16, links + 23, sidebar, format("ui.mchjong.invite"), member() && (view.worldPolicy().invitationsEnabled() || view.invite())
            ? () -> { inviting = true; invitePage = 0; } : null);
        link(16, links + 45, sidebar, format("replay.mchjong.title"), member() && view.worldPolicy().replaysEnabled()
            ? () -> mc.player.sendChatMessage("/mchjong replays") : null);
        link(16, links + 67, sidebar, format("profile.mchjong.title"), member()
            ? () -> screen.choose(STATISTICS, view.roomDecision(), 0) : null);
    }

    void profile(top.skyeyefast.mchjong.engine.stats.ProfileView data) {
        if (!member() || editor != null || inviting || reserve != null || menuOpen()) return;
        screen.clearTargets();
        profile = new LobbyProfile(this, data, view.members().get(view.viewer()), () -> profile = null);
    }

    private void invitations() {
        int w = Math.min(320, screen.width - 40), h = Math.min(238, screen.height - 48);
        int x = (screen.width - w) / 2, y = (screen.height - h) / 2;
        int paging = y + h - 58, rows = Math.max(1, (paging - y - 36) / 24);
        var choices = new ArrayList<Choice>();
        if (view.invite()) choices.add(new Choice(format("legacy.mchjong.invite"),
            () -> screen.choose(INVITE, view.roomDecision(), 0)));
        boolean full = view.members().stream().noneMatch(m -> m.name().isEmpty());
        var connection = mc.getConnection();
        if (view.worldPolicy().invitationsEnabled() && connection != null) connection.getPlayerInfoMap().stream().map(info -> info.getGameProfile())
            .filter(p -> !p.getId().equals(mc.player.getUniqueID()))
            .sorted(java.util.Comparator.comparing(p -> p.getName(), String.CASE_INSENSITIVE_ORDER))
            .forEach(p -> {
                boolean joined = view.members().stream().anyMatch(m -> !m.bot() && m.name().equals(p.getName()));
                choices.add(new Choice(p.getName(), joined || full ? null
                    : () -> mc.player.sendChatMessage("/mchjong invite " + p.getId())));
            });
        int pages = Math.max(1, Math.ceilDiv(choices.size(), rows));
        invitePage = Math.clamp(invitePage, 0, pages - 1);
        panel(x - 12, y, w + 24, h);
        text(format("ui.mchjong.invite"), x, y + 12, w, IVORY);
        for (int i = 0; i < rows && invitePage * rows + i < choices.size(); i++) {
            var entry = choices.get(invitePage * rows + i);
            control(x, y + 36 + i * 24, w, 20, entry.label(), Style.TILE, entry.action() == null ? null : () -> {
                entry.action().run();
                inviting = false;
            });
        }
        arrow(x, paging, 32, Icon.LEFT, invitePage > 0 ? () -> invitePage-- : null);
        arrow(x + w - 32, paging, 32, Icon.RIGHT, invitePage + 1 < pages ? () -> invitePage++ : null);
        if (pages > 1) centered((invitePage + 1) + " / " + pages, screen.width / 2, paging + 6, w - 70, MUTED);
        control(x, paging + 26, w, 20, format("gui.done"), Style.TILE, () -> inviting = false);
    }

    private void roster() {
        int count = view.members().size();
        boolean washizu = view.lobby().rules().variant() == MahjongVariant.RIICHI
            && view.lobby().rules().restore() instanceof RiichiRules r && r.preset() == RiichiPreset.WASHIZU;
        int height = Math.clamp((footer - 6 - 47 - (count - 1) * 4) / count, 20, 42);
        int size = Math.clamp(height - 12, 8, 30);
        var tablePos = screen.tablePos();
        StatisticsUi.beginScissor(mc, left, 47, left + span, footer - 4);
        for (int i = 0; i < count; i++) {
            int y = 47 + i * (height + 4), mid = y + height / 2;
            var member = view.members().get(i);
            float enter = StatisticsUi.progress(rosterOpened + i * 45L, 180L);
            float offset = (1f - StatisticsUi.easeOut(enter)) * 24f;
            GlStateManager.pushMatrix();
            if (offset > 0.2f) GlStateManager.translate(offset, 0, 0);
            groove(left, y, span, height, i == view.viewer(), false);
            boolean hasBotControl = hasBotDropdown(i);
            int right = seatControls(i, member, mid, Math.min(22, height - 6));
            String role = washizu ? format(TableHud.washizuRoleKey(i)) : "";
            if (!washizu && member.wind() >= 0) {
                String wind = format("wind.mchjong." + WINDS[member.wind()] + ".short");
                int windColor = member.wind() == 0 ? SEAL_TEXT : IVORY;
                if (height >= 30) large(wind, left + 8, mid - 8, windColor);
                else text(wind, left + 8, mid - 4, 20, windColor);
            }
            int face = washizu ? left + 8 : left + 36;
            if (!member.name().isEmpty()) portrait(member, face, mid - size / 2, size);
            int x = face + size + 10;
            String name = member.name().isEmpty() ? format("room.mchjong.empty") : screen.name(i);
            text(name, x, mid - (height >= 30 ? 11 : 4), right - x, member.name().isEmpty() ? MUTED : IVORY);
            if (!role.isEmpty() && height >= 30) {
                text(role, x, mid + 3, right - x, GOLD);
                x += font.getStringWidth(role) + 10;
            }
            if (member.name().isEmpty()) {
                GlStateManager.popMatrix();
                if (!role.isEmpty() && over(left, y, right - left, height)) hint(name + "\n" + role);
                continue;
            }
            String status = member.maid() ? format("room.mchjong.maid") : member.bot() ? format("ui.mchjong.bot", "").strip()
                : format("room.mchjong." + switch (member.presence()) {
                    case SEATED -> "present";
                    case AWAY -> "away.short";
                    case DISCONNECTED -> "disconnected.short";
                });
            String botLabel = member.bot() && !member.maid()
                ? (member.externalBotId() != null ? view.botName(member) : format(member.difficulty()))
                : null;
            if (height >= 30) {
                if (i == view.host()) x = word("room.mchjong.host.short", x, mid + 3, right, GOLD);
                text(status, x, mid + 3, right - x, member.presence() == PlayerPresence.DISCONNECTED ? NEGATIVE : MUTED);
                x += font.getStringWidth(status) + 10;
                if (botLabel != null && !hasBotControl) {
                    text(botLabel, x, mid + 3, right - x, MUTED);
                    x += font.getStringWidth(botLabel) + 10;
                }
                if (member.ready()) word("ui.mchjong.ready", x, mid + 3, right, POSITIVE);
            }
            var service = view.botService();
            String error = service != null && i < service.seatErrors().size() ? service.seatErrors().get(i) : null;
            if (error != null) text("!", right - 9, mid - 4, 8, NEGATIVE);
            GlStateManager.popMatrix();
            if (over(left, y, right - left, height)) {
                var sb = new StringBuilder(name);
                if (!role.isEmpty()) sb.append('\n').append(role);
                sb.append("   ").append(status);
                if (botLabel != null) sb.append("   ").append(botLabel);
                if (member.ready()) sb.append("   ").append(format("ui.mchjong.ready"));
                if (member.wind() >= 0 && tablePos != null) {
                    var seatPos = TableSeats.stool(tablePos, member.wind());
                    sb.append('\n').append(!role.isEmpty()
                        ? format("room.mchjong.role_position", role, seatPos.getX(), seatPos.getY(), seatPos.getZ())
                        : format("room.mchjong.position", format("wind.mchjong." + WINDS[member.wind()]),
                            seatPos.getX(), seatPos.getY(), seatPos.getZ()));
                }
                if (error != null) sb.append('\n').append(format("bot.mchjong.service." + error));
                hint(sb.toString());
            }
        }
        StatisticsUi.endScissor();
    }

    private boolean hasBotDropdown(int seat) {
        int count = 0;
        for (var option : view.controls()) {
            var args = option.arguments();
            if (args.isEmpty() || args.getFirst() != seat) continue;
            if (option.name().equals("set_bot") && args.size() == 2) count++;
            if (option.name().equals("remove_bot")) count++;
            if (count > 1) return true;
        }
        return false;
    }

    private int word(String key, int x, int y, int right, int color) {
        String label = format(key);
        text(label, x, y, right - x, color);
        return x + font.getStringWidth(label) + 10;
    }

    static void portrait(TableView.Member member, int x, int y, int size) {
        portrait(null, member.bot(), member.maid(), member.name(), x, y, size);
    }

    static void portrait(java.util.UUID id, boolean bot, boolean maid, String name, int x, int y, int size) {
        var mc = net.minecraft.client.Minecraft.getMinecraft();
        GlStateManager.color(1, 1, 1, 1);
        if (maid) {
            drawRect(x, y, x + size, y + size, INPUT);
            var companion = seatedCompanion(mc, name);
            if (companion != null) drawCompanionHead(mc, companion, x, y, size);
            return;
        }
        if (bot) {
            mc.getTextureManager().bindTexture(BOT);
            drawModalRectWithCustomSizedTexture(x, y, 0, 0, size, size, size, size);
            return;
        }
        var connection = mc.getConnection();
        var info = connection == null ? null : (id != null ? connection.getPlayerInfo(id) : connection.getPlayerInfo(name));
        var fallbackId = id != null ? id
            : java.util.UUID.nameUUIDFromBytes(("OfflinePlayer:" + (name == null ? "" : name))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var skin = info != null ? info.getLocationSkin()
            : net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin(fallbackId);
        mc.getTextureManager().bindTexture(skin);
        drawScaledCustomSizeModalRect(x, y, 8, 8, 8, 8, size, size, 64, 64);
        GlStateManager.enableBlend();
        drawScaledCustomSizeModalRect(x, y, 40, 8, 8, 8, size, size, 64, 64);
        GlStateManager.disableBlend();
    }

    private static net.minecraft.entity.EntityLivingBase seatedCompanion(net.minecraft.client.Minecraft mc, String name) {
        if (mc.world == null || name == null || name.isEmpty()) return null;
        String translated = net.minecraft.client.resources.I18n.hasKey(name)
            ? net.minecraft.client.resources.I18n.format(name) : name;
        net.minecraft.entity.EntityLivingBase found = null;
        double nearest = Double.MAX_VALUE;
        for (var entity : mc.world.loadedEntityList) {
            if (!(entity instanceof net.minecraft.entity.EntityLivingBase living)
                || entity instanceof net.minecraft.entity.player.EntityPlayer
                || !(living.getRidingEntity() instanceof SeatEntity)) continue;
            String entityName = living.getName();
            if (!entityName.equals(name) && !entityName.equals(translated)
                && !living.getDisplayName().getUnformattedText().equals(name)) continue;
            double d = mc.player == null ? 0 : living.getDistanceSq(mc.player);
            if (d < nearest) { nearest = d; found = living; }
        }
        return found;
    }

    private static void drawCompanionHead(net.minecraft.client.Minecraft mc, net.minecraft.entity.EntityLivingBase entity,
                                          int x, int y, int size) {
        var res = new net.minecraft.client.gui.ScaledResolution(mc);
        int sf = res.getScaleFactor();
        int sx = x * sf, sy = (res.getScaledHeight() - (y + size)) * sf;
        int sw = Math.max(0, size * sf), sh = Math.max(0, size * sf);
        if (sw == 0 || sh == 0) return;
        float body = entity.renderYawOffset, yaw = entity.rotationYaw, pitch = entity.rotationPitch;
        float head = entity.rotationYawHead, prevHead = entity.prevRotationYawHead;
        entity.renderYawOffset = 180;
        entity.rotationYaw = 180;
        entity.rotationPitch = 0;
        entity.rotationYawHead = 180;
        entity.prevRotationYawHead = 180;
        int scale = Math.max(1, Math.round(size * 1.9f));
        int footY = Math.round(y + size * 0.55f + entity.getEyeHeight() * scale);
        GlStateManager.pushMatrix();
        org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
        org.lwjgl.opengl.GL11.glScissor(sx, sy, sw, sh);
        try {
            net.minecraft.client.gui.inventory.GuiInventory.drawEntityOnScreen(
                x + size / 2, footY, scale, 0, 0, entity);
        } finally {
            org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
            net.minecraft.client.renderer.RenderHelper.disableStandardItemLighting();
            GlStateManager.disableLighting();
            GlStateManager.disableDepth();
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.popMatrix();
            entity.renderYawOffset = body;
            entity.rotationYaw = yaw;
            entity.rotationPitch = pitch;
            entity.rotationYawHead = head;
            entity.prevRotationYawHead = prevHead;
        }
    }

    private int seatControls(int seat, TableView.Member member, int mid, int h) {
        int right = left + span - 10, y = mid - h / 2;
        var choices = new ArrayList<Choice>();
        for (var option : view.controls()) {
            var args = option.arguments();
            if (args.isEmpty() || args.getFirst() != seat) continue;
            if (option.name().equals("set_bot") && args.size() == 2) {
                int choice = args.get(1);
                var builtIn = BotDifficulty.values();
                var external = view.lobby().externalBots();
                if (choice < 0 || choice >= builtIn.length + external.size()) continue;
                if (choice < builtIn.length) {
                    String key = builtIn[choice].translationKey();
                    choices.add(new Choice(format(key), send(option),
                        member.bot() && member.externalBotId() == null && key.equals(member.difficulty())));
                } else {
                    var bot = external.get(choice - builtIn.length);
                    choices.add(new Choice(bot.name(), send(option), bot.id().equals(member.externalBotId())));
                }
            }
            if (option.name().equals("remove_bot")) choices.add(new Choice(format("action.mchjong.remove_bot"), send(option)));
        }
        if (!choices.isEmpty()) {
            String buttonLabel = member.externalBotId() != null ? view.botName(member)
                : format(member.bot() ? member.difficulty() : "room.mchjong.add_bot");
            int buttonWidth = Math.min(130, Math.max(72, font.getStringWidth(buttonLabel) + 26));
            right -= buttonWidth;
            if (choices.size() == 1) control(right, y, buttonWidth, h, choices.getFirst().label(), Style.TILE, choices.getFirst().action());
            else dropdown(right, y, buttonWidth, h, buttonLabel, choices);
        } else {
            for (String type : List.of("kick", "transfer_host")) {
                Runnable click = action(type, seat);
                if (click == null) continue;
                boolean kick = type.equals("kick");
                int w = Math.min(72, (span - 92) / 2);
                right -= w;
                control(right, y, w, h, format(kick ? "room.mchjong.kick" : "room.mchjong.transfer"), kick ? Style.DANGER : Style.TILE, click);
                if (over(right, y, w, h)) hint(format(kick ? "room.mchjong.kick_player" : "room.mchjong.transfer_host", member.name()));
                right -= 4;
            }
        }
        return right - 4;
    }

    private void footer() {
        if (view.lobby().stage() == RoomSeating.Stage.DRAWING) {
            int count = view.members().size(), step = (span + 4) / count;
            for (int i = 0; i < count; i++)
                control(left + i * step, footer, step - 4, 24, format("room.mchjong.wind_tile", i + 1), Style.PRIMARY, action("draw_wind", i));
            return;
        }
        Runnable fill = action("fill_bots"), next = action(gathering() ? "begin_seating" : "ready");
        String label = gathering()
            ? next != null ? view.lobby().manual() ? "room.mchjong.start_manual" : "room.mchjong.start_auto"
                : host() ? "lobby.mchjong.wait_players" : "room.mchjong.wait_host"
            : next == null ? "room.mchjong.take_seats" : member() && view.members().get(view.viewer()).ready() ? "action.mchjong.unready" : "action.mchjong.ready";
        PreparationProblem problem = view.lobby().equipmentProblem();
        String primary = format(next == null && problem != null ? problem.translationKey() : label);
        String secondary = format("action.mchjong.fill_bots");
        int w = Math.min(fill == null ? span : (span - 4) / 2, Math.max(170,
            Math.max(font.getStringWidth(primary), fill == null ? 0 : font.getStringWidth(secondary)) + 40));
        int x = left + span - w;
        if (fill != null) control(x - w - 4, footer, w, 24, secondary, next == null ? Style.PRIMARY : Style.TILE, fill);
        control(x, footer, w, 24, primary, Style.PRIMARY, problem == null ? next : () -> {
            equipmentHelp = true;
            screen.clearTargets();
        });
        if (problem != null && over(x, footer, w, 24)) {
            var problems = view.lobby().equipmentProblems();
            var details = new StringBuilder();
            for (var p : problems) {
                if (details.length() > 0) details.append('\n');
                details.append(format(p.translationKey()));
            }
            hint(details.toString());
        }
    }

    private void equipmentHelp() {
        int w = Math.min(370, screen.width - 40);
        int h = Math.min(240, screen.height - 24);
        int x = (screen.width - w) / 2;
        int y = (screen.height - h) / 2;
        panel(x, y, w, h);
        large(format("room.mchjong.equipment.title"), x + 15, y + 13, IVORY);
        var problems = view.lobby().equipmentProblems();
        var lines = new ArrayList<String[]>();
        for (var problem : problems) {
            lines.add(new String[]{format(problem.translationKey()), "gold"});
            for (String line : font.listFormattedStringToWidth(format(problem.translationKey() + ".description"), w - 34)) {
                lines.add(new String[]{line, "ivory"});
            }
            lines.add(new String[]{"", "gap"});
        }
        int contentTop = y + 38, contentBottom = y + h - 38;
        int visibleRows = Math.max(1, (contentBottom - contentTop) / 11);
        int maxScroll = Math.max(0, lines.size() - visibleRows);
        equipmentScroll = Math.clamp(equipmentScroll, 0, maxScroll);
        int row = contentTop;
        for (int i = equipmentScroll; i < Math.min(lines.size(), equipmentScroll + visibleRows); i++) {
            var entry = lines.get(i);
            if (!entry[0].isEmpty()) text(entry[0], x + 15, row, w - 34, "gold".equals(entry[1]) ? GOLD : IVORY);
            row += 11;
        }
        if (maxScroll > 0) scrollThumb(x + w - 10, contentTop, contentBottom - contentTop, equipmentScroll, visibleRows, lines.size());
        control(x + w - 95, y + h - 30, 80, 20, format("gui.back"), Style.TILE, () -> {
            equipmentHelp = false;
            equipmentScroll = 0;
            screen.clearTargets();
        });
    }

    private record Setting(String label, String value, Boolean checked, Icon icon,
                           java.util.function.IntConsumer click, String description) {
        Setting(String label, String value, Boolean checked, Icon icon, java.util.function.IntConsumer click) {
            this(label, value, checked, icon, click, null);
        }
    }

    private void settings() {
        var options = new ArrayList<Setting>();
        var room = view.lobby();
        boolean free = view.profile() != null;
        if (free) options.add(new Setting(format("free_play.mchjong.profile"), subtitle(), null, Icon.DROP,
            host() && gathering() ? this::profiles : null));
        else options.add(new Setting(format("rules.mchjong.title"), subtitle(), null, Icon.RIGHT,
            _ -> editor = new RulesEditor(this, view, () -> editor = null)));
        if (room.visibility() != null) {
            options.add(new Setting(format("settings.mchjong.hand_visibility.label"), visibility(room.visibility()), null, Icon.DROP, host() ? y -> {
                var choices = new ArrayList<Choice>();
                for (var v : PlayerHandVisibility.values()) choices.add(new Choice(visibility(v),
                    () -> screen.choose(VISIBILITY, view.roomDecision(), v.ordinal()), v == room.visibility()));
                openMenu(left, y, span, 22, choices);
            } : null));
            toggle(options, "open_hands", room.openHands(), OPEN_HANDS);
        }
        if (!free) {
            var time = room.clock();
            options.add(new Setting(format("ui.mchjong.clock_settings"),
                format("lobby.mchjong.clock_summary", time.moveSeconds(), time.reserveSeconds()), null, Icon.RIGHT, host() ? _ -> {
                    reserve = number(Integer.toString(time.reserveSeconds()), 200, 3, false);
                    move = number(Integer.toString(time.moveSeconds()), 200, 3, false);
                } : null));
            if (room.manual()) toggle(options, "manual_timeout", room.manualTimeout(), MANUAL_TIMEOUT);
        }
        if (!free) {
            String help = view.allowHints() ? format("settings.mchjong.convenience_hints_help")
                : format("settings.mchjong.convenience_hints_help") + "\n"
                    + format("settings.mchjong.allow_convenience_hints") + ": " + format("options.off");
            options.add(new Setting(format("settings.mchjong.convenience_hints"), "", view.hints(), null,
                host() && view.allowHints() ? _ -> screen.choose(HINTS, view.roomDecision(), view.hints() ? 0 : 1) : null,
                help));
        }
        int rows = (footer - 6 - 47) / 22;
        boolean paged = rows < options.size();
        if (paged) rows--;
        int pages = Math.ceilDiv(options.size(), rows);
        page = Math.min(page, pages - 1);
        int count = Math.min(rows, options.size() - page * rows);
        groove(left, 47, span, count * 22 + 2, false, false);
        for (int i = 0; i < count; i++) {
            int y = 48 + 22 * i;
            if (i > 0) drawRect(left + 5, y - 1, left + span - 5, y, 0x55000000);
            var option = options.get(page * rows + i);
            row(left, y, span, option.label(), option.value(), option.checked(), option.icon(),
                option.click() == null ? null : () -> option.click().accept(y));
            String desc = option.description() != null ? option.description() : settingHelp(option.label());
            if (desc != null && over(left, y, span, 22)) hint(option.label() + "\n" + desc);
        }
        if (paged) {
            int y = footer - 26;
            arrow(left, y, 30, Icon.LEFT, page > 0 ? () -> page-- : null);
            centered((page + 1) + " / " + pages, left + span / 2, y + 5, span - 64, IVORY);
            arrow(left + span - 30, y, 30, Icon.RIGHT, page + 1 < pages ? () -> page++ : null);
        }
    }

    private static String visibility(PlayerHandVisibility v) {
        return format("settings.mchjong.hand_visibility." + v.name().toLowerCase(Locale.ROOT));
    }

    private void toggle(List<Setting> options, String key, boolean enabled, TableNetwork.Kind kind) {
        options.add(new Setting(format("settings.mchjong." + key), "", enabled, null,
            host() ? _ -> screen.choose(kind, view.roomDecision(), enabled ? 0 : 1) : null));
    }

    private static String settingHelp(String label) {
        if (label.equals(format("settings.mchjong.open_hands"))) return format("settings.mchjong.open_hands.description");
        if (label.equals(format("settings.mchjong.manual_timeout"))) return format("settings.mchjong.manual_timeout.description");
        if (label.equals(format("settings.mchjong.convenience_hints"))) return format("settings.mchjong.convenience_hints_help");
        return null;
    }

    private void profiles(int y) {
        var choices = new ArrayList<Choice>();
        boolean fourth = view.members().size() == 4 && !view.members().get(3).name().isEmpty();
        for (var profile : VariantDefinitions.freePlayProfiles()) {
            int index = choices.size();
            choices.add(new Choice(FreePlayPanel.profileName(profile), fourth && profile.seats() == 3 ? null
                : () -> screen.choose(PROFILE, view.roomDecision(), index), profile.id().equals(view.profile())));
        }
        openMenu(left, y, span, 22, choices);
    }

    private void clock() {
        int x = screen.width / 2 - 100, y = (screen.height - 180) / 2;
        panel(x - 12, y, 224, 180);
        text(format("ui.mchjong.clock_settings"), x, y + 12, 200, IVORY);
        text(format("ui.mchjong.reserve_time"), x, y + 34, 200, MUTED);
        text(format("ui.mchjong.move_time"), x, y + 80, 200, MUTED);
        int r = integer(reserve), m = integer(move);
        boolean validReserve = r >= 0 && r <= 600, validMove = m >= 1 && m <= 120;
        field(reserve, x, y + 48, validReserve);
        field(move, x, y + 94, validMove);
        control(x, y + 148, 96, 20, format("gui.done"), Style.PRIMARY, validReserve && validMove ? () -> {
            TableNetwork.choose(screen.inventorySlots.windowId, view.incarnation(), CLOCK, view.roomDecision(), r, List.of(m));
            reserve = move = null;
        } : null);
        control(x + 104, y + 148, 96, 20, format("gui.cancel"), Style.TILE, () -> reserve = move = null);
    }

    void focus(int x, int y) {
        if (editor != null && !menuOpen()) editor.focus(x, y);
        if (reserve != null) {
            reserve.mouseClicked(x, y, 0);
            move.mouseClicked(x, y, 0);
        }
    }

    boolean keyTyped(char character, int key) {
        if (menuKey(key)) return true;
        if (equipmentHelp) {
            if (key == Keyboard.KEY_ESCAPE) {
                equipmentHelp = false;
                screen.clearTargets();
            }
            return true;
        }
        if (profile != null) {
            if (key == Keyboard.KEY_ESCAPE) {
                profile = null;
                screen.clearTargets();
            }
            return true;
        }
        if (inviting) {
            if (key == Keyboard.KEY_ESCAPE) {
                inviting = false;
                screen.clearTargets();
            }
            return true;
        }
        if (editor != null) {
            editor.keyTyped(character, key);
            return true;
        }
        if (reserve != null) {
            if (key == Keyboard.KEY_ESCAPE) {
                reserve = move = null;
                screen.clearTargets();
            } else if (key == Keyboard.KEY_TAB) {
                move.setFocused(reserve.isFocused());
                reserve.setFocused(!move.isFocused());
            } else {
                reserve.textboxKeyTyped(character, key);
                move.textboxKeyTyped(character, key);
            }
            return true;
        }
        return false;
    }

    void scroll(int x, int y, int delta) {
        if (menuOpen()) scrollMenu(delta);
        else if (profile != null) profile.scroll(delta);
        else if (inviting) invitePage += delta;
        else if (equipmentHelp) equipmentScroll += delta;
        else if (editor != null) editor.scroll(delta);
        else if (reserve == null && x >= 16 && x < 16 + sidebar && y >= 45 && y < links - 6) {
            first = Math.clamp(first + delta, 0, Math.max(0, MahjongVariant.values().size() - visible()));
            screen.clearTargets();
        }
    }
}
