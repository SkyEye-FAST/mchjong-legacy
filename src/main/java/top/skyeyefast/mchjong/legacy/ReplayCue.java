package top.skyeyefast.mchjong.legacy;

import java.util.Locale;
import top.skyeyefast.mchjong.engine.*;

/** Store translation keys, not rendered text, so the replay can follow language changes. */
record ReplayCue(int seat, String key) {
    private static final ReplayCue INITIAL = new ReplayCue(-1, "replay.mchjong.initial");
    private static String id(Enum<?> type) { return type.name().toLowerCase(Locale.ROOT); }

    static ReplayCue riichi(ReplayPlayback.Frame frame, String result) {
        if (frame.settled()) return new ReplayCue(-1, "result.mchjong." + result);
        var event = frame.event();
        if (event == null) return INITIAL;
        return new ReplayCue(event.seat(), switch (event.kind()) {
            case DRAW -> "replay.mchjong.draw";
            case DISCARD -> event.riichi() ? "action.mchjong.riichi" : "action.mchjong.discard";
            case NUKI -> "action.mchjong.nuki";
            case MELD -> "action.mchjong." + switch (event.meld().type()) {
                case SEQUENCE -> "chi";
                case TRIPLET -> "pon";
                case OPEN_QUAD -> "open_kan";
                case CONCEALED_QUAD -> "closed_kan";
                case ADDED_QUAD -> "added_kan";
            };
            case RIICHI -> "replay.mchjong.deposit";
            case DORA -> "ui.mchjong.result_indicators";
        });
    }

    static ReplayCue mcr(McrReplayHand.Event event) {
        if (event == null) return INITIAL;
        return new ReplayCue(event.seat(), "mcr.mchjong." + switch (event.kind()) {
            case FLOWER_REPLACEMENT -> "action.replace_flower";
            case RESPONSE -> "responded";
            case KONG -> "action.melded_kong";
            case WRONG_WIN -> "win_forbidden";
            case SETTLEMENT -> "results";
            default -> "action." + id(event.kind());
        });
    }

    static ReplayCue sichuan(SichuanReplayPlayback.Frame frame) {
        var event = frame.event();
        if (event == null) return INITIAL;
        if (event.kind() == SichuanReplayHand.Kind.SETTLEMENT) return new ReplayCue(-1, "sichuan.mchjong.results");
        return new ReplayCue(event.seat(), "sichuan.mchjong." + switch (event.kind()) {
            case VOID_SUIT, VOID_SUITS -> "action.void_suit";
            case RESPONSE -> "responded";
            case KONG -> "action.discard_kong";
            case PAYMENT -> "payment." + id(frame.state().ledger().get(event.ledgerId()).type());
            default -> "action." + id(event.kind());
        });
    }

    static ReplayCue taiwan(TaiwanReplayHand.Event event) {
        if (event.kind() == TaiwanReplayHand.Kind.INITIAL) return INITIAL;
        return new ReplayCue(event.seat(), "taiwan.mchjong." + switch (event.kind()) {
            case RESPONSE -> "responded";
            case REPLACEMENT, FLOWER -> "action.replace_flower";
            case READY -> "action.ready_discard";
            case ADDED_KONG, KONG_OFFER -> "action.added_kong";
            case ROBBING_KONG -> "pattern.robbing_kong";
            case FLOWER_WIN -> "flower_win";
            case SETTLEMENT -> "results";
            default -> "action." + id(event.kind());
        });
    }

    static ReplayCue hongKong(HongKongGameState.Move move, HongKongView before) {
        if (move == null) return INITIAL;
        var type = move.action().type();
        return new ReplayCue(move.seat(), switch (type) {
            case SHUFFLE, BUILD_WALL, PICK_UP_DICE, ROLL_DICE, TAKE_PACKET, DRAW, DISCARD, PASS -> "action.mchjong." + id(type);
            case WIN -> "hong_kong.mchjong.action." + (before.phase() == HongKongGame.Phase.TURN ? "self_drawn"
                : before.focus() != null && before.focus().claim() != HongKongGame.Claim.DISCARD ? "rob_kong" : "win");
            default -> "hong_kong.mchjong.action." + id(type);
        });
    }

    static ReplayCue zungJung(ZungJungGameState.Move move, ZungJungView before) {
        if (move == null) return INITIAL;
        var type = move.action().type();
        return new ReplayCue(move.seat(), switch (type) {
            case SHUFFLE, BUILD_WALL, PICK_UP_DICE, ROLL_DICE, TAKE_PACKET, DRAW, DISCARD, PASS -> "action.mchjong." + id(type);
            case WIN -> "zung_jung.mchjong.action." + (before.phase() == ZungJungGame.Phase.TURN ? "self_drawn" : "win");
            default -> "zung_jung.mchjong.action." + id(type);
        });
    }
}
