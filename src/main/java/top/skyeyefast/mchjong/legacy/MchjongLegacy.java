package top.skyeyefast.mchjong.legacy;

import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.event.FMLInterModComms;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;

@Mod(modid = MchjongLegacy.ID, name = "MChjong Legacy", useMetadata = true,
    acceptedMinecraftVersions = "[1.12.2]")
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class MchjongLegacy {
    public static final String ID = "mchjong";
    @Mod.Instance(ID) public static MchjongLegacy INSTANCE;
    public static final TableBlock AUTOMATIC = new TableBlock("automatic_mahjong_table");
    public static final TableBlock MANUAL = new TableBlock("mahjong_table");
    public static final Item BOX = supply("mahjong_box").setMaxStackSize(1);
    public static final Item DICE = supply("dice");
    static ReplayCommand replays;

    @Mod.EventHandler
    public void start(FMLServerStartingEvent event) {
        replays = new ReplayCommand(event.getServer());
        event.registerServerCommand(replays);
    }

    @Mod.EventHandler
    public void stop(FMLServerStoppedEvent event) {
        if (replays != null) replays.close();
        replays = null;
    }

    private static Item supply(String name) {
        return new Item().setRegistryName(ID, name).setTranslationKey("mchjong." + name)
            .setCreativeTab(CreativeTabs.MISC);
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        GameRegistry.registerTileEntity(TableEntity.class, AUTOMATIC.getRegistryName());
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
        event.getRegistry().registerAll(BOX, DICE);
        for (var block : new TableBlock[] { AUTOMATIC, MANUAL }) {
            event.getRegistry().register(new ItemBlock(block).setRegistryName(block.getRegistryName()));
        }
    }
}
