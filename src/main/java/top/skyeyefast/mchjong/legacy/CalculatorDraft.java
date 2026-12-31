package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import top.skyeyefast.mchjong.engine.CalculatorField;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.CalculatorSetup;
import top.skyeyefast.mchjong.engine.HandCalculator;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.HongKongDefinition;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiRules;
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

    HandCalculator calculator;
    private Object rules;
    CalculatorSetup setup;
    final List<Target> targets = new ArrayList<>();
    final List<Integer> faces = new ArrayList<>();
    final List<Integer> hand = new ArrayList<>();
    final List<MeldEntry> melds = new ArrayList<>();
    Integer winning;
    final List<Integer> dora = new ArrayList<>(), ura = new ArrayList<>();
    final List<Integer> norths = new ArrayList<>(), flowers = new ArrayList<>();
    final List<Integer> seen = new ArrayList<>();
    private final List<Integer> available = new ArrayList<>();
    private Map<String, String> importedFacts = Map.of();
    CalculatorSetup.Constrained situation;
    Target target = Target.HAND;

    CalculatorDraft(HandCalculator calculator, Object rules) {
        this.calculator = calculator;
        this.rules = rules;
        setup = calculator.setup(rules);
        rebuildCatalog();
        clear();
    }

    Object rules() { return rules; }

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
        faces.clear();
        for (int tile : setup.tiles()) {
            int face = Tile.isFlower(tile) ? tile : Tile.id(Tile.kind(tile), 0, Tile.red(tile));
            if (!faces.contains(face)) faces.add(face);
        }
    }

    private void rebuildAvailable() {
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
        int seats = draft.seats();
        int owner = Math.max(0, WINDS.indexOf(draft.setup.constrain(input.situation()).values().get("seat_wind")));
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
        draft.importedFacts = new HashMap<>(input.situation());
        draft.fit();
        draft.situation = draft.setup.constrain(input.situation(), draft.builtMelds());
        draft.rebuildAvailable();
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
        draft.fit();
        draft.situation = draft.setup.constrain(snap.situation(), draft.builtMelds());
        draft.rebuildAvailable();
        return draft;
    }

    Snapshot snapshot(Object matchRules, List<Long> points) {
        return new Snapshot(calculator.variant(), rules, matchRules, List.copyOf(hand), List.copyOf(melds), winning,
            List.copyOf(dora), List.copyOf(ura), List.copyOf(norths), List.copyOf(flowers),
            Map.copyOf(situation.values()), target, points == null ? null : List.copyOf(points));
    }

    void clear() {
        seen.clear();
        importedFacts = Map.of();
        winning = null;
        hand.clear();
        melds.clear();
        dora.clear();
        ura.clear();
        flowers.clear();
        norths.clear();
        target = Target.HAND;
        situation = setup.constrain(situation == null ? Map.of() : situation.values(), List.of());
        rebuildAvailable();
    }

    /** Switches variant or rules while retaining every tile and meld that still fits the new pool. */
    void switchTo(HandCalculator nextCalculator, Object nextRules, boolean variantChanged) {
        var prevSituation = situation == null ? Map.<String, String>of() : new HashMap<>(situation.values());
        this.calculator = nextCalculator;
        this.rules = nextRules;
        this.setup = nextCalculator.setup(nextRules);
        this.importedFacts = Map.of();
        if (variantChanged) seen.clear();
        rebuildCatalog();
        fit();
        situation = setup.constrain(prevSituation, builtMelds());
        rebuildAvailable();
    }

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
        if (target.meld != null && needed() < 3) target = Target.HAND;
        if (bonusFull(target)) target = Target.HAND;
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
        // Call chronology belongs to the imported hand, not the editable situation fields.
        var facts = new HashMap<>(importedFacts);
        facts.putAll(situation.values());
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
            if (tile < 0 && i > 0) tile = copy(next, !Tile.red(face), tiles);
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
                target = Target.HAND;
                situation = setup.constrain(situation.values(), builtMelds());
            }
        }
        if (target.meld != null && needed() < 3) target = Target.HAND;
        if (bonusFull(target)) target = Target.HAND;
        rebuildAvailable();
    }

    boolean setWinningKind(int kind) {
        var free = freeOfKind(kind);
        if (free.isEmpty()) return false;
        winning = free.getFirst();
        rebuildAvailable();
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
        rebuildAvailable();
        return true;
    }

    void removeWinning() {
        if (winning == null) return;
        winning = null;
        rebuildAvailable();
    }

    void removeMeld(int index) {
        if (index < 0 || index >= melds.size()) return;
        melds.remove(index);
        situation = setup.constrain(situation.values(), builtMelds());
        rebuildAvailable();
    }

    void remove(int tile) {
        for (var list : List.of(hand, flowers, norths, dora, ura)) {
            if (list.remove(Integer.valueOf(tile))) {
                if (list == flowers && Objects.equals(winning, tile)) winning = null;
                if (list == dora) while (ura.size() > dora.size()) ura.removeLast();
                rebuildAvailable();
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
            rebuildAvailable();
            return true;
        }
        if (!melds.isEmpty()) {
            removeMeld(melds.size() - 1);
            return true;
        }
        return false;
    }

    private Map<String, String> withOption(String id, String option) {
        var probe = new HashMap<>(situation.values());
        probe.put(id, option);
        return probe;
    }

    static boolean seatChoiceField(String id) {
        return id.equals("discarder") || id.equals("flower_payer") || id.equals("responsible_seat");
    }

    List<String> choiceOptions(CalculatorField field) {
        String id = field.id();
        String own = situation.values().get("seat_wind");
        return !seatChoiceField(id) ? field.options() : field.options().stream()
            .filter(option -> !option.equals(own) && (id.equals("responsible_seat") || !option.equals("none"))).toList();
    }

    boolean isChoiceApplicable(CalculatorField field, String option) {
        return !setup.constrain(withOption(field.id(), option), builtMelds()).inapplicable().contains(field.id());
    }

    int effectiveMax(CalculatorField field) {
        if (situation.inapplicable().contains(field.id())) return field.max();
        String raw = setup.constrain(withOption(field.id(), Integer.toString(field.max())), builtMelds()).values().get(field.id());
        try {
            return (int) Math.clamp(Long.parseLong(raw), field.min(), field.max());
        } catch (NumberFormatException ignored) {
            return field.max();
        }
    }

    boolean setChoice(CalculatorField field, String value) {
        var values = new HashMap<>(situation.values());
        values.put(field.id(), value);
        situation = setup.constrain(values, builtMelds());
        return true;
    }

    boolean stepCount(CalculatorField field, int delta) {
        String id = field.id();
        if (situation.inapplicable().contains(id)) return false;
        int max = effectiveMax(field);
        int current;
        try { current = (int) Math.clamp(Long.parseLong(situation.values().get(id)), field.min(), max); }
        catch (NumberFormatException ignored) { current = field.min(); }
        int next = (int) Math.clamp((long) current + delta, field.min(), max);
        if (next == current) return false;
        var values = new HashMap<>(situation.values());
        values.put(id, Integer.toString(next));
        situation = setup.constrain(values, builtMelds());
        return true;
    }

    void change(CalculatorField field, int direction) {
        if (field.type() == CalculatorField.Type.COUNT) {
            stepCount(field, direction);
            return;
        }
        var values = new HashMap<>(situation.values());
        String current = values.get(field.id());
        switch (field.type()) {
            case TOGGLE -> values.put(field.id(), Boolean.toString(!Boolean.parseBoolean(current)));
            case CHOICE -> {
                var options = choiceOptions(field);
                for (int i = 1; i < options.size(); i++) {
                    String value = options.get(Math.floorMod(options.indexOf(current) + direction * i, options.size()));
                    values.put(field.id(), value);
                    if (value.equals(setup.constrain(values, builtMelds()).values().get(field.id()))) break;
                    values.put(field.id(), current);
                }
            }
            default -> {}
        }
        situation = setup.constrain(values, builtMelds());
    }
}
