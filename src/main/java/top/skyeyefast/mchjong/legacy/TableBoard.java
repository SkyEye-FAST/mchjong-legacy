package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.legacy.ChineseTableModel.*;
import top.skyeyefast.mchjong.legacy.ChineseTableScene.Piece;

/** Adapts the recipient snapshot to the main mod's world and immersive scene inputs. */
final class TableBoard {
    final TableBoardState state;
    final List<Piece> pieces;

    static int side(int seat, int viewer, int players) {
        return SeatTiles.side(seat, viewer, players);
    }

    TableBoard(TableView view, List<FreePlayView.HandTile> ordered, boolean console) {
        if (view.freePlay() != null) {
            var free = view.freePlay();
            var profile = VariantDefinitions.freePlayProfile(free.profileId()).orElseThrow();
            state = FreePlayTableScene.boardState(free, profile, ordered);
            pieces = FreePlayTableScene.build(free, profile, ordered, console);
        } else if (view.riichi() != null) {
            var v = view.riichi();
            state = new TableBoardState(v.viewerSeat(), v.rules().players(), v.dealer(), v.round(), v.honba(),
                v.riichiSticks(), v.turn(), v.remaining(), v.seats().stream().map(TableBoardState::seat).toList(),
                v.focus() == null ? null : new TableBoardState.Focus(v.focus().tile()), false, false,
                v.openHands() && !v.exhaustiveDraw());
            pieces = RiichiTableScene.build(v, console).stream().map(p -> new Piece(p.tile(), p.seat(),
                p.area() == RiichiTableScene.Area.NORTH ? ChineseTableScene.Area.FLOWER
                    : ChineseTableScene.Area.valueOf(p.area().name()),
                p.index(), p.position(), p.yaw(), p.flat(), p.back(), TileDimensions.SMALL)).toList();
        } else {
            var game = view.game();
            var variant = MahjongVariant.valueOf(view.variant().toUpperCase(Locale.ROOT));
            var seats = game.seats().stream().map(s -> new TableBoardState.Seat(s.points(), s.hand(), s.drawn(),
                s.melds(), s.river().stream().map(id -> new TableBoardState.Discard(id, false, false, false)).toList(),
                s.extras(), s.exposed(), variant)).toList();
            state = new TableBoardState(view.viewer(), seats.size(), game.dealer(), game.handNumber() - 1, -1, 0,
                game.turn(), game.remaining(), seats, game.focus() < 0 ? null : new TableBoardState.Focus(game.focus()),
                false, false, game.openHands());
            var handling = new Handling(game.phase(), List.of(), game.handling(), List.of(), 0, 0);
            var model = new ChineseTableModel(state, TileDimensions.of(variant), wall(game, view.variant()), handling,
                new LooseTiles(game.handNumber() * 71L, false), true, true);
            pieces = ChineseTableScene.build(model, console);
        }
    }

    private static Wall wall(TableView.Game game, String variant) {
        int size = game.wall().size();
        var slots = new ArrayList<WallSlot>(size);
        for (int slot = 0; slot < size; slot++) {
            slots.add(switch (variant) {
                case "mcr" -> {
                    int stack = McrWallLayout.stackOfSlot(slot);
                    yield new WallSlot(McrWallLayout.seat(stack), McrWallLayout.column(stack), McrWallLayout.STACKS_PER_SIDE,
                        McrWallLayout.layer(slot) == McrWallLayout.Layer.UPPER);
                }
                case "sichuan" -> {
                    boolean eastWest = game.eastWestLongWall();
                    int side = SichuanWallLayout.seat(slot, eastWest);
                    yield new WallSlot(side, (slot - SichuanWallLayout.slot(side, 0, 0, eastWest)) / 2,
                        SichuanWallLayout.stacks(side, eastWest), slot % 2 == 0);
                }
                case "taiwan" -> new WallSlot(TaiwanWallLayout.side(size, slot), TaiwanWallLayout.stack(size, slot),
                    TaiwanWallLayout.stacks(size), TaiwanWallLayout.layer(slot) == TaiwanWallLayout.Layer.UPPER);
                case "hong_kong" -> new WallSlot(HongKongWallLayout.side(size, slot), HongKongWallLayout.column(size, slot),
                    size / 8, HongKongWallLayout.layer(slot) == HongKongWallLayout.Layer.UPPER);
                case "zung_jung" -> new WallSlot(ZungJungWallLayout.side(slot), ZungJungWallLayout.column(slot),
                    size / 8, ZungJungWallLayout.layer(slot) == ZungJungWallLayout.Layer.UPPER);
                default -> throw new IllegalArgumentException(variant);
            });
        }
        return new Wall(game.wall(), slots);
    }
}
