package emu.grasscutter.game.dailytask;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardPreviewData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.BasePacket;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class DailyTaskRewardRecoveryTest {
    private static final int TODAY = 20261129;
    private static final int MATERIAL = 991901;
    private static final int PREVIEW = 991902;
    private static final Gson GSON = new Gson();

    @Test
    void blockedIndividualRewardsSurviveRelogAndArePaidOnceEach() {
        var item =
                GSON.fromJson(
                        "{id:991901,itemType:ITEM_MATERIAL,materialType:MATERIAL_EXCHANGE}",
                        ItemData.class);
        var reward =
                GSON.fromJson(
                        "{id:991902,previewItemsArray:[{id:991901,count:2}]}",
                        RewardPreviewData.class);
        var oldItem = GameData.getItemDataMap().put(MATERIAL, item);
        var oldReward = GameData.getRewardPreviewDataMap().put(PREVIEW, reward);
        try {
            var player = new RewardPlayer();
            var manager =
                    attach(
                            player,
                            """
                            {"lastGenerationDate":20261129,"dailyTasks":[
                              {"taskId":10102,"finishProgress":8,"rewardId":991902},
                              {"taskId":10103,"finishProgress":6,"rewardId":991902}
                            ]}
                            """);

            assertTrue(manager.finishDailyTask(10102));
            assertTrue(manager.finishDailyTask(10103));
            assertFalse(manager.finishDailyTask(10102));
            assertEquals(2, manager.getFinishedCount());
            assertEquals(List.of(PREVIEW, PREVIEW), manager.getPendingTaskRewards());
            assertEquals(0, player.inventory.delivered);

            var reloaded = attach(player, GSON.toJson(manager));
            reloaded.onPlayerLogin();
            assertEquals(List.of(PREVIEW, PREVIEW), reloaded.getPendingTaskRewards());
            player.inventory.accept = true;
            reloaded.onPlayerLogin();
            assertTrue(reloaded.getPendingTaskRewards().isEmpty());
            reloaded.onPlayerLogin();
            assertEquals(4, player.inventory.delivered);
        } finally {
            if (oldItem == null) GameData.getItemDataMap().remove(MATERIAL);
            else GameData.getItemDataMap().put(MATERIAL, oldItem);
            if (oldReward == null) GameData.getRewardPreviewDataMap().remove(PREVIEW);
            else GameData.getRewardPreviewDataMap().put(PREVIEW, oldReward);
        }
    }

    private static RecordingManager attach(RewardPlayer player, String saved) {
        var manager = GSON.fromJson(saved, RecordingManager.class);
        manager.setPlayer(player);
        player.manager = manager;
        return manager;
    }

    private static final class RecordingManager extends DailyTaskManager {
        @Override
        int getCurrentDateKey() {
            return TODAY;
        }

        @Override
        public void save() {}
    }

    private static final class RewardPlayer extends Player {
        private RecordingManager manager;
        private final RewardInventory inventory = new RewardInventory(this);

        @Override
        public DailyTaskManager getDailyTaskManager() {
            return manager;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public int getLevel() {
            return 12;
        }

        @Override
        public void sendPacket(BasePacket packet) {}

        @Override
        public void save() {}
    }

    private static final class RewardInventory extends Inventory {
        private boolean accept;
        private int delivered;

        private RewardInventory(Player player) {
            super(player);
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
            assertEquals(ActionReason.DailyTaskHost, reason);
            if (!accept)
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
            delivered += items.stream().mapToInt(GameItem::getCount).sum();
            return new InventoryAddResult(
                    items.stream()
                            .map(item ->
                                    new InventoryAddResult.Entry(
                                            item.getItemId(),
                                            item.getCount(),
                                            item.getCount(),
                                            InventoryAddResult.Status.ADDED))
                            .toList());
        }
    }
}
