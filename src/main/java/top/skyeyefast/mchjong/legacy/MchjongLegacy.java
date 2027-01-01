package top.skyeyefast.mchjong.legacy;

import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.NonNullList;
import net.minecraft.world.World;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.event.FMLInterModComms;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import top.skyeyefast.mchjong.engine.RedFives;
import top.skyeyefast.mchjong.engine.Tile;

@Mod(modid = MchjongLegacy.ID, name = "MChjong Legacy", useMetadata = true,
    guiFactory = "top.skyeyefast.mchjong.legacy.SettingsFactory",
    acceptedMinecraftVersions = "[1.12.2]")
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class MchjongLegacy {
    public static final String ID = "mchjong";
    @Mod.Instance(ID) public static MchjongLegacy INSTANCE;
    public static final CreativeTabs TAB = new CreativeTabs("mchjong") {
        @Override @SideOnly(Side.CLIENT) public ItemStack createIcon() {
            return Equipment.print(Equipment.blank(Equipment.Material.BONE, 1), Tile.RED, false, 1, "kansai");
        }

        @Override @SideOnly(Side.CLIENT) public void displayAllRelevantItems(NonNullList<ItemStack> items) {
            for (var wood : Equipment.Material.values()) if (wood.wood()) items.add(Equipment.table(MANUAL, wood));
            for (var wood : Equipment.Material.values()) if (wood.wood()) items.add(Equipment.table(AUTOMATIC, wood));
            items.add(new ItemStack(Equipment.SHUFFLER));
            items.add(new ItemStack(Equipment.ELEVATOR));
            items.add(new ItemStack(Equipment.SCORER));
            items.add(new ItemStack(Equipment.TILE_BAG));
            items.add(new ItemStack(Equipment.MAGAZINE));
            items.add(new ItemStack(MatchMonitor.ITEM));
            for (var color : EnumDyeColor.values()) items.add(StoolBlock.stack(Equipment.Material.OAK, color.getMetadata()));
            for (var color : EnumDyeColor.values()) items.add(Equipment.dyed(new ItemStack(Equipment.CLOTH), color.getMetadata()));
            var emptyBox = new ItemStack(BOX);
            Equipment.tag(emptyBox).setBoolean(BoxInventory.CASE, true);
            items.add(emptyBox);
            for (var reds : RedFives.values()) items.add(BoxInventory.stocked(reds));
            for (var material : Equipment.Material.values()) items.add(Equipment.blank(material, 1));
            items.add(new ItemStack(DICE));
            items.add(new ItemStack(CALCULATOR));
            for (var chartSize : ScoringChartSize.values()) {
                var chart = new ItemStack(SCORING_CHART);
                ScoringChartItem.setSize(chart, chartSize);
                items.add(chart);
            }
            items.add(new ItemStack(Equipment.DYE));
            items.add(new ItemStack(Equipment.CREATIVE_DYE));
            items.add(new ItemStack(Equipment.RED_DYE));
            items.add(new ItemStack(Equipment.UNDO));
            for (int points : Equipment.STICKS) items.add(Equipment.money(Equipment.STICK, points, 1));
            for (int points : Equipment.CARDS) items.add(Equipment.money(Equipment.CARD, points, 1));
            for (var item : Item.REGISTRY) {
                var name = item.getRegistryName();
                if (name != null && !ID.equals(name.getNamespace())) item.getSubItems(this, items);
            }
        }
    };
    public static final TableBlock AUTOMATIC = new TableBlock("automatic_mahjong_table");
    public static final TableBlock MANUAL = new TableBlock("mahjong_table");
    public static final Item BOX = new Equipment.BoxItem();
    public static final Item DICE = supply("dice");
    public static final Item SCORING_CHART = new ScoringChartItem();
    public static final Item CALCULATOR = new Item() {
        @Override public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
            return CalculatorUse.open(world, player, hand);
        }
    }.setRegistryName(ID, "mahjong_calculator").setTranslationKey("mchjong.mahjong_calculator")
        .setCreativeTab(TAB).setMaxStackSize(1);
    static ReplayCommand replays;

    @Mod.EventHandler
    public void start(FMLServerStartingEvent event) {
        replays = new ReplayCommand(event.getServer());
        ServerVoices.start(event.getServer());
        LegacyBots.start();
        LegacyAwards.start(event.getServer());
        event.registerServerCommand(replays);
    }

    @Mod.EventHandler
    public void stop(FMLServerStoppedEvent event) {
        ServerVoices.stop();
        LegacyBots.stop();
        LegacyAwards.stop();
        if (replays != null) replays.close();
        replays = null;
    }

    private static Item supply(String name) {
        return new Item().setRegistryName(ID, name).setTranslationKey("mchjong." + name)
            .setCreativeTab(TAB);
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        GameRegistry.registerTileEntity(TableEntity.class, AUTOMATIC.getRegistryName());
        GameRegistry.registerTileEntity(MatchMonitor.MonitorEntity.class, MatchMonitor.BLOCK.getRegistryName());
        TableNetwork.register();
        if (Loader.isModLoaded("theoneprobe")) {
            FMLInterModComms.sendFunctionMessage("theoneprobe", "getTheOneProbe",
                "top.skyeyefast.mchjong.legacy.compat.ProbeProvider");
        }
    }

    @SubscribeEvent
    public static void registerBlocks(RegistryEvent.Register<Block> event) {
        event.getRegistry().registerAll(AUTOMATIC, MANUAL);
    }

    @SubscribeEvent
    public static void registerItems(RegistryEvent.Register<Item> event) {
        event.getRegistry().registerAll(BOX, DICE, SCORING_CHART, CALCULATOR);
        event.getRegistry().registerAll(Equipment.ITEMS);
        for (var block : new TableBlock[] { AUTOMATIC, MANUAL }) {
            event.getRegistry().register(new Equipment.TableItem(block));
        }
    }
}
