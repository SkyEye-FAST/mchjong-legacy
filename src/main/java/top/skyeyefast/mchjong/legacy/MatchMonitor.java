package top.skyeyefast.mchjong.legacy;

import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTUtil;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ITickable;
import net.minecraft.util.Mirror;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import top.skyeyefast.mchjong.engine.TableSignals;

@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class MatchMonitor extends Block {
    private static final PropertyDirection FACING = PropertyDirection.create("facing", EnumFacing.Plane.HORIZONTAL);
    private static final PropertyBool POWERED = PropertyBool.create("powered");
    // Above BLOCK: the block constructor reads it.
    private static final Material MONITOR_MATERIAL = new Material(net.minecraft.block.material.MapColor.ADOBE) {
        { setImmovableMobility(); }
    };
    static final MatchMonitor BLOCK = new MatchMonitor();
    static final ItemBlock ITEM = new MonitorItem();

    enum Signal {
        MATCH_IN_PROGRESS, TURN, DEALER, WIN, DRAWN_HAND, MATCH_END;
        boolean ignoresSeat() { return this == MATCH_IN_PROGRESS || this == DRAWN_HAND || this == MATCH_END; }
    }
    enum Seat { ALL, SOUTH, EAST, NORTH, WEST }
    enum ComparatorMode { WALL, SEATED }
    enum Status { BELOW, LINKED, MISSING, UNLINKED }

    private MatchMonitor() {
        super(MONITOR_MATERIAL);
        setRegistryName(MchjongLegacy.ID, "match_monitor");
        setTranslationKey("mchjong.match_monitor");
        setCreativeTab(MchjongLegacy.TAB);
        setHardness(2.5F);
        setHarvestLevel("pickaxe", 0);
        setSoundType(SoundType.METAL);
        setDefaultState(blockState.getBaseState().withProperty(FACING, EnumFacing.NORTH).withProperty(POWERED, false));
    }

    @SubscribeEvent public static void blocks(RegistryEvent.Register<Block> event) { event.getRegistry().register(BLOCK); }
    @SubscribeEvent public static void items(RegistryEvent.Register<net.minecraft.item.Item> event) { event.getRegistry().register(ITEM); }

    @Override protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, FACING, POWERED); }
    @Override public IBlockState getStateFromMeta(int meta) {
        return getDefaultState().withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3))
            .withProperty(POWERED, (meta & 4) != 0);
    }
    @Override public int getMetaFromState(IBlockState state) {
        return state.getValue(FACING).getHorizontalIndex() | (state.getValue(POWERED) ? 4 : 0);
    }
    @Override public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing face, float x, float y,
                                                       float z, int meta, EntityLivingBase placer, EnumHand hand) {
        return getDefaultState().withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }
    @Override public IBlockState withRotation(IBlockState state, Rotation rotation) {
        return state.withProperty(FACING, rotation.rotate(state.getValue(FACING)));
    }
    @Override public IBlockState withMirror(IBlockState state, Mirror mirror) {
        return state.withRotation(mirror.toRotation(state.getValue(FACING)));
    }
    @Override public boolean hasTileEntity(IBlockState state) { return true; }
    @Override public TileEntity createTileEntity(World world, IBlockState state) { return new MonitorEntity(); }

    @Override public void onBlockPlacedBy(World world, BlockPos pos, IBlockState state, EntityLivingBase placer, ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (world.isRemote || !(world.getTileEntity(pos) instanceof MonitorEntity monitor)
                || tag == null || !tag.hasKey("linked_table", 10)) return;
        BlockPos linked = NBTUtil.getPosFromTag(tag.getCompoundTag("linked_table"));
        if (tag.getInteger("linked_dimension") == world.provider.getDimension() && pos.distanceSq(linked) <= 32 * 32) {
            monitor.linked = linked;
            monitor.markDirty();
        } else if (placer instanceof EntityPlayer player) {
            player.sendStatusMessage(new TextComponentTranslation("monitor.mchjong.link_out_of_range"), true);
        }
    }

    @Override public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                               EnumHand hand, EnumFacing side, float x, float y, float z) {
        if (player.isSneaking()) return false;
        if (!world.isRemote && !player.isSpectator() && world.getTileEntity(pos) instanceof MonitorEntity)
            player.openGui(MchjongLegacy.INSTANCE, TableNetwork.MATCH_MONITOR, world, pos.getX(), pos.getY(), pos.getZ());
        return true;
    }

    @Override public boolean canProvidePower(IBlockState state) { return true; }
    @Override public int getWeakPower(IBlockState state, IBlockAccess world, BlockPos pos, EnumFacing side) {
        return state.getValue(POWERED) ? 15 : 0;
    }
    @Override public boolean hasComparatorInputOverride(IBlockState state) { return true; }
    @Override public int getComparatorInputOverride(IBlockState state, World world, BlockPos pos) {
        return world.getTileEntity(pos) instanceof MonitorEntity monitor ? monitor.output : 0;
    }
    @Override public void breakBlock(World world, BlockPos pos, IBlockState state) {
        super.breakBlock(world, pos, state);
        if (!world.isRemote && state.getValue(POWERED)) world.notifyNeighborsOfStateChange(pos, this, false);
    }

    private static final class MonitorItem extends ItemBlock {
        MonitorItem() { super(BLOCK); setRegistryName(BLOCK.getRegistryName()); }

        private static BlockPos center(IBlockAccess world, BlockPos pos) {
            var state = world.getBlockState(pos);
            return state.getBlock() == TableSpace.BLOCK ? TableSpace.center(pos, state) : pos;
        }

        @Override public boolean doesSneakBypassUse(ItemStack stack, IBlockAccess world, BlockPos pos, EntityPlayer player) {
            return world.getTileEntity(center(world, pos)) instanceof TableEntity;
        }

        @Override
        @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT)
        public void addInformation(ItemStack stack, @Nullable World world, java.util.List<String> tooltip,
                                   net.minecraft.client.util.ITooltipFlag flag) {
            var tag = stack.getTagCompound();
            if (tag != null && tag.hasKey("linked_table", 10)) {
                BlockPos target = NBTUtil.getPosFromTag(tag.getCompoundTag("linked_table"));
                tooltip.add(net.minecraft.util.text.TextFormatting.GRAY + net.minecraft.client.resources.I18n.format(
                    "monitor.mchjong.linked_table", target.getX(), target.getY(), target.getZ()));
            } else {
                tooltip.add(net.minecraft.util.text.TextFormatting.GRAY + net.minecraft.client.resources.I18n.format(
                    "monitor.mchjong.unlinked_hint"));
            }
        }

        @Override public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                                     EnumFacing face, float x, float y, float z) {
            BlockPos target = center(world, pos);
            if (!player.isSpectator() && player.isSneaking() && world.isBlockLoaded(target)
                    && world.getTileEntity(target) instanceof TableEntity) {
                if (!world.isRemote) {
                    var stack = player.getHeldItem(hand);
                    var tag = stack.getTagCompound();
                    if (tag == null) tag = new NBTTagCompound();
                    tag.setTag("linked_table", NBTUtil.createPosTag(target));
                    tag.setInteger("linked_dimension", world.provider.getDimension());
                    stack.setTagCompound(tag);
                    player.sendStatusMessage(new TextComponentTranslation("monitor.mchjong.linked_table",
                        target.getX(), target.getY(), target.getZ()), true);
                }
                return EnumActionResult.SUCCESS;
            }
            return super.onItemUse(player, world, pos, hand, face, x, y, z);
        }
    }

    static String key(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }

    public static final class MonitorEntity extends TileEntity implements ITickable {
        private BlockPos linked;
        private BlockPos target;
        Signal signal = Signal.MATCH_IN_PROGRESS;
        Seat seat = Seat.ALL;
        ComparatorMode comparator = ComparatorMode.WALL;
        Status status = Status.UNLINKED;
        int output;
        private int pulse;
        private TableSignals previous;

        @Override public boolean shouldRefresh(World world, BlockPos pos, IBlockState oldState, IBlockState state) {
            return oldState.getBlock() != state.getBlock();
        }

        @Override public void update() {
            if (world.isRemote || world.getBlockState(pos).getBlock() != BLOCK) return;
            var table = table(pos.up());
            if (table != null) status = Status.BELOW;
            else if (linked == null) status = Status.UNLINKED;
            else {
                table = pos.distanceSq(linked) <= 32 * 32 ? table(linked) : null;
                status = table == null ? Status.MISSING : Status.LINKED;
            }
            BlockPos next = table == null ? null : table.getPos();
            if (!java.util.Objects.equals(target, next)) {
                target = next;
                previous = null;
                pulse = 0;
            }
            var session = table == null ? null : table.session();
            var current = session == null ? TableSignals.EMPTY : session.signals();
            int startingWall = table == null ? 0 : table.handStartingWall();
            if (previous != null) {
                if (pulses(signal, seat, previous, current)) pulse = 20;
                else if (pulse > 0) pulse--;
            }
            previous = current;
            boolean power = table != null && switch (signal) {
                case MATCH_IN_PROGRESS -> current.playing();
                case TURN -> selected(seat, current.turn());
                case DEALER -> current.playing() && selected(seat, current.dealer());
                case WIN, DRAWN_HAND, MATCH_END -> pulse > 0;
            };
            int value = comparator == ComparatorMode.SEATED ? current.seated()
                : wallOutput(current.remaining(), startingWall);
            var state = world.getBlockState(pos);
            if (power != state.getValue(POWERED)) world.setBlockState(pos, state.withProperty(POWERED, power), 3);
            if (output != value) {
                output = value;
                world.updateComparatorOutputLevel(pos, BLOCK);
            }
        }

        private TableEntity table(BlockPos at) {
            return world.isBlockLoaded(at) && world.getTileEntity(at) instanceof TableEntity table ? table : null;
        }

        void cycle(int setting) {
            switch (setting) {
                case 0 -> signal = Signal.values()[(signal.ordinal() + 1) % Signal.values().length];
                case 1 -> seat = Seat.values()[(seat.ordinal() + 1) % Seat.values().length];
                case 2 -> comparator = comparator == ComparatorMode.WALL ? ComparatorMode.SEATED : ComparatorMode.WALL;
                default -> { return; }
            }
            pulse = 0;
            markDirty();
        }

        void set(int row, int value) {
            switch (row) {
                case 0 -> { if (value < 0 || value >= Signal.values().length) return; signal = Signal.values()[value]; }
                case 1 -> { if (value < 0 || value >= Seat.values().length) return; seat = Seat.values()[value]; }
                case 2 -> { if (value < 0 || value >= ComparatorMode.values().length) return; comparator = ComparatorMode.values()[value]; }
                default -> { return; }
            }
            pulse = 0;
            markDirty();
        }

        @Override public NBTTagCompound writeToNBT(NBTTagCompound out) {
            super.writeToNBT(out);
            if (linked != null) out.setTag("linked_table", NBTUtil.createPosTag(linked));
            out.setString("signal", key(signal));
            out.setString("seat", key(seat));
            out.setString("comparator", key(comparator));
            return out;
        }

        @Override public void readFromNBT(NBTTagCompound in) {
            super.readFromNBT(in);
            linked = in.hasKey("linked_table", 10) ? NBTUtil.getPosFromTag(in.getCompoundTag("linked_table")) : null;
            signal = mode(in, "signal", Signal.values());
            seat = mode(in, "seat", Seat.values());
            comparator = mode(in, "comparator", ComparatorMode.values());
        }

        private static <E extends Enum<E>> E mode(NBTTagCompound in, String key, E[] values) {
            String stored = in.getString(key);
            for (E candidate : values) if (stored.equals(key(candidate))) return candidate;
            return values[0];
        }
    }

    static int wallOutput(int remaining, int start) {
        return remaining <= 0 || start <= 0 ? 0 : (int) Math.clamp((15L * remaining + start - 1) / start, 1, 15);
    }

    private static boolean selected(Seat seat, int value) {
        return value >= 0 && (seat == Seat.ALL || seat.ordinal() - 1 == value);
    }

    static boolean pulses(Signal signal, Seat seat, TableSignals before, TableSignals after) {
        int added = after.winners() & ~before.winners();
        return switch (signal) {
            case WIN -> seat == Seat.ALL ? added != 0 : (added & (1 << (seat.ordinal() - 1))) != 0;
            case DRAWN_HAND -> !before.handEnded() && after.handEnded() && after.winners() == 0;
            case MATCH_END -> before.playing() && !after.playing() || !before.finished() && after.finished();
            default -> false;
        };
    }
}
