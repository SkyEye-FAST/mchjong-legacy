package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.PaymentMedium;

final class PaymentDrawersTest {
    @Test void depositsAndTransfersAreAtomicPrivateAndConservedAcrossReload() {
        var drawers = new PaymentDrawers(PaymentMedium.POINT_STICKS, 25000, 4, false, new int[0]);
        var view = drawers.view(0);
        int hundred = view.values().indexOf(100), thousand = view.values().indexOf(1000);
        assertEquals(view.values().size(), view.counts().size());
        assertFalse(drawers.transfer(0, 0, 4, hundred, 1));
        assertFalse(drawers.transfer(-1, 0, 1, thousand, 1));
        assertFalse(drawers.transfer(0, 0, 1, thousand, Integer.MAX_VALUE));
        assertTrue(drawers.transfer(0, 0, 4, thousand, 1));
        assertFalse(drawers.transfer(0, 0, 4, thousand, 1));
        assertEquals(1, drawers.view(3).centre());
        assertEquals(3, drawers.view(0).counts().get(thousand));
        assertEquals(4, drawers.view(3).counts().get(thousand));
        assertTrue(drawers.transfer(2, 1, 2, thousand, 1));
        assertTrue(drawers.transfer(2, 2, 1, hundred, 5));
        var restored = new PaymentDrawers(PaymentMedium.POINT_STICKS, 25000, 4, false, drawers.save());
        assertEquals(List.of(24000L, 25500L, 25500L, 25000L), restored.view(0).holdings());
        int[] forged = drawers.save();
        forged[hundred]++;
        assertThrows(IllegalArgumentException.class,
            () -> new PaymentDrawers(PaymentMedium.POINT_STICKS, 25000, 4, false, forged));
    }

    @Test void aDebtCardIsHeldOutsideTheBalanceAndCannotBeClaimedTwice() {
        var drawer = new PaymentDrawers(PaymentMedium.SCORING_CARDS, 500, 4, true, new int[0]);
        int debt = drawer.view(1).values().indexOf(-500);
        assertEquals(500, drawer.view(1).holdings().get(1));
        assertFalse(drawer.transfer(1, 0, 2, debt, 1));
        assertTrue(drawer.transfer(1, 0, 1, debt, 1));
        assertFalse(drawer.transfer(1, 1, 1, debt, 1));
        var restored = new PaymentDrawers(PaymentMedium.SCORING_CARDS, 500, 4, true, drawer.save());
        assertFalse(restored.view(1).reserve());
        assertTrue(restored.view(2).reserve());
        assertEquals(0, restored.view(1).holdings().get(1));
        assertFalse(restored.transfer(1, 0, 4, debt, 1));
    }

    @Test void physicalDrawersConserveStacksAcrossPrepSettlementSaveBreakAndMigration() {
        net.minecraft.init.Bootstrap.register();
        var table = new TableEntity();
        var session = new top.skyeyefast.mchjong.engine.RiichiSession(java.util.UUID.randomUUID(),
            top.skyeyefast.mchjong.engine.RiichiPreset.TENHOU_4.config(), 42L);
        var host = java.util.UUID.randomUUID();
        assertTrue(session.join(host, "Host", 0));
        var actions = session.roomView(host).actions();
        int fillIdx = -1;
        for (int i = 0; i < actions.size(); i++) {
            if (actions.get(i).type() == top.skyeyefast.mchjong.engine.RoomAction.Type.FILL_BOTS) fillIdx = i;
        }
        if (fillIdx >= 0) session.act(host, session.tableId(), session.incarnation(), session.decision(), fillIdx);
        else {
            for (int seat = 1; seat < 4; seat++) {
                var list = session.roomView(host).actions();
                for (int i = 0; i < list.size(); i++) {
                    var a = list.get(i);
                    if (a.type() == top.skyeyefast.mchjong.engine.RoomAction.Type.SET_BOT && a.arguments().getFirst() == seat) {
                        session.act(host, session.tableId(), session.incarnation(), session.decision(), i);
                        break;
                    }
                }
            }
        }
        // BoxInventory.valid uses ItemStack(NBTTagCompound) which needs items registered in headless JUnit.
        if (net.minecraft.item.Item.REGISTRY.getNameForObject(Equipment.STICK) == null) {
            net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS.register(Equipment.STICK);
        }
        if (net.minecraft.item.Item.REGISTRY.getNameForObject(MchjongLegacy.BOX) == null) {
            net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS.register(MchjongLegacy.BOX);
        }
        var box = new net.minecraft.item.ItemStack(MchjongLegacy.BOX);
        Equipment.tag(box).setBoolean(BoxInventory.CASE, true);
        var inv = new BoxInventory(box);
        var kit = top.skyeyefast.mchjong.engine.PaymentMedium.POINT_STICKS.startingKit(25000, true);
        int slot = BoxInventory.TILES;
        for (var entry : kit.entrySet()) {
            int remaining = entry.getValue() * 4;
            while (remaining > 0) {
                int take = Math.min(remaining, Equipment.STICK.getItemStackLimit(Equipment.money(Equipment.STICK, entry.getKey(), 1)));
                inv.setStackInSlot(slot++, Equipment.money(Equipment.STICK, entry.getKey(), take));
                remaining -= take;
            }
        }
        inv.write(box);
        assertEquals(0, table.equipment.drawerPoints(0));
        table.equipment.setStackInSlot(0, box);
        table.equipment.setManualPayments(true);

        var prep = table.equipment.prepareMatch(session, false);
        assertTrue(prep);
        assertTrue(table.equipment.matchActive());
        long totalBefore = 0;
        for (int s = 0; s < 4; s++) totalBefore += table.equipment.drawerPoints(s);
        assertEquals(100000L, totalBefore);

        assertTrue(table.equipment.settleAutomatically(List.of(7000, -4000, -2000, -2000), 1));
        assertEquals(1, table.equipment.centreSticks());
        assertEquals(32000, table.equipment.drawerPoints(0));
        assertEquals(21000, table.equipment.drawerPoints(1));
        assertEquals(23000, table.equipment.drawerPoints(2));
        assertEquals(23000, table.equipment.drawerPoints(3));

        var nbt = table.equipment.serializeNBT();
        var reloaded = new TableEntity();
        reloaded.equipment.deserializeNBT(nbt);
        assertEquals(1, reloaded.equipment.centreSticks());
        assertEquals(32000, reloaded.equipment.drawerPoints(0));
        assertTrue(reloaded.equipment.matchActive());

        var returned = reloaded.equipment.disableManualPayments();
        long returnedPoints = returned.stream().filter(st -> Equipment.points(st) > 0)
            .mapToLong(st -> (long) Equipment.points(st) * st.getCount()).sum();
        assertEquals(100000L, returnedPoints);
        assertFalse(reloaded.equipment.matchActive());
        assertEquals(0, reloaded.equipment.centreSticks());

        var breakTable = new TableEntity();
        breakTable.equipment.deserializeNBT(nbt);
        var dropped = breakTable.equipment.drainDrawersAndPot();
        long droppedPoints = dropped.stream().filter(st -> Equipment.points(st) > 0)
            .mapToLong(st -> (long) Equipment.points(st) * st.getCount()).sum();
        assertEquals(100000L, droppedPoints);
        assertEquals(0, breakTable.equipment.drawerPoints(0));

        // Legacy int[] ledger migration
        var migrateTable = new TableEntity();
        var freshBox = new net.minecraft.item.ItemStack(MchjongLegacy.BOX);
        Equipment.tag(freshBox).setBoolean(BoxInventory.CASE, true);
        var freshInv = new BoxInventory(freshBox);
        slot = BoxInventory.TILES;
        for (var entry : kit.entrySet()) {
            int remaining = entry.getValue() * 4;
            while (remaining > 0) {
                int take = Math.min(remaining, Equipment.STICK.getItemStackLimit(Equipment.money(Equipment.STICK, entry.getKey(), 1)));
                freshInv.setStackInSlot(slot++, Equipment.money(Equipment.STICK, entry.getKey(), take));
                remaining -= take;
            }
        }
        freshInv.write(freshBox);
        migrateTable.equipment.setStackInSlot(0, freshBox);
        var legacy = new PaymentDrawers(top.skyeyefast.mchjong.engine.PaymentMedium.POINT_STICKS, 25000, 4, false, new int[0]);
        int thousand = legacy.view(0).values().indexOf(1000);
        int hundred = legacy.view(0).values().indexOf(100);
        assertTrue(legacy.transfer(0, 0, 4, thousand, 1));
        assertTrue(legacy.transfer(1, 1, 2, hundred, 5));
        assertTrue(migrateTable.equipment.migrateLegacyDrawers(session, legacy));
        assertEquals(1, migrateTable.equipment.centreSticks());
        assertEquals(24000, migrateTable.equipment.drawerPoints(0));
        assertEquals(24500, migrateTable.equipment.drawerPoints(1));
        assertEquals(25500, migrateTable.equipment.drawerPoints(2));
        assertEquals(25000, migrateTable.equipment.drawerPoints(3));
    }

    private static net.minecraft.item.ItemStack stockedBox(PaymentMedium medium, int balance) {
        net.minecraft.init.Bootstrap.register();
        for (var item : List.of(Equipment.STICK, MchjongLegacy.BOX, Equipment.MAGAZINE))
            if (net.minecraft.item.Item.REGISTRY.getNameForObject(item) == null)
                net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS.register(item);
        var box = new net.minecraft.item.ItemStack(MchjongLegacy.BOX);
        Equipment.tag(box).setBoolean(BoxInventory.CASE, true);
        var inventory = new BoxInventory(box);
        int slot = BoxInventory.TILES;
        for (var entry : medium.startingKit(balance, true).entrySet()) for (int left = entry.getValue() * 4; left > 0; ) {
            int take = Math.min(left, Equipment.STICK.getItemStackLimit(Equipment.money(Equipment.STICK, entry.getKey(), 1)));
            inventory.setStackInSlot(slot++, Equipment.money(Equipment.STICK, entry.getKey(), take));
            left -= take;
        }
        inventory.write(box);
        return box;
    }

    @Test void heldSticksReturnToDrawersWhoseSlotsAreAllTaken() {
        net.minecraft.init.Bootstrap.register();
        var equipment = new TableEntity().equipment;
        for (var drawer : equipment.drawers) for (int slot = 0; slot < TableEquipment.BUST_SLOT; slot++)
            drawer.setStackInSlot(slot, Equipment.money(Equipment.STICK, 100, 1));
        var held = Equipment.money(Equipment.STICK, 1000, 3);
        equipment.returnSticks(held, 2, false);
        assertTrue(held.isEmpty());
        assertEquals(3000 + TableEquipment.BUST_SLOT * 100, equipment.drawerPoints(2));

        for (var drawer : equipment.drawers) for (int slot = 0; slot < TableEquipment.BUST_SLOT; slot++)
            drawer.setStackInSlot(slot, Equipment.money(Equipment.STICK, 100, 64));
        var rest = Equipment.money(Equipment.STICK, 1000, 3);
        equipment.returnSticks(rest, 2, false);
        assertEquals(3, rest.getCount(), "Sticks without room stay in the hand");
    }

    @Test void migrationKeepsABustStickWhereItWasPaid() {
        var session = new top.skyeyefast.mchjong.engine.RiichiSession(java.util.UUID.randomUUID(),
            top.skyeyefast.mchjong.engine.RiichiPreset.M_LEAGUE.config(), 42L);
        assertTrue(session.requiresPaymentReserve());
        int balance = session.startingPaymentBalance();
        var table = new TableEntity();
        table.equipment.setStackInSlot(0, stockedBox(PaymentMedium.POINT_STICKS, balance));
        var legacy = new PaymentDrawers(PaymentMedium.POINT_STICKS, balance, 4, true, new int[0]);
        int bust = legacy.view(0).values().indexOf(-10000);
        assertTrue(legacy.transfer(1, 0, 1, bust, 1));
        assertTrue(legacy.transfer(1, 1, 2, bust, 1));
        assertTrue(table.equipment.migrateLegacyDrawers(session, legacy));
        assertEquals(balance - 10000, table.equipment.drawerPoints(2));
        assertTrue(table.equipment.drawers[1].getStackInSlot(TableEquipment.BUST_SLOT).isEmpty());
        assertFalse(table.equipment.drawers[0].getStackInSlot(TableEquipment.BUST_SLOT).isEmpty());
    }

    @Test void aMagazineBoxStaysSelectedAcrossReload() {
        var equipment = new TableEntity().equipment;
        var box = stockedBox(PaymentMedium.POINT_STICKS, 25000);
        equipment.setStackInSlot(TableEquipment.MAGAZINE, new net.minecraft.item.ItemStack(Equipment.MAGAZINE));
        equipment.setStackInSlot(TableEquipment.THIRD, box);
        var saved = equipment.serializeNBT();
        saved.setInteger("ActiveBox", 2);
        var reloaded = new TableEntity().equipment;
        reloaded.deserializeNBT(saved);
        assertEquals(2, reloaded.activeBox());
    }

    @Test void startingWallBaselinePersistsAcrossNbtRoundTrip() {
        net.minecraft.init.Bootstrap.register();
        var tag = new net.minecraft.nbt.NBTTagCompound();
        tag.setInteger("StartingWall", 70);
        var entity = new TableEntity();
        entity.readFromNBT(tag);
        assertEquals(70, entity.handStartingWall());
        var out = new net.minecraft.nbt.NBTTagCompound();
        out.setInteger("StartingWall", entity.handStartingWall());
        assertEquals(70, out.getInteger("StartingWall"));
        var reloaded = new TableEntity();
        reloaded.readFromNBT(out);
        assertEquals(70, reloaded.handStartingWall());
    }
}
