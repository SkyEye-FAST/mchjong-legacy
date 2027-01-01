package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;
import static top.skyeyefast.mchjong.legacy.LobbyUi.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.*;

/** A local draft stays separate from the last server-confirmed room until Apply is acknowledged. */
final class RulesEditor {
    private enum Category {
        BASIC, POINTS, SCORING, FLOW, CALLS, PAYMENTS, WASHIZU;

        static Category of(RiichiRuleOption option) {
            return switch (option) {
                case KUITAN, RED_FIVES, MIN_HAN, MATCH_LENGTH -> BASIC;
                default -> option.group() == RiichiRuleOption.Group.UMA ? POINTS : valueOf(option.group().name());
            };
        }
    }
    private static final String[] PAYMENTS = {"base", "per_tai", "dealer", "repeat"};
    private final LobbyUi ui;
    private final Runnable close;
    private final Map<Integer, GuiTextField> fields = new HashMap<>();
    private final List<Integer> visible = new ArrayList<>();
    private final Set<Integer> invalid = new HashSet<>();
    private final List<String> categories;
    private TableView view;
    private long baseline;
    private MatchRules draft;
    private TableRules model;
    /** The Sichuan preset last chosen, which stays the one to restore while its options are edited. */
    private SichuanPreset sichuan;
    private boolean pending, rejected;
    private int category, page, pages, x, width;
    private RuleTemplatesPanel templates;
    private AwardPanel awards;

    RulesEditor(LobbyUi ui, TableView view, Runnable close) {
        this.ui = ui;
        this.close = close;
        this.view = view;
        reload();
        categories = switch (model) {
            case RiichiRules _ -> Arrays.stream(Category.values())
                .map(c -> "rules.mchjong.group." + c.name().toLowerCase(Locale.ROOT)).toList();
            case SichuanRules _ -> Arrays.stream(SichuanRuleOption.Group.values()).map(SichuanRuleOption.Group::translationKey).toList();
            case TaiwanGameState.Rules _ -> List.of("rules.mchjong.group.basic", "taiwan.mchjong.payment_rules");
            case null, default -> List.of();
        };
    }

    static String summary(MatchRules rules) {
        if (rules.values().isEmpty()) return format("variant.mchjong." + rules.variant().key());
        return switch (rules.restore()) {
            case RiichiRules r -> custom(format(r.preset().translationKey()), r.custom());
            case SichuanRules s -> format(SichuanPreset.match(s) == null ? "rules.mchjong.custom" : SichuanPreset.match(s).translationKey());
            case HongKongRules h -> format("calculator.mchjong.preset." + (h.flowers() ? "with_flowers" : "without_flowers"));
            case TaiwanGameState.Rules t -> {
                var p = TaiwanPreset.values()[rules.preset()];
                yield custom(taiwanName(p), !t.equals(TaiwanGameState.Rules.of(p.rules())));
            }
            default -> throw new IllegalStateException();
        };
    }

    private static String custom(String name, boolean custom) {
        return custom ? format("rules.mchjong.custom_preset", name) : name;
    }

    private static String taiwanName(TaiwanPreset preset) {
        return format("taiwan.mchjong.preset." + preset.name().toLowerCase(Locale.ROOT));
    }

    private List<Category> visibleCategories() {
        if (model instanceof RiichiRules r) {
            var list = new ArrayList<Category>();
            for (var c : Category.values()) {
                if (c == Category.BASIC || Arrays.stream(RiichiRuleOption.values())
                        .anyMatch(o -> Category.of(o) == c && o.visible(r))) {
                    list.add(c);
                }
            }
            return list;
        }
        return List.of();
    }

    private Category activeCategory() {
        var visible = visibleCategories();
        if (visible.isEmpty()) return Category.BASIC;
        category = Math.clamp(category, 0, visible.size() - 1);
        return visible.get(category);
    }

    private List<String> activeCategoryKeys() {
        if (model instanceof RiichiRules) {
            return visibleCategories().stream()
                .map(c -> "rules.mchjong.group." + c.name().toLowerCase(Locale.ROOT)).toList();
        }
        return categories;
    }

    private void reload() {
        baseline = view.roomDecision();
        category = page = 0;
        var rules = view.matchRules();
        if (rules != null) reset(rules);
    }

    private void reset(MatchRules rules) {
        fields.clear();
        invalid.clear();
        visible.clear();
        rejected = false;
        draft = rules;
        model = rules.values().isEmpty() ? null : rules.restore();
        sichuan = model instanceof SichuanRules s ? SichuanPreset.match(s) : null;
    }

    boolean receive(TableView next) {
        if (!view.incarnation().equals(next.incarnation()) || !view.variant().equals(next.variant())) return true;
        view = next;
        var rules = next.matchRules();
        if (pending && rules != null) {
            pending = false;
            if (draft.equals(rules)) return true;
            rejected = true;
        }
        return false;
    }

    private boolean stale() { return view.roomDecision() != baseline; }

    private String baseEditReason() {
        if (ui.mc.getConnection() == null) return "rules.mchjong.disconnected";
        if (pending) return "rules.mchjong.pending";
        if (stale()) return "rules.mchjong.stale";
        if (view.lobby() == null || view.exitVote() != null) return "rules.mchjong.phase_locked";
        return view.viewer() < 0 || view.host() != view.viewer() ? "rules.mchjong.host_only" : null;
    }

    private boolean editable() { return baseEditReason() == null; }

    private String customReason() {
        String base = baseEditReason();
        if (base != null) return base;
        if (model instanceof SichuanRules) return view.worldPolicy().allowCustomRules() ? null : "sichuan.mchjong.rules.locked";
        if (model instanceof HongKongRules) return null;
        return view.worldPolicy().allowCustomRules() ? null : "rules.mchjong.custom_locked";
    }

    private String optionReason(int option) {
        if (model instanceof RiichiRules r && option >= 0 && r.preset().adjustable(RiichiRuleOption.values()[option]))
            return baseEditReason();
        return customReason();
    }

    private String countReason(int count, RiichiRules r) {
        String base = baseEditReason();
        if (base != null) return base;
        if (count == r.players()) return null;
        if (view.lobby() == null || view.lobby().stage() != RoomSeating.Stage.GATHERING) return "rules.mchjong.count_stage_locked";
        if (count == 3 && view.members().size() == 4 && !view.members().get(3).name().isEmpty()) return "rules.mchjong.count_occupied";
        return null;
    }

    private String presetReason(RiichiPreset p, RiichiRules r) {
        String cr = countReason(p.players(), r);
        if (cr != null) return cr;
        if (view.worldPolicy().forcedPreset() != null && view.worldPolicy().forcedPreset() != p) return "rules.mchjong.forced_preset";
        return canSupplyRules(proposal(r, p)) ? null : "rules.mchjong.insufficient_reds";
    }

    private boolean canCustomize(int option) { return optionReason(option) == null; }

    private void openHelp(String title, String description, String manualTarget) {
        var topic = RuleHelp.page(manualTarget);
        String body = description != null && !description.isEmpty() ? description
            : topic == null ? "" : topic.description(false);
        Runnable back = () -> ui.screen.archive(null);
        final TableHelpPage[] holder = new TableHelpPage[1];
        holder[0] = new TableHelpPage(title, body, topic, back,
            target -> ui.screen.archive(new ManualPage(() -> ui.screen.archive(holder[0]), target)));
        ui.screen.archive(holder[0]);
    }

    private boolean canSupplyReds(boolean sanma, RedFives reds) {
        int mask = view.lobby() != null ? view.lobby().redOptions() : TableView.Lobby.ALL_RED_OPTIONS;
        return (mask & 1 << ((sanma ? 3 : 0) + reds.ordinal())) != 0;
    }

    private boolean canSupplyRules(RiichiRules rules) {
        return rules.preset() == RiichiPreset.WASHIZU || canSupplyReds(rules.sanma(), rules.redFives());
    }

    private RiichiRules suppliable(RiichiRules rules) {
        if (canSupplyRules(rules)) return rules;
        var preset = rules.preset();
        for (var reds : new RedFives[]{preset.defaultRedFives(), RedFives.THREE, RedFives.FOUR, RedFives.NONE}) {
            if (preset.allows(reds) && canSupplyReds(rules.sanma(), reds)) {
                return rules.with(RiichiRuleOption.RED_FIVES, reds.ordinal());
            }
        }
        return rules;
    }

    private RiichiRules proposal(RiichiRules current, RiichiPreset preset) {
        return preset == current.preset() ? current : suppliable(current.withPreset(preset));
    }

    static String policyError(LegacyWorldSettings.Policy policy, TableRules rules) {
        if (rules instanceof RiichiRules riichi) {
            if (policy.forcedPreset() != null && policy.forcedPreset() != riichi.preset()) return "forced_preset";
            if (!policy.gamePolicy().permitsRules(riichi)) return "custom_locked";
        }
        if (!policy.allowCustomRules()) {
            if (rules instanceof SichuanRules) return "custom_locked";
            if (rules instanceof TaiwanGameState.Rules taiwan && Arrays.stream(TaiwanPreset.values())
                    .noneMatch(p -> TaiwanGameState.Rules.of(p.rules()).equals(taiwan))) return "custom_locked";
        }
        return null;
    }

    private void apply() {
        pending = true;
        int window = ui.screen.inventorySlots.windowId;
        if (draft.selection() != null && !draft.selection().isDefault())
            AwardNetwork.submit(window, view.incarnation(), baseline, draft);
        else TableNetwork.choose(window, view.incarnation(), TableNetwork.Kind.RULES, baseline, draft.preset(), draft.values());
    }

    private void set(int index, int value) {
        if (!canCustomize(index)) return;
        var values = new ArrayList<>(draft.values());
        values.set(index, value);
        var next = new MatchRules(draft.variant(), draft.preset(), values, draft.selection());
        rejected = false;
        try {
            model = next.restore();
            draft = next;
            invalid.remove(index);
            if (model instanceof RiichiRules r) {
                invalid.removeIf(i -> !RiichiRuleOption.values()[i].visible(r));
                fields.keySet().removeIf(i -> !RiichiRuleOption.values()[i].visible(r));
            }
        } catch (IllegalArgumentException e) {
            invalid.add(index);
        }
    }

    void draw() {
        if (awards != null) {
            awards.draw();
            return;
        }
        if (templates != null) {
            templates.draw();
            return;
        }
        int w = ui.screen.width, h = ui.screen.height;
        visible.clear();
        var shownCategories = activeCategoryKeys();
        if (!shownCategories.isEmpty()) category = Math.clamp(category, 0, shownCategories.size() - 1);
        var rows = rows();
        int span = Math.min(464, w - 40);
        int height = Math.min(Math.min(300, h - 16), 94 + Math.max(shownCategories.size() * 22, rows.size() * 24 + 14));
        int left = (w - span) / 2, top = (h - height) / 2, content = top + 36;
        int rail = shownCategories.isEmpty() ? 0 : Math.clamp(span / 4, 76, 104);
        x = left + (rail == 0 ? 0 : rail + 8);
        width = left + span - x;
        int footer = top + height - 32, paging = footer - 26;
        int perPage = Math.max(1, (paging - content - 14) / 24);
        pages = Math.max(1, Math.ceilDiv(rows.size(), perPage));
        page = Math.min(page, pages - 1);
        panel(left - 12, top, span + 24, height);
        String title = format(switch (view.variant()) {
            case "sichuan", "hong_kong", "taiwan" -> view.variant() + ".mchjong.rules.title";
            default -> "rules.mchjong.title";
        });
        if (ui.font.getStringWidth(title) * 2 <= span) ui.large(title, left, top + 10, IVORY);
        else ui.text(title, left, top + 14, span, IVORY);
        for (int i = 0; i < shownCategories.size(); i++) {
            int index = i;
            ui.control(left, content + 22 * i, rail, 20, format(shownCategories.get(i)), i == category ? Style.SELECTED : Style.DOWN,
                () -> { category = index; page = 0; });
        }
        if (model == null) {
            String key = view.variant().equals("mcr") ? "rules.mchjong.mcr_summary" : "zung_jung.mchjong.rules_summary";
            ui.font.drawSplitString(format(key).replace("\\n", "\n"), left, content, span, MUTED);
            if ("mcr".equals(view.variant())) {
                String mTitle = format("variant.mchjong.mcr");
                String mDesc = RuleHelp.pageDescription("manual.mchjong.entry.mcr_tiles.tiles");
                ui.control(left + span - 20, paging, 20, 20, "?", Style.TILE,
                    () -> openHelp(mTitle, mDesc, "manual.mchjong.entry.mcr_tiles.tiles"));
                if (ui.over(left + span - 20, paging, 20, 20))
                    ui.hint(format("rules.mchjong.explanation", mTitle) + "\n" + mDesc);
            }
            ui.control(left, footer, span, 20, format("gui.done"), Style.TILE, close);
            return;
        }
        for (int i = 0; i < perPage && page * perPage + i < rows.size(); i++)
            rows.get(page * perPage + i).accept(content + i * 24);
        if (pages > 1) {
            ui.arrow(x, paging, 30, Icon.LEFT, page > 0 ? () -> page-- : null);
            if (ui.over(x, paging, 30, 20)) ui.hint(format("rules.mchjong.previous"));
            centered((page + 1) + " / " + pages, x + width / 2, paging + 5, width - 68, IVORY);
            ui.arrow(x + width - 30, paging, 30, Icon.RIGHT, page + 1 < pages ? () -> page++ : null);
            if (ui.over(x + width - 30, paging, 30, 20)) ui.hint(format("rules.mchjong.next"));
        }
        String lock = policyError(view.worldPolicy(), model);
        if (lock == null && model instanceof RiichiRules r && !canSupplyRules(r)) lock = "insufficient_reds";
        if (lock == null && !AwardPanel.available(draft.selection())) lock = "yaku_set.unavailable";
        String baseReason = baseEditReason();
        String status = rejected ? format("rules.mchjong.rejected")
            : baseReason != null ? format(baseReason)
            : !invalid.isEmpty() ? format("rules.mchjong.invalid")
            : lock != null ? format("rules.mchjong." + lock) : null;
        if (status != null) ui.text(status, x, paging - 12, width, GOLD);
        int half = (span - 6) / 2;
        boolean changed = view.lobby() != null && !draft.equals(view.matchRules());
        if (view.lobby() == null) {
            ui.control(left, footer, span, 20, format("gui.back"), Style.TILE, close);
        } else if (stale() || rejected)
            ui.control(left, footer, half, 20, format("rules.mchjong.reload"), Style.PRIMARY, this::reload);
        else ui.control(left, footer, half, 20, format("rules.mchjong.apply"), Style.PRIMARY,
            editable() && lock == null && changed && invalid.isEmpty() ? this::apply : null);
        if (view.lobby() != null) {
            String cancelKey = pending || rejected || baseReason != null ? "gui.back" : "gui.cancel";
            ui.control(left + half + 6, footer, half, 20, format(cancelKey), Style.TILE, close);
        }
    }

    private List<IntConsumer> rows() {
        var rows = new ArrayList<IntConsumer>();
        switch (model) {
            case RiichiRules r -> {
                var active = activeCategory();
                if (active == Category.BASIC) {
                    rows.add(y -> players(r, y));
                    rows.add(y -> riichiPresets(r, y, r.players()));
                }
                if (active == Category.SCORING) rows.add(this::awardRow);
                for (var option : RiichiRuleOption.values()) {
                    if (Category.of(option) == active && option.visible(r)) rows.add(y -> riichiOption(r, option, y));
                }
                if (active == Category.BASIC) rows.add(y -> {
                    var target = suppliable(r.preset().config());
                    String reason = baseEditReason();
                    if (reason == null && !canSupplyRules(target)) reason = "rules.mchjong.insufficient_reds";
                    ui.control(x, y, width, 20, format("rules.mchjong.restore_defaults"), Style.TILE,
                        reason == null ? () -> reset(MatchRules.of(draft.variant(), target)) : null);
                    if (reason != null && ui.over(x, y, width, 20)) ui.hint(format(reason));
                });
            }
            case SichuanRules _ -> {
                if (category == 0) rows.add(y -> {
                    String reason = customReason();
                    var choices = new ArrayList<Choice>();
                    for (var preset : SichuanPreset.values()) choices.add(new Choice(format(preset.translationKey()),
                        reason == null ? () -> { if (preset != sichuan) reset(MatchRules.of(draft.variant(), preset.config())); } : null,
                        preset == sichuan, reason == null ? null : format(reason)));
                    picker(y, format("rules.mchjong.preset", summary(draft)), choices);
                });
                for (var o : SichuanRuleOption.values()) {
                    if (o.group().ordinal() != category) continue;
                    rows.add(y -> option(y, o.ordinal(), format(o.translationKey()), format(o.descriptionKey()),
                        RuleHelp.target(o), o.toggle(), o.min(), o.max(), 1));
                }
                if (category == 0) rows.add(y -> {
                    String reason = customReason();
                    ui.control(x, y, width, 20, format("rules.mchjong.restore_defaults"), Style.TILE, reason == null && sichuan != null
                        ? () -> reset(MatchRules.of(draft.variant(), sichuan.config())) : null);
                    if (reason != null && ui.over(x, y, width, 20)) ui.hint(format(reason));
                });
            }
            case TaiwanGameState.Rules t -> taiwan(rows, t);
            case HongKongRules _ -> rows.add(y -> {
                toggle(y, 0, format("hong_kong.mchjong.rules.flowers"), width);
                String reason = optionReason(0);
                if (reason != null && ui.over(x, y, width, 20)) ui.hint(format(reason));
            });
            case null, default -> { }
        }
        if (category == 0 && model != null) rows.add(y -> ui.control(x, y, width, 20, format("rules.mchjong.templates"),
            Style.TILE, !invalid.isEmpty() || pending ? null : this::openTemplates));
        return rows;
    }

    private void awardRow(int y) {
        ui.control(x, y, width, 20, AwardPanel.label(draft.selection()), Style.TILE, pending || !invalid.isEmpty()
            ? null : () -> {
                awards = new AwardPanel(ui, draft.selection(), model instanceof RiichiRules r && !r.sanma(),
                    () -> canCustomize(-1), selected -> {
                        if (selected != null && canCustomize(-1)) reset(draft.withSelection(selected));
                        awards = null;
                        ui.screen.clearTargets();
                    });
                ui.screen.clearTargets();
            });
    }

    private void openTemplates() {
        templates = new RuleTemplatesPanel(ui, draft, this::templateError, loaded -> {
            if (loaded != null) {
                reset(loaded);
                page = 0;
            }
            templates = null;
        });
    }

    private String templateError(MatchRules rules) {
        if (rules == null) return format("rules.mchjong.templates.invalid");
        // Sichuan rules have no preset that a locked room still allows.
        String reason = rules.variant() == MahjongVariant.SICHUAN ? customReason() : baseEditReason();
        if (reason != null) return format(reason);
        if (!AwardPanel.available(rules.selection())) return format("rules.mchjong.yaku_set.unavailable");
        String lock = policyError(view.worldPolicy(), rules.restore());
        if (lock != null) return format("rules.mchjong." + lock);
        if (rules.restore() instanceof RiichiRules r && !canSupplyRules(r))
            return format("rules.mchjong.insufficient_reds");
        if (rules.variant() == MahjongVariant.RIICHI) {
            int count = RiichiPreset.values()[rules.preset()].players();
            if (count != view.members().size()) {
                if (view.lobby() == null || view.lobby().stage() != RoomSeating.Stage.GATHERING) return format("rules.mchjong.count_stage_locked");
                if (count == 3 && !view.members().get(3).name().isEmpty()) return format("rules.mchjong.count_occupied");
            }
        }
        return null;
    }

    private void players(RiichiRules r, int y) {
        int caption = width / 3, cell = (width - caption - 4) / 2;
        ui.text(format("rules.mchjong.players"), x, y + 6, caption - 4, IVORY);
        for (int i = 0; i < 2; i++) {
            int count = 4 - i, left = x + caption + i * (cell + 4);
            String reason = countReason(count, r);
            var forced = view.worldPolicy().forcedPreset();
            if (reason == null && forced != null && forced.players() != count) reason = "rules.mchjong.forced_preset";
            RiichiRules matching = null;
            boolean anySuppliable = false;
            if (reason == null && count != r.players()) {
                for (var p : RiichiPreset.values()) {
                    if (p.players() != count) continue;
                    var candidate = proposal(r, p);
                    if (canSupplyRules(candidate)) {
                        anySuppliable = true;
                        if (p.presetKey().equals(r.preset().presetKey())) matching = candidate;
                    }
                }
                if (!anySuppliable) reason = "rules.mchjong.insufficient_reds";
            }
            final var chosen = matching;
            ui.control(left, y, cell, 20, format("ui.mchjong.players." + count), r.players() == count ? Style.SELECTED : Style.DOWN,
                reason != null ? null : () -> {
                    if (r.players() == count) return;
                    if (forced != null) {
                        reset(MatchRules.of(draft.variant(), proposal(r, forced)));
                        return;
                    }
                    if (chosen != null) {
                        reset(MatchRules.of(draft.variant(), chosen));
                        return;
                    }
                    ui.openMenu(x, y, width, 20, riichiChoices(r, count));
                });
            if (reason != null && ui.over(left, y, cell, 20)) ui.hint(format(reason));
        }
    }

    private List<Choice> riichiChoices(RiichiRules r, int count) {
        var choices = new ArrayList<Choice>();
        for (var p : RiichiPreset.values()) {
            if (p.players() != count) continue;
            var next = proposal(r, p);
            String reason = presetReason(p, r);
            choices.add(new Choice(format(p.presetKey()), reason == null ? () -> {
                if (p != r.preset()) reset(MatchRules.of(draft.variant(), next));
            } : null, p == r.preset(), reason == null ? null : format(reason)));
        }
        return choices;
    }

    private void riichiPresets(RiichiRules r, int y, int count) {
        boolean forced = view.worldPolicy().forcedPreset() != null;
        picker(y, format("rules.mchjong.preset", custom(format(r.preset().presetKey()), r.custom())), riichiChoices(r, count));
        if (ui.over(x, y, width, 20)) ui.hint(format(forced ? "rules.mchjong.forced_preset" : "rules.mchjong.preset_help"));
    }

    private void riichiOption(RiichiRules r, RiichiRuleOption o, int y) {
        Object[] args = o.floatingPlayers() < 0 ? new Object[]{o.placementRank()} : new Object[]{o.floatingPlayers(), o.placementRank()};
        String label = format(o.translationKey(), args), description = format(o.descriptionKey(), args);
        String manualTarget = RuleHelp.target(o);
        boolean red = o == RiichiRuleOption.RED_FIVES;
        if (!red && o.choices().isEmpty()) {
            option(y, o.ordinal(), label, description, manualTarget, o.toggle(), o.min(), o.max(), o.step());
            return;
        }
        help(y, label, description, manualTarget);
        int count = red ? RedFives.values().length : o.choices().size();
        int title = Math.min(92, (width - 24) / 4);
        int cell = (width - 24 - title - 4 * (count - 1)) / count;
        ui.text(label, x, y + 6, title - 4, IVORY);
        String baseLock = optionReason(o.ordinal());
        for (int i = 0; i < count; i++) {
            int value = red ? i : o.choices().get(i);
            int left = x + title + i * (cell + 4);
            String name = format(red ? RedFives.values()[i].translationKey() : o.translationKey() + "." + value);
            String reason = baseLock;
            if (reason == null && red && r.preset() != RiichiPreset.WASHIZU && !canSupplyReds(r.sanma(), RedFives.values()[i])) {
                reason = "rules.mchjong.insufficient_reds";
            }
            ui.control(left, y, cell, 20, name, r.get(o) == value ? Style.SELECTED : Style.DOWN,
                reason == null ? () -> set(o.ordinal(), value) : null);
            if (ui.over(left, y, cell, 20)) {
                if (reason != null) ui.hint(format(reason));
                else if (red) {
                    var reds = RedFives.values()[i];
                    ui.hint(format("rules.mchjong.red_composition", r.sanma() ? 0 : reds.count(0), reds.count(1), reds.count(2)));
                } else {
                    ui.hint(format("settings.mchjong.toggle", label, name));
                }
            }
        }
    }

    private void taiwan(List<IntConsumer> rows, TaiwanGameState.Rules t) {
        if (category == 0) {
            rows.add(y -> {
                String reason = baseEditReason();
                var choices = new ArrayList<Choice>();
                for (var p : TaiwanPreset.values()) choices.add(new Choice(taiwanName(p), reason == null ? () -> {
                    if (draft.preset() != p.ordinal()) reset(MatchRules.of(draft.variant(), p.rules()));
                } : null, draft.preset() == p.ordinal(), reason == null ? null : format(reason)));
                picker(y, format("rules.mchjong.preset", summary(draft)), choices);
            });
            rows.add(y -> {
                String reason = optionReason(0);
                var choices = new ArrayList<Choice>();
                for (var reserve : TaiwanRules.Reserve.values())
                    choices.add(new Choice(reserveName(reserve), reason == null ? () -> set(0, reserve.ordinal()) : null,
                        reserve == t.reserve(), reason == null ? null : format(reason)));
                picker(y, reserveName(t.reserve()), choices, width - 24);
                String target = "manual.mchjong.entry.taiwan_tiles.reserve";
                help(y, reserveName(t.reserve()), RuleHelp.pageDescription(target), target);
            });
            rows.add(y -> {
                String reason = baseEditReason();
                ui.control(x, y, width - 24, 20, format("rules.mchjong.restore_defaults"), Style.TILE,
                    reason == null ? () -> reset(MatchRules.of(draft.variant(), TaiwanPreset.values()[draft.preset()].rules())) : null);
                if (reason != null && ui.over(x, y, width - 24, 20)) ui.hint(format(reason));
                String target = "manual.mchjong.entry.taiwan_payments.presets";
                help(y, format("rules.mchjong.choose_preset"), RuleHelp.pageDescription(target), target);
            });
        } else {
            rows.add(this::awardRow);
            for (int i = 0; i < PAYMENTS.length; i++) {
                int index = i + 1;
                String key = "taiwan.mchjong.payment." + PAYMENTS[i];
                String target = i < 2 ? "manual.mchjong.entry.taiwan_payments.amount" : "manual.mchjong.entry.taiwan_payments.dealer";
                rows.add(y -> option(y, index, format(key), format(key + ".description"), target, false,
                    index == 2 ? 1 : 0, index <= 2 ? 1_000_000 : 1000, 1));
            }
        }
    }

    private static String reserveName(TaiwanRules.Reserve reserve) {
        return format("taiwan.mchjong.reserve." + reserve.name().toLowerCase(Locale.ROOT));
    }

    private void picker(int y, String label, List<Choice> choices) {
        picker(y, label, choices, width);
    }

    private void picker(int y, String label, List<Choice> choices, int pickerWidth) {
        if (!choices.isEmpty()) ui.dropdown(x, y, pickerWidth, 20, label, choices);
        else ui.control(x, y, pickerWidth, 20, label, Style.DISABLED, null);
    }

    private void help(int y, String title, String description, String manualTarget) {
        ui.control(x + width - 20, y, 20, 20, "?", Style.TILE, () -> openHelp(title, description, manualTarget));
        if (ui.over(x + width - 20, y, 20, 20)) ui.hint(format("rules.mchjong.explanation", title) + "\n" + description);
    }

    private void option(int y, int index, String label, String description, String manualTarget, boolean toggle, int min, int max, int step) {
        help(y, label, description, manualTarget);
        int span = width - 24;
        String reason = optionReason(index);
        if (toggle) {
            toggle(y, index, label, span);
            if (ui.over(x, y, span, 20)) ui.hint(reason != null ? format(reason) : description);
        } else {
            int size = span / 2;
            ui.text(label, x, y + 6, span - size - 4, IVORY);
            var field = fields.get(index);
            if (field == null || field.width != size) {
                String value = field == null ? draft.values().get(index).toString() : field.getText();
                field = ui.number(value, size, 8, min < 0);
                fields.put(index, field);
            }
            boolean enabled = reason == null;
            if (enabled) visible.add(index);
            else field.setFocused(false);
            field.setEnabled(enabled);
            ui.field(field, x + span - size, y, !invalid.contains(index));
            if (ui.over(x + span - size, y, size, 20))
                ui.hint(reason != null ? format(reason) : format("rules.mchjong.range", label, min, max, step));
        }
    }

    private void toggle(int y, int index, String label, int span) {
        boolean enabled = draft.values().get(index) != 0;
        ui.control(x, y, span, 20, format("settings.mchjong.toggle", label, format(enabled ? "rules.mchjong.yes" : "rules.mchjong.no")),
            enabled ? Style.SELECTED : Style.DOWN, canCustomize(index) ? () -> set(index, enabled ? 0 : 1) : null);
    }

    void scroll(int delta) {
        if (awards != null) {
            awards.scroll(delta);
            return;
        }
        if (templates != null) {
            templates.scroll(delta);
            ui.screen.clearTargets();
            return;
        }
        if (pages > 1) {
            page = Math.clamp(page + delta, 0, pages - 1);
            ui.screen.clearTargets();
        }
    }

    void focus(int x, int y) {
        if (awards != null) return;
        if (templates != null) {
            templates.focus(x, y);
            return;
        }
        for (int index : visible) fields.get(index).mouseClicked(x, y, 0);
    }

    void keyTyped(char character, int key) {
        if (awards != null) {
            awards.keyTyped(key);
            return;
        }
        if (templates != null) {
            templates.keyTyped(character, key);
            return;
        }
        if (key == Keyboard.KEY_ESCAPE) {
            ui.dismiss();
            close.run();
            return;
        }
        if (!editable() || visible.isEmpty()) return;
        for (int index : visible) {
            var field = fields.get(index);
            if (!field.isFocused()) continue;
            if (key == Keyboard.KEY_TAB) {
                field.setFocused(false);
                fields.get(visible.get((visible.indexOf(index) + 1) % visible.size())).setFocused(true);
            } else if (field.textboxKeyTyped(character, key)) {
                set(index, integer(field));
                ui.screen.clearTargets();
            }
            return;
        }
        if (key == Keyboard.KEY_TAB) fields.get(visible.getFirst()).setFocused(true);
    }
}
