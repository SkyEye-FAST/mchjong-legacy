package top.skyeyefast.mchjong.legacy;

import java.util.List;
import net.minecraft.client.resources.I18n;

/** Names of the members of a table, as shown in the lobby, the match, its settlement and replays. */
final class RoomMembers {
    private RoomMembers() {}

    /**
     * Companions are recorded under their entity name's translation key, including in replays, which do not mark
     * companions. Names with a client translation are translated; other names are shown as written.
     */
    static String name(String name) { return name != null && I18n.hasKey(name) ? I18n.format(name) : name; }

    static String names(List<String> names) { return String.join("  ", names.stream().map(RoomMembers::name).toList()); }
}
