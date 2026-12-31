package top.skyeyefast.mchjong.legacy.compat;

import java.util.function.Function;
import mcjty.theoneprobe.api.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import top.skyeyefast.mchjong.legacy.TableEntity;

public final class ProbeProvider implements Function<ITheOneProbe, Void>, IProbeInfoProvider {
    @Override public Void apply(ITheOneProbe api) {
        api.registerProvider(this);
        return null;
    }

    @Override public String getID() { return "mchjong:table"; }

    @Override
    public void addProbeInfo(ProbeMode mode, IProbeInfo info, EntityPlayer player, World world,
                             IBlockState state, IProbeHitData hit) {
        if (!(world.getTileEntity(hit.getPos()) instanceof TableEntity table)) return;
        var session = table.session();
        if (session == null) {
            info.text(IProbeInfo.STARTLOC + "legacy.mchjong.empty" + IProbeInfo.ENDLOC);
            if (table.canEquip() && !table.equipmentReady())
                info.text(IProbeInfo.STARTLOC + "legacy.mchjong.missing_equipment" + IProbeInfo.ENDLOC);
            return;
        }
        info.text(IProbeInfo.STARTLOC + "variant.mchjong." + session.variant().key() + IProbeInfo.ENDLOC);
        info.text(IProbeInfo.STARTLOC + "legacy.mchjong.seats" + IProbeInfo.ENDLOC
            + " " + Integer.bitCount(session.seated()) + "/" + session.capacity());
        if (session.host() < 0 && table.canEquip() && !table.equipmentReady())
            info.text(IProbeInfo.STARTLOC + "legacy.mchjong.missing_equipment" + IProbeInfo.ENDLOC);
    }
}
