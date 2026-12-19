package emu.grasscutter.game.activity;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardData;
import emu.grasscutter.game.activity.trialavatar.TrialAvatarActivityHandler;
import emu.grasscutter.game.activity.trialavatar.TrialAvatarPlayerData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.ActivityType;
import emu.grasscutter.net.packet.BasePacket;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class TrialAvatarRewardClaimTest {
    private static final int TRIAL = 991355;
    private static final int REWARD = 991356;
    private static final int ITEM = 991357;

    @Test
    void firstClearRewardRequiresAPassAndCanBeRetriedAfterInventoryRefusal() {
        var handler = new TrialAvatarActivityHandler();
        var player = new TestPlayer(handler);
        var itemData =
                new Gson()
                        .fromJson(
                                """
                                {"id":991357,"itemType":"ITEM_MATERIAL","stackLimit":999}
                                """,
                                ItemData.class);
        var reward = new RewardData();
        reward.rewardId = REWARD;
        reward.rewardItemList = List.of(new ItemParamData(ITEM, 2));
        var previousItem = GameData.getItemDataMap().put(ITEM, itemData);
        var previousReward = GameData.getRewardDataMap().put(REWARD, reward);
        try {
            var trial =
                    TrialAvatarPlayerData.of()
                            .rewardInfoList(
                                    List.of(
                                            TrialAvatarPlayerData.RewardInfoItem.create(
                                                    TRIAL, REWARD)))
                            .build();
            player.activity.setDetail(trial);
            assertFalse(handler.getReward(player, TRIAL));
            assertEquals(0, player.inventory.attempts);

            trial.getRewardInfo(TRIAL).setPassedDungeon(true);
            player.activity.setDetail(trial);
            player.inventory.refuse = true;
            assertFalse(handler.getReward(player, TRIAL));
            assertFalse(
                    handler.getTrialAvatarPlayerData(player.activity)
                            .getRewardInfo(TRIAL)
                            .isReceivedReward());
            assertEquals(0, player.activity.saves);

            player.inventory.refuse = false;
            assertTrue(handler.getReward(player, TRIAL));
            assertTrue(
                    handler.getTrialAvatarPlayerData(player.activity)
                            .getRewardInfo(TRIAL)
                            .isReceivedReward());
            assertEquals(2, player.inventory.received);
            assertEquals(1, player.activity.saves);
            assertFalse(handler.getReward(player, TRIAL));
            assertEquals(2, player.inventory.attempts);
            assertEquals(2, player.inventory.received);
        } finally {
            if (previousItem == null) GameData.getItemDataMap().remove(ITEM);
            else GameData.getItemDataMap().put(ITEM, previousItem);
            if (previousReward == null) GameData.getRewardDataMap().remove(REWARD);
            else GameData.getRewardDataMap().put(REWARD, previousReward);
        }
    }

    private static final class TestPlayer extends Player {
        final TestInventory inventory = new TestInventory(this);
        final TestActivity activity;
        final ActivityManager manager;

        TestPlayer(TrialAvatarActivityHandler handler) {
            activity = new TestActivity(this, handler);
            manager =
                    new ActivityManager(this) {
                        @Override
                        public Optional<PlayerActivityData> getPlayerActivityDataByActivityType(
                                ActivityType type) {
                            assertEquals(ActivityType.NEW_ACTIVITY_TRIAL_AVATAR, type);
                            return Optional.of(activity);
                        }
                    };
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public ActivityManager getActivityManager() {
            return manager;
        }

        @Override
        public void sendPacket(BasePacket packet) {}
    }

    private static final class TestActivity extends PlayerActivityData {
        int saves;

        TestActivity(Player player, TrialAvatarActivityHandler handler) {
            super(null, player.getUid(), 5002, Map.of(), null, player, handler);
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class TestInventory extends Inventory {
        boolean refuse;
        int attempts;
        int received;

        TestInventory(Player player) {
            super(player);
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
            assertEquals(ActionReason.TrialAvatarActivityFirstPassReward, reason);
            attempts++;
            if (refuse)
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
            received += items.stream().mapToInt(GameItem::getCount).sum();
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
