package emu.grasscutter.game.inventory;

import static emu.grasscutter.config.Configuration.INVENTORY_LIMITS;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.config.ConfigContainer;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.net.proto.StoreWeightLimitNotifyOuterClass.StoreWeightLimitNotify;
import emu.grasscutter.server.packet.send.PacketStoreWeightLimitNotify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

@ExtendWith(ServerResourceFixture.class)
final class ExpandedInventoryLimitTest {
    @Test
    void expandsStackAdmissionWithoutLosingReusableWidgetSemanticsOrIntegerOverflowChecks() {
        int previous = INVENTORY_LIMITS.stackableItems;
        try {
            INVENTORY_LIMITS.stackableItems = Integer.MAX_VALUE;
            var material = data(100001, 9999);
            var unique = data(220093, 1);
            assertEquals(9999, material.getStackLimit());
            assertEquals(Integer.MAX_VALUE, material.getInventoryStackLimit());
            assertEquals(1, unique.getStackLimit());
            assertEquals(Integer.MAX_VALUE, unique.getInventoryStackLimit());

            var tab = new MaterialInventoryTab(Integer.MAX_VALUE);
            tab.onAddItem(item(material, Integer.MAX_VALUE - 1));
            assertTrue(InventoryRewardAdmission.canAccept(List.of(item(material, 1)), type -> tab));
            assertFalse(
                    InventoryRewardAdmission.canAccept(List.of(item(material, 2)), type -> tab));
            assertFalse(
                    InventoryRewardAdmission.canAccept(
                            List.of(item(material, 1), item(material, 1)), type -> tab));
            assertTrue(InventoryRewardAdmission.canAccept(List.of(item(unique, 9999)), type -> tab));
        } finally {
            INVENTORY_LIMITS.stackableItems = previous;
        }
    }

    @Test
    void everyInventoryCategoryAndStoredStackDefaultsToTheRepresentableMaximum() {
        var limits = new ConfigContainer.GameOptions.InventoryLimits();
        assertEquals(Integer.MAX_VALUE, limits.weapons);
        assertEquals(Integer.MAX_VALUE, limits.relics);
        assertEquals(Integer.MAX_VALUE, limits.materials);
        assertEquals(Integer.MAX_VALUE, limits.furniture);
        assertEquals(Integer.MAX_VALUE, limits.tpsWeapons);
        assertEquals(Integer.MAX_VALUE, limits.all);
        assertEquals(Integer.MAX_VALUE, limits.stackableItems);
        for (int nativeLimit : new int[] {0, 1, 5, 9999}) {
            assertEquals(Integer.MAX_VALUE, limits.stackLimit(nativeLimit));
        }
        limits.stackableItems = 0;
        assertEquals(1, limits.stackLimit(1));
        assertEquals(9999, limits.stackLimit(9999));
    }

    @Test
    void repeated9999GrantsCanAccumulateForNativeSingleCountMaterials() {
        int previous = INVENTORY_LIMITS.stackableItems;
        try {
            INVENTORY_LIMITS.stackableItems = Integer.MAX_VALUE;
            var definition = data(220093, 1);
            var tab = new MaterialInventoryTab(Integer.MAX_VALUE);
            tab.onAddItem(item(definition, 9999));
            assertTrue(InventoryRewardAdmission.canAccept(
                    List.of(item(definition, 9999), item(definition, 9999)), type -> tab));
            assertEquals(1, definition.getStackLimit());
        } finally {
            INVENTORY_LIMITS.stackableItems = previous;
        }
    }

    @Test
    void clientReceivesTheConfiguredMaximumCapacity() throws Exception {
        var response = StoreWeightLimitNotify.parseFrom(new PacketStoreWeightLimitNotify().getData());
        assertEquals(INVENTORY_LIMITS.all, response.getWeightLimit());
        assertEquals(INVENTORY_LIMITS.all, response.getPHDOBIIMHLB());
        assertEquals(INVENTORY_LIMITS.all, response.getADCHFHMCOJG());
        assertEquals(INVENTORY_LIMITS.all, response.getNAEDDJBKCFC());
        assertEquals(INVENTORY_LIMITS.all, response.getDECHDEGPBOE());
        assertEquals(INVENTORY_LIMITS.all, response.getCKHIAGMBNCC());
        assertEquals(INVENTORY_LIMITS.all, response.getGGGJAGOKMCI());
    }

    private static ItemData data(int id, int limit) {
        var data =
                new Gson()
                        .fromJson(
                                "{\"id\":%d,\"itemType\":\"ITEM_MATERIAL\",\"stackLimit\":%d}"
                                        .formatted(id, limit),
                                ItemData.class);
        data.onLoad();
        return data;
    }

    private static GameItem item(ItemData data, int count) {
        var item = new GameItem();
        item.setItemId(data.getId());
        item.setItemData(data);
        item.setCount(count);
        return item;
    }
}
