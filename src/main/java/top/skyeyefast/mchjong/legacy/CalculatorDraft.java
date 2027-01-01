package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import top.skyeyefast.mchjong.engine.CalculatorField;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.CalculatorSetup;
import top.skyeyefast.mchjong.engine.HandCalculator;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.HongKongDefinition;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.TaiwanGameState;
import top.skyeyefast.mchjong.engine.TaiwanRules;
import top.skyeyefast.mchjong.engine.Tile;

/** Keeps physical copies distinct across the hand, winning tile, melds, seen tiles, and bonus groups. */
final class CalculatorDraft {
    static final List<String> WINDS = List.of("east", "south", "west", "north");

    enum Target {
        HAND("hand", null, 1), SEQUENCE("sequence", Meld.Type.SEQUENCE, 3), TRIPLET("triplet", Meld.Type.TRIPLET, 3),
        OPEN("open_kong", Meld.Type.OPEN_QUAD, 4), CLOSED("concealed_kong", Meld.Type.CONCEALED_QUAD, 4),
        DORA("dora", null, 1), URA("ura", null, 1), NORTH("north", null, 1);

        final String key;
        final Meld.Type meld;
        final int tiles;

        Target(String key, Meld.Type meld, int tiles) {
            this.key = key;
            this.meld = meld;
            this.tiles = tiles;
        }
    }

    /** Preserves relative supplier (-1 for left player) so changing seat wind keeps meld orientation. */
    record MeldEntry(Meld.Type type, List<Integer> tiles, int called, int supplier) {
        MeldEntry { tiles = List.copyOf(tiles); }
    }

    record Snapshot(MahjongVariant variant, Object rules, Object matchRules, List<Integer> hand, List<MeldEntry> melds,
                    Integer winning, List<Integer> dora, List<Integer> ura, List<Integer> norths, List<Integer> flowers,
                    Map<String, String> situation, Target target, List<Long> points) {}

    /** The presets of every calculator, whose rules may have no equality other than identity. */
    private static final Map<HandCalculator, List<HandCalculator.Preset>> PRESETS = HandCalculators.all().stream()
        .collect(Collectors.toUnmodifiableMap(Function.identity(), HandCalculator::presets));

    HandCalculator calculator;
    private Object rules;
    CalculatorSetup setup;
    final List<Target> targets = new ArrayList<>();
    /** One face per kind: a suit with its red five last, the honors, then the flowers. Gaps are {@link Tile#ABSENT}. */
    final List<List<Integer>> palette = new ArrayList<>();
    final List<Integer> hand = new ArrayList<>();
    final List<MeldEntry> melds = new ArrayList<>();
    Integer winning;
    final List<Integer> dora = new ArrayList<>(), ura = new ArrayList<>();
    final List<Integer> norths = new ArrayList<>(), flowers = new ArrayList<>();
    final List<Integer> seen = new ArrayList<>();
    private final List<Integer> available = new ArrayList<>();
    /** The circumstances as entered or imported, kept even while the current ones make some of them inapplicable. */
    private final Map<String, String> facts = new HashMap<>();
    /** {@link #facts} as they apply to the current rules and melds. */
    CalculatorSetup.Constrained situation;
    Target target = Target.HAND;

    /** Rules equal to a preset become that preset, so they can be told apart by identity from then on. */
    CalculatorDraft(HandCalculator calculator, Object rules) {
        this.calculator = calculator;
        this.rules = presets(calculator).stream().map(HandCalculator.Preset::rules)
            .filter(preset -> comparable(preset).equals(comparable(rules))).findFirst().orElse(rules);
        setup = calculator.setup(this.rules);
        rebuildCatalog();
        changed();
    }

    /** Taiwanese rules only compare by value as their {@link TaiwanGameState.Rules} snapshot. */
    private static Object comparable(Object rules) {
        return rules instanceof TaiwanRules taiwan ? TaiwanGameState.Rules.of(taiwan) : rules;
    }

    Object rules() { return rules; }

    static List<HandCalculator.Preset> presets(HandCalculator calculator) { return PRESETS.get(calculator); }
    List<HandCalculator.Preset> presets() { return presets(calculator); }

    private void rebuildCatalog() {
        targets.clear();
        for (var option : Target.values()) {
            if (switch (option) {
                case HAND -> true;
                case NORTH -> setup.maxNorths() > 0;
                case DORA -> setup.maxDoraIndicators() > 0;
                case URA -> setup.maxUraIndicators() > 0;
                default -> setup.meldTypes().contains(option.meld);
            }) targets.add(option);
        }
        palette.clear();
        var faces = new HashSet<Integer>();
        for (int tile : setup.tiles()) if (!Tile.isFlower(tile)) faces.add(Tile.id(Tile.kind(tile), 0, Tile.red(tile)));
        for (int first = 0; first < 34; first += 9) {
            var row = new ArrayList<Integer>(10);
            for (int kind = first; kind < Math.min(first + 9, 34); kind++) row.add(Tile.id(kind, 0, false));
            if (first < 27) row.add(Tile.id(first + 4, 0, true));
            row.replaceAll(face -> faces.contains(face) ? face : Tile.ABSENT);
            if (row.stream().anyMatch(face -> face != Tile.ABSENT)) palette.add(row);
        }
        if (setup.flowersAsTiles()) palette.add(setup.tiles().stream().filter(Tile::isFlower).sorted().toList());
    }

    boolean hasRed() { return setup.tiles().stream().anyMatch(Tile::red); }

    /** Brings what is derived from the tiles, melds and circumstances up to date. */
    private void changed() {
        situation = setup.constrain(facts);
        situation = setup.constrain(facts, builtMelds());
        if (target.meld != null && needed() < 3 || bonusFull(target)) target = Target.HAND;
        available.clear();
        available.addAll(setup.tiles());
        available.removeAll(seen);
        for (var group : melds) available.removeAll(group.tiles());
        available.removeAll(hand);
        if (winning != null) available.remove(winning);
        available.removeAll(dora);
        available.removeAll(ura);
        available.removeAll(flowers);
        available.removeAll(norths);
    }

    static CalculatorDraft fromInput(CalculatorInput input) {
        var draft = new CalculatorDraft(HandCalculators.get(input.variant()).orElseThrow(), input.rules());
        draft.hand.addAll(input.concealed());
        draft.winning = input.winningTile();
        draft.facts.putAll(input.situation());
        draft.changed();
        int seats = draft.seats(), owner = draft.owner();
        for (var meld : input.melds()) {
            int supplier = 0;
            if (!meld.closed()) {
                int rel = Math.floorMod(meld.fromSeat() - owner, seats);
                supplier = rel == 0 || rel == seats - 1 ? -1 : rel;
            }
            draft.melds.add(new MeldEntry(meld.type(), meld.tiles(), meld.closed() ? Tile.ABSENT : meld.calledTile(), supplier));
        }
        draft.dora.addAll(input.doraIndicators());
        draft.ura.addAll(input.uraIndicators());
        draft.flowers.addAll(input.flowers());
        draft.norths.addAll(input.norths());
        draft.seen.addAll(input.seen());
        draft.fit();
        return draft;
    }

    static CalculatorDraft fromSnapshot(Snapshot snap) {
        var draft = new CalculatorDraft(HandCalculators.get(snap.variant()).orElseThrow(), snap.rules());
        draft.hand.addAll(snap.hand());
        draft.melds.addAll(snap.melds());
        draft.winning = snap.winning();
        draft.dora.addAll(snap.dora());
        draft.ura.addAll(snap.ura());
        draft.norths.addAll(snap.norths());
        draft.flowers.addAll(snap.flowers());
        draft.target = snap.target() == null ? Target.HAND : snap.target();
        draft.facts.putAll(snap.situation());
        draft.fit();
        return draft;
    }

    Snapshot snapshot(Object matchRules, List<Long> points) {
        return new Snapshot(calculator.variant(), rules, matchRules, List.copyOf(hand), List.copyOf(melds), winning,
            List.copyOf(dora), List.copyOf(ura), List.copyOf(norths), List.copyOf(flowers),
            Map.copyOf(facts), target, points == null ? null : List.copyOf(points));
    }

    /** Takes every tile back; the circumstances stay. */
    void clear() {
        seen.clear();
        winning = null;
        hand.clear();
        melds.clear();
        dora.clear();
        ura.clear();
        flowers.clear();
        norths.clear();
        target = Target.HAND;
        changed();
    }

    /** Switches variant or rules while retaining every tile and meld that still fits the new pool. */
    void switchTo(HandCalculator nextCalculator, Object nextRules, boolean variantChanged) {
        this.calculator = nextCalculator;
        this.rules = nextRules;
        this.setup = nextCalculator.setup(nextRules);
        if (variantChanged) seen.clear();
        rebuildCatalog();
        fit();
    }

    /** Drops what the current rules cannot hold, such as red fives without red fives or sequences in Sichuan mahjong. */
    private void fit() {
        var pool = new HashSet<>(setup.tiles());
        hand.removeIf(tile -> !pool.contains(tile) || Tile.isFlower(tile));
        melds.removeIf(meld -> !setup.meldTypes().contains(meld.type()) || !pool.containsAll(meld.tiles()));
        dora.removeIf(tile -> !pool.contains(tile));
        ura.removeIf(tile -> !pool.contains(tile));
        norths.removeIf(tile -> !pool.contains(tile));
        if (!setup.flowersAsTiles()) flowers.clear();
        flowers.removeIf(tile -> !pool.contains(tile));
        boolean hongKongFlowerWin = calculator.variant() == HongKongDefinition.HONG_KONG
            && winning != null && Tile.isFlower(winning) && flowers.contains(winning);
        if (winning != null && (!pool.contains(winning) || Tile.isFlower(winning) && !hongKongFlowerWin)) winning = null;
        seen.removeIf(tile -> !pool.contains(tile) || Tile.isFlower(tile));
        while (dora.size() > setup.maxDoraIndicators()) dora.removeLast();
        while (ura.size() > Math.min(setup.maxUraIndicators(), dora.size())) ura.removeLast();
        while (norths.size() > setup.maxNorths()) norths.removeLast();
        while (melds.size() * 3 > setup.handSize()) melds.removeLast();
        while (handCount() > setup.handSize()) hand.removeLast();
        if (!targets.contains(target)) target = Target.HAND;
        changed();
    }

    int seats() { return rules instanceof RiichiRules r ? r.players() : 4; }
    int owner() { return Math.max(0, WINDS.indexOf(situation.values().get("seat_wind"))); }
    int handCount() { return hand.size() + 3 * melds.size(); }
    int needed() { return setup.handSize() - handCount(); }

    boolean bonusFull(Target value) {
        return switch (value) {
            case DORA -> dora.size() >= setup.maxDoraIndicators();
            case URA -> ura.size() >= Math.min(setup.maxUraIndicators(), dora.size());
            case NORTH -> norths.size() >= setup.maxNorths();
            default -> false;
        };
    }

    List<Meld> builtMelds() {
        int seats = seats(), owner = owner(), left = (owner + seats - 1) % seats;
        var out = new ArrayList<Meld>(melds.size());
        for (var meld : melds) {
            if (meld.type() == Meld.Type.CONCEALED_QUAD) {
                out.add(new Meld(meld.type(), meld.tiles(), owner, Tile.ABSENT));
            } else {
                int from = meld.supplier() <= 0 || meld.supplier() >= seats ? left : (owner + meld.supplier()) % seats;
                out.add(new Meld(meld.type(), meld.tiles(), from, meld.called()));
            }
        }
        return out;
    }

    CalculatorInput input() {
        return new CalculatorInput(calculator.variant(), rules, hand, builtMelds(), winning,
            dora, ura, flowers, norths, facts, seen);
    }

    List<Integer> freeOfKind(int kind) {
        return available.stream()
            .filter(tile -> !Tile.isFlower(tile) && Tile.kind(tile) == kind)
            .sorted(Comparator.comparing(Tile::red))
            .toList();
    }

    private int copy(int kind, boolean red, List<Integer> taken) {
        for (int tile : available) {
            if (!Tile.isFlower(tile) && Tile.kind(tile) == kind && Tile.red(tile) == red && !taken.contains(tile)) return tile;
        }
        return Tile.ABSENT;
    }

    List<Integer> selection(int face) {
        if (Tile.isFlower(face)) return setup.flowersAsTiles() && available.contains(face) ? List.of(face) : List.of();
        int kind = Tile.kind(face);
        if (switch (target) {
            case HAND -> false;
            case DORA -> dora.size() >= setup.maxDoraIndicators();
            case URA -> ura.size() >= Math.min(dora.size(), setup.maxUraIndicators());
            case NORTH -> kind != Tile.NORTH || norths.size() >= setup.maxNorths();
            case SEQUENCE -> needed() < 3 || kind >= 27 || kind % 9 > 6;
            default -> needed() < 3;
        }) return List.of();
        int count = target.meld == null ? 1 : target.tiles;
        var tiles = new ArrayList<Integer>(count);
        for (int i = 0; i < count; i++) {
            int next = target == Target.SEQUENCE ? kind + i : kind;
            int tile = copy(next, i == 0 && Tile.red(face), tiles);
            if (tile < 0 && i > 0) tile = copy(next, true, tiles);
            if (tile < 0) return List.of();
            tiles.add(tile);
        }
        return tiles;
    }

    void add(List<Integer> tiles) {
        if (tiles.isEmpty()) return;
        int first = tiles.getFirst();
        if (Tile.isFlower(first)) {
            flowers.add(first);
            flowers.sort(null);
        } else switch (target) {
            case HAND -> {
                if (needed() > 0) hand.add(first);
                else winning = first;
            }
            case DORA -> dora.add(first);
            case URA -> ura.add(first);
            case NORTH -> norths.add(first);
            default -> {
                var type = target.meld;
                int called = type == Meld.Type.CONCEALED_QUAD ? Tile.ABSENT : first;
                int supplier = type == Meld.Type.CONCEALED_QUAD ? 0 : -1;
                melds.add(new MeldEntry(type, tiles, called, supplier));
                // Each meld button adds one meld, then returns input focus to the hand.
                target = Target.HAND;
            }
        }
        changed();
    }

    boolean setWinningKind(int kind) {
        var free = freeOfKind(kind);
        if (free.isEmpty()) return false;
        winning = free.getFirst();
        changed();
        return true;
    }

    boolean discard(int tile) {
        if (winning != null && winning == tile) {
            winning = null;
        } else if (hand.remove(Integer.valueOf(tile))) {
            if (winning != null && !Tile.isFlower(winning)) hand.add(winning);
            winning = null;
        } else return false;
        seen.add(tile);
        changed();
        return true;
    }

    void removeWinning() {
        if (winning == null) return;
        winning = null;
        changed();
    }

    void removeMeld(int index) {
        if (index < 0 || index >= melds.size()) return;
        melds.remove(index);
        changed();
    }

    void remove(int tile) {
        for (var list : List.of(hand, flowers, norths, dora, ura)) {
            if (list.remove(Integer.valueOf(tile))) {
                if (list == flowers && Objects.equals(winning, tile)) winning = null;
                if (list == dora) while (ura.size() > dora.size()) ura.removeLast();
                changed();
                return;
            }
        }
    }

    boolean backspace() {
        if (winning != null) {
            removeWinning();
            return true;
        }
        if (!hand.isEmpty()) {
            hand.removeLast();
            changed();
            return true;
        }
        if (!melds.isEmpty()) {
            removeMeld(melds.size() - 1);
            return true;
        }
        return false;
    }

    private CalculatorSetup.Constrained with(CalculatorField field, String value) {
        var probe = new HashMap<>(facts);
        probe.put(field.id(), value);
        return setup.constrain(probe, builtMelds());
    }

    static boolean seatChoiceField(String id) {
        return id.equals("discarder") || id.equals("flower_payer") || id.equals("responsible_seat");
    }

    /** A seat chosen as discarder, flower payer or liable player is never the winner's own. */
    List<String> choiceOptions(CalculatorField field) {
        String id = field.id(), own = situation.values().get("seat_wind");
        return !seatChoiceField(id) ? field.options() : field.options().stream()
            .filter(option -> !option.equals(own) && (id.equals("responsible_seat") || !option.equals("none"))).toList();
    }

    /** Whether choosing {@code option} would keep the field applicable. */
    boolean isChoiceApplicable(CalculatorField field, String option) {
        return !with(field, option).inapplicable().contains(field.id());
    }

    boolean applicable(CalculatorField field) { return !situation.inapplicable().contains(field.id()); }
    String value(CalculatorField field) { return situation.values().get(field.id()); }

    private static int count(String value, int min, int max) {
        try { return (int) Math.clamp(Long.parseLong(value), min, max); }
        catch (NumberFormatException invalid) { return min; }
    }

    /** The highest count the other circumstances allow, such as the kongs in the hand. */
    int effectiveMax(CalculatorField field) {
        return !applicable(field) ? field.max()
            : count(with(field, Integer.toString(field.max())).values().get(field.id()), field.min(), field.max());
    }

    int count(CalculatorField field, int max) { return count(value(field), field.min(), max); }

    void set(CalculatorField field, String value) {
        facts.put(field.id(), value);
        changed();
    }

    boolean step(CalculatorField field, int delta) {
        if (!applicable(field)) return false;
        int max = effectiveMax(field), current = count(field, max);
        int next = (int) Math.clamp((long) current + delta, field.min(), max);
        if (next == current) return false;
        set(field, Integer.toString(next));
        return true;
    }

    void toggle(CalculatorField field) { set(field, Boolean.toString(!Boolean.parseBoolean(value(field)))); }
}
