package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import top.skyeyefast.mchjong.engine.*;

/** Translates only the tiles visible to the seated viewer. Free play permits arbitrary groups. */
final class FreePlayCalculator {
    private FreePlayCalculator() {}

    static Object rules(FreePlayProfile profile, int tileSet) {
        var rules = profile.tileSets().get(tileSet).rules();
        if (rules instanceof TaiwanGameState.Rules saved) return saved.restore();
        if (rules != null) return rules;
        return profile.variant() == MahjongVariant.MCR ? HandCalculator.FixedRules.MCR : HandCalculator.FixedRules.ZUNG_JUNG;
    }

    static CalculatorInput load(FreePlayView view) {
        var profile = VariantDefinitions.freePlayProfile(view.profileId()).orElseThrow();
        var variant = profile.variant();
        var rules = rules(profile, view.tileSet());
        var setup = HandCalculators.get(variant).orElseThrow().setup(rules);
        int viewer = view.viewerSeat();
        var seat = view.seats().get(viewer);
        var facts = new HashMap<String, String>();
        facts.put("seat_wind", wind(view, viewer));
        facts.put("round_wind", CalculatorDraft.WINDS.get(view.markers().roundWind()));
        if (variant == MahjongVariant.RIICHI) {
            facts.put("honba", Integer.toString(view.markers().repeatCount()));
            facts.put("deposits", Integer.toString(view.centreSticks()));
        }
        if (variant == MahjongVariant.TAIWAN)
            facts.put("continuation", Integer.toString(view.markers().repeatCount()));

        var melds = new ArrayList<Meld>();
        for (var group : seat.melds()) {
            var meld = convert(view, group);
            if (meld == null || !setup.meldTypes().contains(meld.type())) return null;
            melds.add(meld);
        }
        if (3 * melds.size() > setup.handSize()) return null;

        var hand = new ArrayList<Integer>();
        var flowers = new ArrayList<Integer>();
        var norths = new ArrayList<Integer>();
        for (var bonus : seat.flowers()) {
            if (Tile.isFlower(bonus.tile())) flowers.add(bonus.tile());
            else norths.add(bonus.tile());
        }
        Integer winning = null;
        for (var tile : seat.hand()) {
            if (Tile.isFlower(tile.tile())) {
                if (variant != HongKongDefinition.HONG_KONG || tile != seat.hand().getLast()
                        || tile.sourceSeat() >= 0) return null;
                flowers.add(tile.tile());
                winning = tile.tile();
            } else hand.add(tile.tile());
        }
        int slots = hand.size() + 3 * melds.size();
        if (slots > setup.handSize()) {
            if (winning != null || slots > setup.handSize() + 1) return null;
            winning = hand.removeLast();
            int source = seat.hand().getLast().sourceSeat();
            if (source >= 0) {
                facts.put("method", "discard");
                facts.put("discarder", wind(view, source));
            }
        }

        var wall = view.wall().stream().filter(id -> id >= 0 && !Tile.isFlower(id)).toList();
        List<Integer> dora = wall.size() <= setup.maxDoraIndicators() ? wall : List.of();
        var visible = new HashSet<>(wall);
        for (int i = 0; i < view.seatCount(); i++) {
            var other = view.seats().get(i);
            for (var discard : other.river()) visible.add(discard.tile());
            if (i == viewer) continue;
            if (other.revealed()) for (var tile : other.hand()) visible.add(tile.tile());
            for (var meld : other.melds()) for (var tile : meld.tiles()) visible.add(tile.tile());
            for (var bonus : other.flowers()) visible.add(bonus.tile());
        }
        visible.removeAll(dora);
        visible.removeIf(tile -> tile < 0 || Tile.isFlower(tile));
        return new CalculatorInput(variant, rules, hand, melds, winning, dora, List.of(), flowers, norths, facts,
            visible.stream().sorted().toList());
    }

    private static String wind(FreePlayView view, int seat) {
        return CalculatorDraft.WINDS.get(Math.floorMod(seat - view.markers().dealer(), view.seatCount()));
    }

    private static Meld convert(FreePlayView view, FreePlayView.Meld group) {
        if (group.tiles().size() < 3) return null;
        var ids = new ArrayList<Integer>();
        int source = -1, called = Tile.ABSENT;
        boolean closed = false, added = false;
        for (var tile : group.tiles()) {
            if (tile.tile() < 0 || Tile.isFlower(tile.tile())) return null;
            ids.add(tile.tile());
            closed |= !tile.faceUp();
            if (source < 0 && tile.sourceSeat() >= 0) {
                source = tile.sourceSeat();
                called = tile.tile();
            } else if (tile.added()) added = true;
        }
        ids.sort(Tile.ORDER);
        int kind = Tile.kind(ids.getFirst());
        int owner = Math.floorMod(view.viewerSeat() - view.markers().dealer(), view.seatCount());
        int previous = Math.floorMod(owner - 1, view.seatCount());
        int supplier = source < 0 ? previous : Math.floorMod(source - view.markers().dealer(), view.seatCount());
        Meld.Type type;
        if (Tile.kind(ids.getLast()) != kind) {
            if (ids.size() != 3 || kind >= 27 || kind % 9 > 6 || supplier != previous
                    || Tile.kind(ids.get(1)) != kind + 1 || Tile.kind(ids.get(2)) != kind + 2) return null;
            type = Meld.Type.SEQUENCE;
        } else if (ids.size() == 3) type = Meld.Type.TRIPLET;
        else if (closed) return new Meld(Meld.Type.CONCEALED_QUAD, ids, owner, Tile.ABSENT);
        else type = added ? Meld.Type.ADDED_QUAD : Meld.Type.OPEN_QUAD;
        return new Meld(type, ids, supplier, called == Tile.ABSENT ? ids.getFirst() : called);
    }
}
