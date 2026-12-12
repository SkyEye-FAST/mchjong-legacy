package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import top.skyeyefast.mchjong.engine.*;

/** Only sealed replay hands can supply the concealed tiles of every seat. */
record ReplayFrame(List<TableView.Seat> players) {
    static List<ReplayFrame> timeline(ReplayMatch match, int hand) {
        return switch (match.variant().key()) {
            case "riichi" -> ReplayPlayback.timeline(match, hand).frames().stream()
                .map(f -> new ReplayFrame(f.seats().stream().map(TableView::seat).toList()))
                .toList();
            case "mcr" -> McrReplayPlayback.timeline(match, hand).frames().stream()
                .map(f -> new ReplayFrame(f.view().seats().stream().map(TableView::seat).toList()))
                .toList();
            case "hong_kong" -> HongKongReplayPlayback.timeline(match, hand).stream()
                .map(f -> new ReplayFrame(f.view().seats().stream().map(TableView::seat).toList()))
                .toList();
            case "zung_jung" -> ZungJungReplayPlayback.timeline(match, hand).stream()
                .map(f -> new ReplayFrame(f.view().seats().stream().map(TableView::seat).toList()))
                .toList();
            case "sichuan" -> SichuanReplayPlayback.timeline(match, hand).frames().stream().map(f -> {
                var seats = new ArrayList<TableView.Seat>();
                for (var p : f.seats()) seats.add(TableView.seat(p, f.scores().get(seats.size())));
                return new ReplayFrame(seats);
            }).toList();
            case "taiwan" -> TaiwanReplayPlayback.timeline(match, hand).frames().stream().map(f -> {
                var seats = new ArrayList<TableView.Seat>();
                for (var p : f.state().players()) {
                    seats.add(new TableView.Seat(f.scores().get(seats.size()), p.hand(), p.melds(),
                        p.flowers().stream().map(FlowerTile::id).toList(), p.river()));
                }
                return new ReplayFrame(seats);
            }).toList();
            default -> throw new IllegalArgumentException("Unknown replay variant " + match.variant());
        };
    }
}
