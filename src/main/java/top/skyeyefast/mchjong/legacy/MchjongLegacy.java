package top.skyeyefast.mchjong.legacy;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.event.FMLInterModComms;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;

@Mod(modid = MchjongLegacy.ID, name = "MChjong Legacy", useMetadata = true,
    acceptedMinecraftVersions = "[1.12.2]")
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID)
public final class MchjongLegacy {
    public static final String ID = "mchjong";
    @Mod.Instance(ID) public static MchjongLegacy INSTANCE;
    public static final ResourceLocation TABLE = new ResourceLocation(ID, "automatic_mahjong_table");
    public static final TableBlock BLOCK = new TableBlock();
    public static final Item ITEM = new ItemBlock(BLOCK).setRegistryName(TABLE);

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        GameRegistry.registerTileEntity(TableEntity.class, TABLE);
        TableNetwork.register();
        if (Loader.isModLoaded("theoneprobe")) {
            FMLInterModComms.sendFunctionMessage("theoneprobe", "getTheOneProbe",
                "top.skyeyefast.mchjong.legacy.compat.ProbeProvider");
        }
    }

    @SubscribeEvent
    public static void registerBlocks(RegistryEvent.Register<Block> event) {
        event.getRegistry().register(BLOCK);
    }

    @SubscribeEvent
    public static void registerItems(RegistryEvent.Register<Item> event) {
        event.getRegistry().register(ITEM);
    }
}
