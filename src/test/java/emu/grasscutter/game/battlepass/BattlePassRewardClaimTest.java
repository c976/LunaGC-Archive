package emu.grasscutter.game.battlepass;

import static emu.grasscutter.net.proto.BattlePassUnlockStatusOuterClass.BattlePassUnlockStatus.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.GameConstants;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.BattlePassRewardData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BattlePassRewardTagOuterClass.BattlePassRewardTag;
import emu.grasscutter.net.proto.BattlePassRewardTakeOptionOuterClass.BattlePassRewardTakeOption;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeBattlePassRewardReqOuterClass.TakeBattlePassRewardReq;
import emu.grasscutter.net.proto.TakeBattlePassRewardRspOuterClass.TakeBattlePassRewardRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerTakeBattlePassRewardReq;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class BattlePassRewardClaimTest {
    private static final int LEVEL = 30;
    private static final int NORMAL_REWARD = 888010;
    private static final int SELECTABLE_REWARD = 888011;
    private static final int SELECTION = 888012;
    private static final int CHEST = 888013;
    private static final int MATERIAL = 888014;
    private static final int SECOND_MATERIAL = 888015;

    @Test
    void regularRewardCanBeRetriedAfterInventoryRefusal() throws Exception {
        var player = new RecordingPlayer();
        withRewardData(() -> {
            var refused = request(player, option(NORMAL_REWARD, 0));
            assertEquals(Retcode.RET_ITEM_EXCEED_LIMIT_VALUE, refused.getRetcode());
            assertEquals(0, refused.getTakeOptionListCount());
            assertFalse(player.pass.getTakenRewards().containsKey(NORMAL_REWARD));
            assertEquals(0, player.pass.saves);

            player.inventory.accepts = true;
            var option = option(NORMAL_REWARD, 0);
            var accepted = request(player, option, option);
            assertEquals(List.of(option), accepted.getTakeOptionListList());
            assertEquals(1, accepted.getItemListCount());
            assertEquals(1, player.pass.saves);
            assertEquals(2, player.inventory.attempts.size());
        });
    }

    @Test
    void selectableRewardIsGrantedOnceAndAnInvalidRetryPreservesItsReceipt() throws Exception {
        var player = new RecordingPlayer();
        player.pass.setPaid(true);
        player.inventory.accepts = true;
        withRewardData(() -> {
            var selection = option(SELECTABLE_REWARD, 1);
            var accepted = request(player, selection);
            assertEquals(List.of(selection), accepted.getTakeOptionListList());
            assertEquals(2, accepted.getItemListCount());
            var receipt = player.pass.getTakenRewards().get(SELECTABLE_REWARD);
            assertTrue(receipt.isPaid());

            assertEquals(0, request(player, option(SELECTABLE_REWARD, 100)).getItemListCount());
            assertEquals(0, request(player, selection).getItemListCount());
            assertSame(receipt, player.pass.getTakenRewards().get(SELECTABLE_REWARD));
            assertEquals(1, player.inventory.attempts.size());
            assertEquals(1, player.pass.saves);
        });
    }

    @Test
    void selectableRewardsRequireEarnedLevelAndPaidTrackAndGrantAsOneBatch() throws Exception {
        var player = new RecordingPlayer();
        withRewardData(() -> {
            var selection = option(SELECTABLE_REWARD, 1);
            assertEquals(0, request(player, selection).getItemListCount());
            player.pass.setPaid(true);
            player.pass.setLevel(LEVEL - 1);
            assertEquals(0, request(player, selection).getItemListCount());
            assertTrue(player.inventory.attempts.isEmpty());

            player.pass.setLevel(LEVEL);
            var refused = request(player, selection);
            assertEquals(Retcode.RET_ITEM_EXCEED_LIMIT_VALUE, refused.getRetcode());
            assertFalse(player.pass.getTakenRewards().containsKey(SELECTABLE_REWARD));
            assertEquals(List.of(List.of(MATERIAL, SECOND_MATERIAL)), player.inventory.attempts);

            player.inventory.accepts = true;
            assertEquals(2, request(player, selection).getItemListCount());
            assertTrue(player.pass.getTakenRewards().containsKey(SELECTABLE_REWARD));
        });
    }

    @Test
    void selectedRewardScalesWithTheNumberOfChestsAndRejectsOverflow() throws Exception {
        withRewardData(() -> {
            var chest = GameData.getItemDataMap().get(CHEST);
            var items = BattlePassSelectChestHelper.resolveItems(chest, 1, 3);
            assertEquals(
                    List.of(MATERIAL, SECOND_MATERIAL),
                    items.stream().map(GameItem::getItemId).toList());
            assertEquals(List.of(6, 9), items.stream().map(GameItem::getCount).toList());
            assertThrows(
                    ArithmeticException.class,
                    () -> BattlePassSelectChestHelper.resolveItems(chest, 1, Integer.MAX_VALUE));
        });
    }

    @Test
    void missionPointsStopAtMaximumLevelAndKeepRemainderBelowIt() {
        var pass = new RecordingPlayer().pass;
        int perLevel = GameConstants.BATTLE_PASS_POINT_PER_LEVEL;
        int maxLevel = GameConstants.BATTLE_PASS_MAX_LEVEL;

        pass.setLevel(maxLevel - 3);
        pass.addPointsDirectly(perLevel + 80, true);
        assertEquals(maxLevel - 2, pass.getLevel());
        assertEquals(80, pass.getPoint());

        pass.addPointsDirectly(perLevel * 3, false);
        assertEquals(maxLevel, pass.getLevel());
        assertEquals(0, pass.getPoint());
        pass.addPointsDirectly(perLevel, false);
        assertEquals(maxLevel, pass.getLevel());
        assertEquals(0, pass.getPoint());
    }

    private static BattlePassRewardTakeOption option(int id, int choice) {
        return BattlePassRewardTakeOption.newBuilder()
                .setOptionIdx(choice)
                .setTag(
                        BattlePassRewardTag.newBuilder()
                                .setLevel(LEVEL)
                                .setRewardId(id)
                                .setUnlockStatus(
                                        id == SELECTABLE_REWARD
                                                ? BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_PAID
                                                : BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_FREE))
                .build();
    }

    private static TakeBattlePassRewardRsp request(
            RecordingPlayer player, BattlePassRewardTakeOption... options) throws Exception {
        player.packets.clear();
        var session =
                new GameSession(null) {
                    @Override
                    public Player getPlayer() {
                        return player;
                    }
                };
        var req =
                TakeBattlePassRewardReq.newBuilder().addAllTakeOptionList(List.of(options)).build();
        new HandlerTakeBattlePassRewardReq().handle(session, new byte[0], req.toByteArray());
        var responses =
                player.packets.stream()
                        .filter(packet ->
                                packet.getOpcode() == PacketOpcodes.TakeBattlePassRewardRsp)
                        .toList();
        assertEquals(1, responses.size());
        return TakeBattlePassRewardRsp.parseFrom(responses.getFirst().getData());
    }

    private static void withRewardData(CheckedRunnable test) throws Exception {
        var gson = new Gson();
        var rewards = GameData.getRewardDataMap();
        var items = GameData.getItemDataMap();
        var schedule = GameData.getBattlePassRewardDataMap();
        var plan =
                gson.fromJson(
                        """
                        {"indexId":1,"level":%d,"freeRewardIdList":[%d],"paidRewardIdList":[%d]}
                        """
                                .formatted(LEVEL, NORMAL_REWARD, SELECTABLE_REWARD),
                        BattlePassRewardData.class);
        var oldPlan = schedule.put(plan.getId(), plan);
        var oldNormal = rewards.put(NORMAL_REWARD, reward(gson, NORMAL_REWARD, MATERIAL));
        var oldSelectable = rewards.put(SELECTABLE_REWARD, reward(gson, SELECTABLE_REWARD, CHEST));
        var oldOption =
                rewards.put(
                        SELECTION,
                        gson.fromJson(
                                """
                                {"rewardId":%d,"rewardItemList":[{"id":%d,"count":2},{"id":%d,"count":3}]}
                                """
                                        .formatted(SELECTION, MATERIAL, SECOND_MATERIAL),
                                RewardData.class));
        var oldChest =
                items.put(
                        CHEST,
                        gson.fromJson(
                                """
                                {"id":%d,"itemType":"ITEM_MATERIAL","materialType":"MATERIAL_SELECTABLE_CHEST",
                                "itemUse":[{"useOp":"ITEM_USE_GRANT_SELECT_REWARD","useParam":["%d"]}]}
                                """
                                        .formatted(CHEST, SELECTION),
                                ItemData.class));
        var oldMaterial = items.put(MATERIAL, material(gson, MATERIAL));
        var oldSecondMaterial = items.put(SECOND_MATERIAL, material(gson, SECOND_MATERIAL));
        try {
            test.run();
        } finally {
            restore(schedule, plan.getId(), oldPlan);
            restore(rewards, NORMAL_REWARD, oldNormal);
            restore(rewards, SELECTABLE_REWARD, oldSelectable);
            restore(rewards, SELECTION, oldOption);
            restore(items, CHEST, oldChest);
            restore(items, MATERIAL, oldMaterial);
            restore(items, SECOND_MATERIAL, oldSecondMaterial);
        }
    }

    private static RewardData reward(Gson gson, int rewardId, int itemId) {
        return gson.fromJson(
                """
                {"rewardId":%d,"rewardItemList":[{"id":%d,"count":1}]}
                """
                        .formatted(rewardId, itemId),
                RewardData.class);
    }

    private static ItemData material(Gson gson, int id) {
        return gson.fromJson(
                """
                {"id":%d,"itemType":"ITEM_MATERIAL","materialType":"MATERIAL_NONE","stackLimit":20}
                """
                        .formatted(id),
                ItemData.class);
    }

    private static <T> void restore(Int2ObjectMap<T> map, int id, T previous) {
        if (previous == null) map.remove(id);
        else map.put(id, previous);
    }

    private interface CheckedRunnable {
        void run() throws Exception;
    }

    private static final class RecordingPlayer extends Player {
        final List<BasePacket> packets = new ArrayList<>();
        final RecordingInventory inventory = new RecordingInventory(this);
        final RecordingPass pass = new RecordingPass(this);

        RecordingPlayer() {
            pass.setLevel(LEVEL);
        }

        @Override
        public BattlePassManager getBattlePassManager() {
            return pass;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }
    }

    private static final class RecordingPass extends BattlePassManager {
        int saves;

        RecordingPass(Player player) {
            super(player);
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class RecordingInventory extends Inventory {
        final List<List<Integer>> attempts = new ArrayList<>();
        boolean accepts;

        RecordingInventory(Player player) {
            super(player);
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
            attempts.add(items.stream().map(GameItem::getItemId).toList());
            if (!accepts) {
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
            }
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
