package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import top.skyeyefast.mchjong.engine.FreePlayView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.legacy.RiichiAudioEvents.Cue;

/** Compare only public, client-visible transitions. A new viewer doesn't hear the table's history. */
final class TableAudioEvents {
    private TableAudioEvents() {}

    static List<Cue> between(TableView before, TableView after) {
        if (before == null || after.lobby() != null || !before.variant().equals(after.variant())) return List.of();
        // startMatch renews the incarnation and can reseat the viewer in the same table window.
        boolean opening = before.lobby() != null;
        if (!opening && (before.viewer() != after.viewer() || !before.incarnation().equals(after.incarnation())))
            return List.of();
        if (after.riichi() != null) {
            if (opening) return RiichiAudioEvents.opening(after.riichi());
            if (before.riichi() == null) return List.of();
            if (after.standings() && !before.standings()) return List.of(new Cue("match_end", "match_end", 0, -1));
            return RiichiAudioEvents.between(before.riichi(), after.riichi());
        }
        if (after.freePlay() != null) {
            String sound = opening ? "table_mechanical" : freePlay(before.freePlay(), after.freePlay());
            return sound == null ? List.of() : List.of(effect(sound));
        }
        var prior = before.scored();
        var next = after.scored();
        if (next == null) return List.of();
        if (opening || prior != null && prior.handNumber() != next.handNumber())
            return List.of(effect("table_mechanical"), new Cue("dice", null, 4, -1), new Cue("tile_call", null, 10, -1));
        if (prior == null || prior.seats().size() != next.seats().size()) return List.of();
        var cues = new ArrayList<Cue>();
        for (int seat = 0; seat < next.seats().size(); seat++)
            tiles(cues, seat, prior.seats().get(seat), next.seats().get(seat));
        for (int i = prior.winners().size(); i < next.winners().size(); i++) {
            int seat = next.winners().get(i);
            String voice = next.selfDraws().contains(seat) ? "tsumo" : "ron";
            cues.add(new Cue(i == prior.winners().size() ? voice : null, voice, 0, seat));
        }
        if (!before.settlement() && after.settlement()) {
            if (next.exhaustiveDraw() || next.winners().isEmpty()) cues.add(new Cue("draw_end", "draw_end", 0, -1));
            cues.add(effect("score_reveal"));
        }
        if (after.finished() && !before.finished()) cues.add(new Cue("match_end", "match_end", 0, -1));
        return List.copyOf(cues);
    }

    private static void tiles(List<Cue> cues, int seat, TableView.Seat old, TableView.Seat next) {
        if (next.river().size() > old.river().size()) cues.add(effect("tile_discard"));
        if (next.drawn() != Tile.ABSENT && (old.drawn() == Tile.ABSENT || next.hand().size() > old.hand().size()))
            cues.add(effect("tile_draw"));
        for (int i = 0; i < next.melds().size(); i++) {
            var type = next.melds().get(i).type();
            if (i < old.melds().size() && type == old.melds().get(i).type()) continue;
            var voice = switch (type) {
                case SEQUENCE -> "chi";
                case TRIPLET -> "pon";
                case OPEN_QUAD, CONCEALED_QUAD, ADDED_QUAD -> "kan";
            };
            cues.add(new Cue(voice.equals("kan") ? "tile_kong" : "tile_call", voice, 0, seat));
        }
        if (next.extras().size() > old.extras().size()) cues.add(effect("tile_call"));
    }

    private static Cue effect(String name) { return new Cue(name, null, 0, -1); }

    private static String freePlay(FreePlayView prior, FreePlayView next) {
        if (prior == null || prior.seatCount() != next.seatCount()) return null;
        if (next.dealWaitTicks() > 0 && prior.dealWaitTicks() == 0) return "table_mechanical";
        if (!next.canUndo()) return null;
        if ((prior.diceHeld() && !next.diceHeld() || !prior.dice().equals(next.dice()))
            && !next.dice().isEmpty() && next.dice().getFirst() > 0) return "dice";
        boolean melded = false, kong = false;
        int handGain = 0;
        for (int seat = 0; seat < next.seatCount(); seat++) {
            var old = prior.seats().get(seat);
            var current = next.seats().get(seat);
            if (current.river().size() > old.river().size()) return "tile_discard";
            handGain += Math.max(0, current.handCount() - old.handCount());
            if (current.flowers().size() > old.flowers().size()) melded = true;
            for (int i = 0; i < current.melds().size(); i++) {
                int size = current.melds().get(i).tiles().size();
                if (i < old.melds().size() && old.melds().get(i).tiles().size() >= size) continue;
                if (size >= 4) kong = true;
                else melded = true;
            }
        }
        if (kong) return "tile_kong";
        if (melded || handGain >= 4) return "tile_call";
        return handGain > 0 ? "tile_draw" : null;
    }
}
