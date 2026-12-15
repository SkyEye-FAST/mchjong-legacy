package top.skyeyefast.mchjong.legacy;


import java.util.List;
import top.skyeyefast.mchjong.engine.*;

/** Presentation primitives copied from an already authorized live view or replay frame. */
@VariantApi
public record TableBoardState(int viewerSeat, int players, int dealer, int round, int honba, int riichiSticks,
                       int turn, int remaining, List<Seat> seats, Focus focus,
                       boolean markTedashi, boolean dimTsumogiri, boolean layHandsOpen,
                       int depositSeats, int freePlaySticks) {
    public TableBoardState(int viewerSeat, int players, int dealer, int round, int honba, int riichiSticks,
                           int turn, int remaining, List<Seat> seats, Focus focus,
                           boolean markTedashi, boolean dimTsumogiri, boolean layHandsOpen) {
        this(viewerSeat, players, dealer, round, honba, riichiSticks, turn, remaining, seats, focus,
            markTedashi, dimTsumogiri, layHandsOpen, 0, 0);
    }

    int tableDepositCount() { return Integer.bitCount(depositSeats) + freePlaySticks; }

    static int currentDepositSeats(List<RiichiView.Seat> seats, int total, boolean settled) {
        if (settled || total <= 0) return 0;
        int mask = 0, remaining = total;
        // A sideways declaration discard can still be won. Only the accepted declaration places a stick.
        for (int seat = 0; seat < seats.size() && remaining > 0; seat++) {
            if (!seats.get(seat).riichi()) continue;
            mask |= 1 << seat;
            remaining--;
        }
        return mask;
    }
    public record Discard(int tile, boolean called, boolean riichi, boolean tsumogiri) {}
    public record Focus(int tile) {}
    public record Seat(long points, List<Integer> hand, int drawn, List<Meld> melds,
                List<Discard> river, List<Integer> norths, boolean exposed, MahjongVariant variant,
                List<MeldLayout> customMelds, List<MeldLayout> boardMelds, int handSize) {
        public Seat(long points, List<Integer> hand, int drawn, List<Meld> melds,
                    List<Discard> river, List<Integer> norths, boolean exposed, MahjongVariant variant) {
            this(points, hand, drawn, melds, river, norths, exposed, variant, null, null, 0);
        }
        MeldLayout layout(Meld meld, int owner) { return MeldLayout.of(meld, owner, variant, exposed); }
        MeldLayout layout(Meld meld, int owner, int viewer, int players) {
            return MeldLayout.onBoard(meld, owner, viewer, players, variant, exposed);
        }
        /** Free play lays out its own groups of tiles; other variants leave {@code customMelds} null. */
        boolean customLayout() { return customMelds != null; }
        int concealedHandSize() {
            return handSize > 0 ? handSize : ClientVariantDefinitions.get(variant).concealedHandSize();
        }
        List<MeldLayout> meldLayouts(int owner) {
            return customMelds == null ? melds.stream().map(meld -> layout(meld, owner)).toList() : customMelds;
        }
        List<MeldLayout> meldLayouts(int owner, int viewer, int players) {
            if (boardMelds != null) return boardMelds;
            return customMelds == null ? melds.stream().map(meld -> layout(meld, owner, viewer, players)).toList() : customMelds;
        }
        public Seat {
            hand = List.copyOf(hand);
            melds = List.copyOf(melds);
            river = List.copyOf(river);
            norths = List.copyOf(norths);
            if (customMelds != null) customMelds = List.copyOf(customMelds);
            if (boardMelds != null) boardMelds = List.copyOf(boardMelds);
        }
    }
    public TableBoardState {
        seats = List.copyOf(seats);
        if (players < 3 || players > 4 || seats.size() != players) throw new IllegalArgumentException("Invalid table presentation");
        if (viewerSeat < -1 || viewerSeat >= players || dealer < 0 || dealer >= players) throw new IllegalArgumentException("Invalid table seat");
        if (depositSeats >>> players != 0 || freePlaySticks < 0 || depositSeats != 0 && freePlaySticks != 0)
            throw new IllegalArgumentException("Invalid physical deposits");
    }
    static Seat seat(RiichiView.Seat seat) {
        return new Seat(seat.points(), seat.hand(), seat.drawn(), seat.melds(), seat.river().stream()
            .map(d -> new Discard(d.tile(), d.called(), d.riichi(), d.tsumogiri())).toList(), seat.norths(), seat.exposed(), MahjongVariant.RIICHI);
    }
}
