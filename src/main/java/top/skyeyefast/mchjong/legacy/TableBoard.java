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
        int relative = Math.floorMod(seat - Math.max(viewer, 0), players);
        return players == 3 && relative == 2 ? 3 : relative;
    }

    TableBoard(TableView view, List<FreePlayView.HandTile> ordered, boolean console) {
        this(view, ordered, console, null);
    }

    TableBoard(TableView view, List<FreePlayView.HandTile> ordered, boolean console, List<Integer> customHand) {
        this(view.freePlay(), ordered, view.riichi(), view.scored(), view.variant(), view.viewer(), console, customHand);
    }

    // The server must never build a world scene from a participant's view.
    static TableBoard spectator(TableSession room, SpectatorHandVisibility visibility, boolean console) {
        if (room == null || room.lobby()) return null;
        if (room instanceof FreePlaySession free) {
            var view = free.view(null);
            return view == null ? null : new TableBoard(view.table(), null, null, null, null, -1, console, null);
        }
        if (room instanceof RiichiSession riichi) {
            var view = riichi.spectatorView(visibility);
            return view == null ? null : new TableBoard(null, null, view, null, null, -1, console, null);
        }
        return new TableBoard(null, null, null, TableView.spectatorGame(room), room.variant().key(), -1, console, null);
    }

    private TableBoard(FreePlayView free, List<FreePlayView.HandTile> ordered, RiichiView v, TableView.Game game,
                       String variantKey, int viewer, boolean console, List<Integer> customHand) {
        if (free != null) {
            var profile = VariantDefinitions.freePlayProfile(free.profileId()).orElseThrow();
            state = FreePlayTableScene.boardState(free, profile, ordered);
            pieces = FreePlayTableScene.build(free, profile, ordered, console);
        } else if (v != null) {
            boolean settled = v.phase() == RiichiView.Phase.HAND_END || v.phase() == RiichiView.Phase.MATCH_END;
            state = new TableBoardState(v.viewerSeat(), v.rules().players(), v.dealer(), v.round(), v.honba(),
                v.riichiSticks(), v.turn(), v.remaining(), v.seats().stream().map(TableBoardState::seat).toList(),
                v.focus() == null ? null : new TableBoardState.Focus(v.focus().tile()), false, false,
                v.openHands() && !v.exhaustiveDraw(), TableBoardState.currentDepositSeats(v.seats(), v.riichiSticks(), settled), 0);
            pieces = RiichiTableScene.build(v, console).stream().map(p -> new Piece(p.tile(), p.seat(),
                p.area() == RiichiTableScene.Area.NORTH ? ChineseTableScene.Area.FLOWER
                    : ChineseTableScene.Area.valueOf(p.area().name()),
                p.index(), p.position(), p.yaw(), p.flat(), p.back(), TileDimensions.SMALL)).toList();
        } else {
            var variant = MahjongVariant.valueOf(variantKey.toUpperCase(Locale.ROOT));
            var seats = new ArrayList<TableBoardState.Seat>(game.seats().size());
            for (int i = 0; i < game.seats().size(); i++) {
                var s = game.seats().get(i);
                var hand = i == viewer && customHand != null && !customHand.isEmpty() ? customHand : s.hand();
                seats.add(new TableBoardState.Seat(s.points(), hand, s.drawn(),
                    s.melds(), s.river().stream().map(id -> new TableBoardState.Discard(id, false, false, false)).toList(),
                    s.extras(), s.exposed(), variant));
            }
            state = new TableBoardState(viewer, seats.size(), game.dealer(), game.handNumber() - 1, -1, 0,
                game.turn(), game.remaining(), seats, game.focus() < 0 ? null : new TableBoardState.Focus(game.focus()),
                false, false, game.openHands());
            var handling = new Handling(game.phase(), List.of(), game.handling(), List.of(), 0, 0);
            var model = new ChineseTableModel(state, TileDimensions.of(variant), wall(game, variantKey), handling,
                new LooseTiles(game.handNumber() * 71L, false), true, true);
            pieces = ChineseTableScene.build(model, console);
        }
    }

    static Wall wall(TableView.Game game, String variant) {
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
