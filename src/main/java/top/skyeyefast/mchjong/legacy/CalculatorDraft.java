package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import top.skyeyefast.mchjong.engine.CalculatorField;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.CalculatorSetup;
import top.skyeyefast.mchjong.engine.HandCalculator;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.Tile;

/** Keeps physical copies distinct across the hand, melds and bonus tiles. */
final class CalculatorDraft {
    static final List<String> WINDS = List.of("east", "south", "west", "north");
    enum Target {
        HAND("hand", null), SEQUENCE("sequence", Meld.Type.SEQUENCE), TRIPLET("triplet", Meld.Type.TRIPLET),
        OPEN("open_kong", Meld.Type.OPEN_QUAD), CLOSED("concealed_kong", Meld.Type.CONCEALED_QUAD),
        DORA("dora", null), URA("ura", null), NORTH("north", null);

        final String key;
        final Meld.Type meld;

        Target(String key, Meld.Type meld) {
            this.key = key;
            this.meld = meld;
        }
    }

    final HandCalculator calculator;
    private final Object rules;
    private Integer winningFlower;
    final CalculatorSetup setup;
    final List<Target> targets = new ArrayList<>();
    final List<Integer> faces = new ArrayList<>();
    final List<Integer> hand = new ArrayList<>();
    final List<Meld> melds = new ArrayList<>();
    final List<Integer> dora = new ArrayList<>(), ura = new ArrayList<>();
    final List<Integer> norths = new ArrayList<>(), flowers = new ArrayList<>();
    private final List<Integer> available = new ArrayList<>();
    private List<Integer> seen = List.of();
    private Map<String, String> importedFacts = Map.of();
    CalculatorSetup.Constrained situation;
    Target target = Target.HAND;

    CalculatorDraft(HandCalculator calculator, Object rules) {
        this.calculator = calculator;
        this.rules = rules;
        setup = calculator.setup(rules);
        for (var option : Target.values()) {
            if (switch (option) {
                case HAND -> true;
                case NORTH -> setup.maxNorths() > 0;
                case DORA -> setup.maxDoraIndicators() > 0;
                case URA -> setup.maxUraIndicators() > 0;
                default -> setup.meldTypes().contains(option.meld);
            }) targets.add(option);
        }
        for (int tile : setup.tiles()) {
            int face = Tile.isFlower(tile) ? tile : Tile.id(Tile.kind(tile), 0, Tile.red(tile));
            if (!faces.contains(face)) faces.add(face);
        }
        clear();
    }

    static CalculatorDraft fromInput(CalculatorInput input) {
        var draft = new CalculatorDraft(HandCalculators.get(input.variant()).orElseThrow(), input.rules());
        draft.hand.addAll(input.concealed());
        if (input.winningTile() != null) {
            if (Tile.isFlower(input.winningTile())) draft.winningFlower = input.winningTile();
            else draft.hand.add(input.winningTile());
        }
        draft.melds.addAll(input.melds());
        draft.dora.addAll(input.doraIndicators());
        draft.ura.addAll(input.uraIndicators());
        draft.flowers.addAll(input.flowers());
        draft.norths.addAll(input.norths());
        draft.seen = input.seen();
        draft.importedFacts = input.situation();
        draft.available.removeAll(draft.seen);
        for (var group : draft.melds) draft.available.removeAll(group.tiles());
        for (var tiles : List.of(draft.hand, draft.dora, draft.ura, draft.flowers, draft.norths))
            draft.available.removeAll(tiles);
        draft.situation = draft.setup.constrain(input.situation(), draft.melds);
        return draft;
    }

    void clear() {
        seen = List.of();
        importedFacts = Map.of();
        winningFlower = null;
        hand.clear();
        melds.clear();
        dora.clear();
        ura.clear();
        flowers.clear();
        norths.clear();
        available.clear();
        available.addAll(setup.tiles());
        target = Target.HAND;
        situation = setup.constrain(situation == null ? Map.of() : situation.values(), melds);
    }

    int needed() { return setup.handSize() - hand.size() - 3 * melds.size(); }

    CalculatorInput input() {
        int size = Math.min(hand.size(), setup.handSize() - 3 * melds.size());
        Integer win = needed() < 0 ? hand.getLast() : winningFlower;
        // Call chronology belongs to the imported hand, not the editable situation fields.
        var facts = new HashMap<>(importedFacts);
        facts.putAll(situation.values());
        return new CalculatorInput(calculator.variant(), rules, hand.subList(0, size), melds, win,
            dora, ura, flowers, norths, facts, seen);
    }

    private Meld meld(Meld.Type type, List<Integer> tiles) {
        int owner = WINDS.indexOf(situation.values().get("seat_wind"));
        int seats = rules instanceof RiichiRules riichi ? riichi.players() : 4;
        return type == Meld.Type.CONCEALED_QUAD ? new Meld(type, tiles, owner, Tile.ABSENT)
            : new Meld(type, tiles, (owner + seats - 1) % seats, tiles.getFirst());
    }

    private int copy(int kind, boolean red, List<Integer> taken) {
        for (int tile : available) {
            if (!Tile.isFlower(tile) && Tile.kind(tile) == kind && Tile.red(tile) == red && !taken.contains(tile)) return tile;
        }
        return Tile.ABSENT;
    }

    List<Integer> selection(int face) {
        if (Tile.isFlower(face)) return target == Target.HAND && available.contains(face) ? List.of(face) : List.of();
        int kind = Tile.kind(face);
        if (switch (target) {
            case HAND -> needed() < 0;
            case DORA -> dora.size() >= setup.maxDoraIndicators();
            case URA -> ura.size() >= Math.min(dora.size(), setup.maxUraIndicators());
            case NORTH -> kind != Tile.NORTH || norths.size() >= setup.maxNorths();
            case SEQUENCE -> needed() < 2 || kind >= 27 || kind % 9 > 6;
            default -> needed() < 2;
        }) return List.of();
        int count = target.meld == null ? 1 : target == Target.SEQUENCE || target == Target.TRIPLET ? 3 : 4;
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
        available.removeAll(tiles);
        int first = tiles.getFirst();
        switch (target) {
            case HAND -> (Tile.isFlower(first) ? flowers : hand).add(first);
            case DORA -> dora.add(first);
            case URA -> ura.add(first);
            case NORTH -> norths.add(first);
            default -> {
                melds.add(meld(target.meld, tiles));
                situation = setup.constrain(situation.values(), melds);
            }
        }
    }

    void remove(int tile) {
        for (int i = 0; i < melds.size(); i++) {
            var group = melds.get(i);
            if (group.tiles().contains(tile)) {
                melds.remove(i);
                available.addAll(group.tiles());
                situation = setup.constrain(situation.values(), melds);
                return;
            }
        }
        for (var list : List.of(hand, flowers, norths, dora, ura)) {
            if (list.remove(Integer.valueOf(tile))) {
                if (winningFlower != null && tile == winningFlower) winningFlower = null;
                available.add(tile);
                if (ura.size() > dora.size()) available.add(ura.removeLast());
                return;
            }
        }
    }

    void change(CalculatorField field, int direction) {
        var values = new HashMap<>(situation.values());
        String current = values.get(field.id());
        switch (field.type()) {
            case TOGGLE -> values.put(field.id(), Boolean.toString(!Boolean.parseBoolean(current)));
            case COUNT -> values.put(field.id(), Integer.toString(Integer.parseInt(current) + direction));
            case CHOICE -> {
                // Skip choices that the current winning method or seat would immediately undo.
                var options = field.options();
                for (int i = 1; i < options.size(); i++) {
                    String value = options.get(Math.floorMod(options.indexOf(current) + direction * i, options.size()));
                    values.put(field.id(), value);
                    if (value.equals(setup.constrain(values, melds).values().get(field.id()))) break;
                    values.put(field.id(), current);
                }
            }
        }
        situation = setup.constrain(values, melds);
        if (field.id().equals("seat_wind")) melds.replaceAll(group -> meld(group.type(), group.tiles()));
    }
}
