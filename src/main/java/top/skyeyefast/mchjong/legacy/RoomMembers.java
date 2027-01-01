package top.skyeyefast.mchjong.legacy;

import java.util.List;
import net.minecraft.client.resources.I18n;

/** Names of the members of a table, as shown in the lobby, the match, its settlement and replays. */
final class RoomMembers {
    private RoomMembers() {}

    /**
     * Replays recorded by 0.2.1 and earlier name a maid by the translation key of her entity. Names with a client
     * translation are translated; other names are shown as written.
     */
    static String name(String name) { return name != null && I18n.hasKey(name) ? I18n.format(name) : name; }

    static String names(List<String> names) { return String.join("  ", names.stream().map(RoomMembers::name).toList()); }
}
