package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.init.Bootstrap;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.RedFives;

/** Printing a box: faces only where they differ, new backs at any time, and nothing at all for the same look. */
final class BoxPrintingTest {
    private static final String BACK = "mchjong:some_back";

    private static BoxInventory stocked(RedFives reds) {
        Bootstrap.register();
        for (var item : new Item[]{Equipment.STICK, Equipment.TILE, MchjongLegacy.BOX, MchjongLegacy.DICE})
            if (Item.REGISTRY.getNameForObject(item) == null) {
                if (item.getRegistryName() == null) item.setRegistryName("mchjong_test", "item" + System.identityHashCode(item));
                ForgeRegistries.ITEMS.register(item);
            }
        return new BoxInventory(BoxInventory.stocked(reds));
    }

    private static ItemStack firstFive(BoxInventory box, boolean red) {
        for (int i = 0; i < BoxInventory.TILES; i++) {
            var stack = box.getStackInSlot(i);
            if (!stack.isEmpty() && Equipment.five(Equipment.face(stack)) && Equipment.red(stack) == red) return stack;
        }
        return ItemStack.EMPTY;
    }

    @Test void onlyAnotherLookIsPrintable() {
        var box = stocked(RedFives.THREE);
        assertFalse(box.needsFacePrint("mchjong:kansai"));
        assertTrue(box.needsFacePrint("mchjong:hong_kong"));
        assertFalse(box.canPrint("mchjong:kansai"));
        assertFalse(box.canPrint("not an id"));
        assertTrue(box.canPrint("mchjong:hong_kong"));
    }

    @Test void newFacesKeepTheRedFivesAndNewBacksKeepTheFaces() {
        var box = stocked(RedFives.THREE);
        assertTrue(box.print("mchjong:hong_kong"));
        assertFalse(box.needsFacePrint("mchjong:hong_kong"));
        assertEquals(1, firstFive(box, true).getCount());
        assertEquals("mchjong:hong_kong", Equipment.preset(firstFive(box, true)));
        assertTrue(box.canPrint("mchjong:hong_kong", BACK));
        assertTrue(box.print("mchjong:hong_kong", BACK));
        assertEquals(BACK, Equipment.backPreset(firstFive(box, false)));
        assertEquals("mchjong:hong_kong", Equipment.preset(firstFive(box, false)));
        assertFalse(box.canPrint("mchjong:hong_kong", BACK));
        // Without a chosen back the tiles go back to the plain one.
        assertTrue(box.print("mchjong:hong_kong"));
        assertEquals(VoicePresets.DEFAULT, Equipment.backPreset(firstFive(box, false)));
    }

    @Test void blankTilesTakeAWholeSetAndIncompleteBoxesOnlyANewBack() {
        var box = stocked(RedFives.NONE);
        for (int i = 0; i < BoxInventory.TILES; i++) box.setStackInSlot(i, ItemStack.EMPTY);
        assertFalse(box.needsFacePrint("mchjong:kansai"));
        assertFalse(box.canPrint("mchjong:kansai"));
        box.setStackInSlot(0, Equipment.blank(Equipment.Material.BONE, 64));
        assertTrue(box.needsFacePrint("mchjong:kansai"));
        assertFalse(box.canPrint("mchjong:kansai"));
        box.setStackInSlot(1, Equipment.blank(Equipment.Material.BONE, 64));
        box.setStackInSlot(2, Equipment.blank(Equipment.Material.BONE, 8));
        assertTrue(box.print("mchjong:kansai"));
        assertFalse(box.needsFacePrint("mchjong:kansai"));
        assertEquals(136, box.tileCount());
        box.setStackInSlot(0, ItemStack.EMPTY);
        assertFalse(box.canPrint("mchjong:sichuan"));
        assertTrue(box.canPrint("mchjong:kansai", BACK));
    }
}
