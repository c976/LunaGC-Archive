package emu.grasscutter.game.systems;

import static emu.grasscutter.config.Configuration.INVENTORY_LIMITS;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ItemUseOp;
import emu.grasscutter.net.packet.BasePacket;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class SelectableChestUseTest {
    private static final Gson GSON = new Gson();
    private static final int REWARD_CHEST = 116004;
    private static final int MATERIAL_CHEST = 115013;
    private static final int REWARD = 750000;
    private static final int ITEM_ONE = 104112;
    private static final int ITEM_TWO = 104122;
    private final Map<Integer, ItemData> previousItems = new HashMap<>();
    private RewardData previousReward;
    private int previousStackableItems;
    private Player player;
    private InventorySystem system;

    @BeforeEach
    void setUp() {
        previousStackableItems = INVENTORY_LIMITS.stackableItems;
        INVENTORY_LIMITS.stackableItems = 0;
        player =
                new Player() {
                    @Override
                    public void sendPacket(BasePacket packet) {}

                    @Override
                    public void save() {}
                };
        player.setUid(991891);
        system = new InventorySystem(null);
        var reward = new RewardData();
        reward.rewardId = REWARD;
        reward.rewardItemList =
                List.of(new ItemParamData(ITEM_ONE, 2), new ItemParamData(ITEM_TWO, 1));
        previousReward = GameData.getRewardDataMap().put(REWARD, reward);
    }

    @AfterEach
    void restore() {
        INVENTORY_LIMITS.stackableItems = previousStackableItems;
        previousItems.forEach((id, previous) -> {
            if (previous == null) GameData.getItemDataMap().remove(id.intValue());
            else GameData.getItemDataMap().put(id.intValue(), previous);
        });
        if (previousReward == null) GameData.getRewardDataMap().remove(REWARD);
        else GameData.getRewardDataMap().put(REWARD, previousReward);
    }

    @Test
    void rewardIdResolvesToTheWholeRewardAndFullInventoryKeepsTheChest() {
        var first = stock(ITEM_ONE, 1, null);
        var second = stock(ITEM_TWO, 10, null);
        var chest =
                stock(
                        REWARD_CHEST,
                        2,
                        "{useOp:'ITEM_USE_GRANT_SELECT_REWARD',useParam:['750000,750001,750002']}");
        assertEquals(
                ItemUseOp.ITEM_USE_GRANT_SELECT_REWARD,
                chest.getItemData().getItemUseActions().getFirst().getItemUseOp());

        assertNull(use(chest, 1, 1));
        assertEquals(2, chest.getCount());
        assertEquals(1, first.getCount());
        assertEquals(10, second.getCount());

        second.setCount(8);
        assertSame(chest, use(chest, 2, 1));
        assertEquals(0, chest.getCount());
        assertNull(player.getInventory().getItemByGuid(chest.getGuid()));
        assertEquals(5, first.getCount());
        assertEquals(10, second.getCount());
    }

    @Test
    void countedMaterialChestRejectsStaleChoicesAndKeepsLaterOptionIndices() {
        var target = stock(ITEM_TWO, 1, null);
        var chest =
                stock(
                        MATERIAL_CHEST,
                        2,
                        "{useOp:'ITEM_USE_CHEST_SELECT_ITEM',useParam:['104112,104122:3']}");

        assertNull(use(chest, 1, 0));
        assertNull(use(chest, 1, 1));
        assertNull(use(chest, 1, 3));
        assertEquals(2, chest.getCount());
        assertEquals(1, target.getCount());

        assertSame(chest, use(chest, 1, 2));
        assertEquals(1, chest.getCount());
        assertEquals(4, target.getCount());
    }

    private GameItem use(GameItem item, int count, int option) {
        return system.useItem(player, 0, item.getGuid(), count, option, false);
    }

    private GameItem stock(int id, int count, String action) {
        var data =
                GSON.fromJson(
                        "{id:%d,itemType:'ITEM_MATERIAL',stackLimit:10%s}"
                                .formatted(id, action == null ? "" : ",itemUse:[" + action + "]"),
                        ItemData.class);
        data.onLoad();
        previousItems.put(id, GameData.getItemDataMap().put(id, data));
        var item =
                new GameItem(data, count) {
                    @Override
                    public void save() {}
                };
        item.setOwner(player);
        player.getInventory().getItems().put(item.getGuid(), item);
        player.getInventory().getInventoryTab(ItemType.ITEM_MATERIAL).onAddItem(item);
        return item;
    }
}
