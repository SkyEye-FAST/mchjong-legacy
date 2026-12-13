package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.INetHandler;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.*;

/** A drill-down view of native switches and the current server's optional award sets. */
final class AwardPanel {
    private static final LegacyAwards.Catalog EMPTY = new LegacyAwards.Catalog(List.of());
    private static INetHandler connection;
    private static LegacyAwards.Catalog catalog = EMPTY;
    private final LobbyUi ui;
    private final BooleanSupplier editable;
    private final Consumer<YakuSelection> finish;
    private final boolean ancientAllowed;
    private final List<String> nativeIds;
    private YakuSelection selected;
    private String group; // null: set list; empty: native awards
    private int page, pages, returnPage;

    static void receive(INetHandler source, LegacyAwards.Catalog snapshot) {
        var mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
            if (mc.getConnection() == source) {
                connection = source;
                catalog = snapshot;
            }
        });
    }

    private static LegacyAwards.Catalog catalog() {
        if (connection != Minecraft.getMinecraft().getConnection()) {
            connection = null;
            catalog = EMPTY;
        }
        return catalog;
    }

    static boolean available(YakuSelection selection) {
        return selection == null || selection.sets().isEmpty() || catalog().offers(selection);
    }

    static String label(YakuSelection selection) {
        return format("rules.mchjong.yaku_set.select", YakuSelection.nativeIds(selection.variant()).size()
            - selection.disabledNative().size() + selection.enabledCustom().size());
    }

    AwardPanel(LobbyUi ui, YakuSelection selected, boolean ancientAllowed, BooleanSupplier editable,
               Consumer<YakuSelection> finish) {
        this.ui = ui;
        this.selected = selected;
        this.ancientAllowed = ancientAllowed;
        this.editable = editable;
        this.finish = finish;
        nativeIds = YakuSelection.nativeIds(selected.variant()).stream().sorted().toList();
    }

    private List<YakuSet> sets() {
        var groups = new TreeMap<String, YakuSet>();
        for (var set : catalog().sets()) {
            if (set.variant() == selected.variant() && (ancientAllowed || !set.id().equals(BuiltinYakuSets.MAHJONG_SOUL_ANCIENT_ID)))
                groups.put(set.id(), set);
        }
        // Frozen definitions take precedence over their replacements until the draft is reset.
        for (var set : selected.sets()) groups.put(set.id(), set);
        return List.copyOf(groups.values());
    }

    private String name(YakuSet set) {
        if (set == null) return format("rules.mchjong.yaku_set.native");
        return set.id().equals(BuiltinYakuSets.MAHJONG_SOUL_ANCIENT_ID) ? format("rules.mchjong.yaku_set.ancient")
            : set.name().get(ui.mc.gameSettings.language);
    }

    private List<String> ids(YakuSet set) {
        return set == null ? nativeIds : set.awards().stream().map(YakuSet.Definition::id).toList();
    }

    private void update(YakuSelection value) {
        if (editable.getAsBoolean() && available(value)) selected = value;
        ui.screen.clearTargets();
    }

    private void groupRow(YakuSet set, int x, int y, int width, boolean canChange) {
        var ids = ids(set);
        long count = ids.stream().filter(selected::enabled).count();
        boolean all = count == ids.size();
        int toggle = Math.min(74, width / 4);
        ui.row(x, y, width - toggle - 4, name(set), count + " / " + ids.size(), null, Icon.RIGHT, () -> {
            group = set == null ? "" : set.id();
            returnPage = page;
            page = 0;
            ui.screen.clearTargets();
        });
        String state = format(all ? "rules.mchjong.yes" : count > 0 ? "rules.mchjong.yaku_set.partial" : "rules.mchjong.no");
        ui.control(x + width - toggle, y + 1, toggle, 20, state, all ? Style.SELECTED : Style.DOWN,
            !canChange ? null : () -> update(set != null ? selected.withSet(set, !all)
                : new YakuSelection(selected.variant(), selected.sets(), all ? Set.copyOf(nativeIds) : Set.of(),
                    selected.enabledCustom())));
    }

    static String nativeKey(String id) {
        if (id.startsWith("mchjong:riichi/")) return "yaku.mchjong." + id.substring("mchjong:riichi/".length());
        if (id.startsWith("mchjong:taiwan/")) return "taiwan.mchjong.pattern." + id.substring("mchjong:taiwan/".length());
        return id;
    }

    private void awardRow(YakuSet set, String id, int x, int y, int width, boolean canChange) {
        var award = set == null ? null : set.find(id);
        String language = ui.mc.gameSettings.language;
        String label = award == null ? format(nativeKey(id)) : award.name().get(language);
        boolean enabled = selected.enabled(id);
        ui.row(x, y, width, label, "", enabled, null, !canChange ? null
            : () -> update(set == null ? selected.withNative(id, !enabled) : selected.withCustom(set, id, !enabled)));
        if (award != null && ui.over(x, y, width, 22)) {
            var reward = award.reward();
            String value = switch (reward.type()) {
                case HAN -> format("rules.mchjong.yaku_set.han", reward.closed(), reward.open());
                case YAKUMAN -> format("rules.mchjong.yaku_set.yakuman", reward.closed(), reward.open());
                case TAI -> format("taiwan.mchjong.tai", reward.closed());
            };
            ui.hint(label + "\n" + value + "\n" + award.description().get(language));
        }
    }

    void draw() {
        var sets = sets();
        var set = sets.stream().filter(s -> s.id().equals(group)).findFirst().orElse(null);
        if (group != null && !group.isEmpty() && set == null) back();
        var ids = ids(set);
        int count = group == null ? sets.size() + 1 : ids.size();
        int span = Math.min(432, ui.screen.width - 48);
        int height = Math.min(Math.min(328, ui.screen.height - 16), 128 + 23 * count);
        int x = (ui.screen.width - span) / 2, top = (ui.screen.height - height) / 2, bottom = top + height - 30;
        int rows = Math.max(1, (height - 128) / 23);
        pages = Math.max(1, Math.ceilDiv(count, rows));
        page = Math.min(page, pages - 1);
        boolean available = available(selected), change = editable.getAsBoolean();
        panel(x - 12, top, span + 24, height);
        ui.text(group == null ? format("rules.mchjong.yaku_set.title") : name(set), x, top + 12, span, IVORY);
        int half = (span - 6) / 2;
        ui.control(x, top + 28, half, 20, format("rules.mchjong.yaku_set.defaults"), Style.TILE, !change ? null
            : () -> update(YakuSelection.defaults(selected.variant())));
        ui.control(x + half + 6, top + 28, half, 20, format("rules.mchjong.yaku_set.clear"), Style.TILE,
            !change ? null : () -> update(new YakuSelection(selected.variant(), List.of(), Set.copyOf(nativeIds), Set.of())));
        for (int i = 0; i < rows && page * rows + i < count; i++) {
            int index = page * rows + i, y = top + 54 + 23 * i;
            if (group == null) groupRow(index == 0 ? null : sets.get(index - 1), x, y, span, change && available);
            else awardRow(set, ids.get(index), x, y, span, change && available);
        }
        if (!available) ui.text(format("rules.mchjong.yaku_set.unavailable"), x, bottom - 38, span, GOLD);
        if (pages > 1) {
            ui.arrow(x, bottom - 26, 30, Icon.LEFT, page > 0 ? () -> scroll(-1) : null);
            centered((page + 1) + " / " + pages, x + span / 2, bottom - 21, span - 68, IVORY);
            ui.arrow(x + span - 30, bottom - 26, 30, Icon.RIGHT, page + 1 < pages ? () -> scroll(1) : null);
        }
        ui.control(x, bottom, half, 20, group == null ? format("gui.cancel") : format("gui.back"), Style.TILE, this::back);
        ui.control(x + half + 6, bottom, half, 20, format("gui.done"), Style.PRIMARY, () ->
            finish.accept(editable.getAsBoolean() && available(selected) ? selected : null));
    }

    void scroll(int delta) {
        page = Math.clamp(page + delta, 0, pages - 1);
        ui.screen.clearTargets();
    }

    private void back() {
        if (group == null) finish.accept(null);
        else {
            group = null;
            page = returnPage;
            ui.screen.clearTargets();
        }
    }

    void keyTyped(int key) {
        if (key == Keyboard.KEY_ESCAPE) back();
        else if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_PRIOR) scroll(-1);
        else if (key == Keyboard.KEY_RIGHT || key == Keyboard.KEY_NEXT) scroll(1);
    }
}
