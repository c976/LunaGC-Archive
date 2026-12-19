package emu.grasscutter.server.packet.recv;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardPreviewData;
import emu.grasscutter.game.dailytask.DailyTask;
import emu.grasscutter.game.dailytask.DailyTaskManager;
import emu.grasscutter.game.expedition.ExpeditionRewardDataList;
import emu.grasscutter.game.expedition.ExpeditionSystem;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.inventory.InventoryAddResult.Status;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarExpeditionCallBackReqOuterClass.AvatarExpeditionCallBackReq;
import emu.grasscutter.net.proto.AvatarExpeditionCallBackRspOuterClass.AvatarExpeditionCallBackRsp;
import emu.grasscutter.net.proto.AvatarExpeditionGetRewardReqOuterClass.AvatarExpeditionGetRewardReq;
import emu.grasscutter.net.proto.AvatarExpeditionGetRewardRspOuterClass.AvatarExpeditionGetRewardRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeDailyTaskScoreRewardReq._TakeDailyTaskScoreRewardReq;
import emu.grasscutter.net.proto.TakeDailyTaskScoreRewardRsp._TakeDailyTaskScoreRewardRsp;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.utils.GameDay;
import emu.grasscutter.utils.Utils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import sun.misc.Unsafe;

@ExtendWith(ServerResourceFixture.class)
class TimedRewardClaimsTest {
    private static final int ITEM = 981051;
    private static final int SCORE_REWARD = 981052;
    private static final Gson GSON = new Gson();
    private final List<BasePacket> sent = new ArrayList<>();
    private TestPlayer player;
    private GameSession session;

    @BeforeEach
    void setUp() {
        var item =
                GSON.fromJson(
                        """
                        {"id":981051,"itemType":"ITEM_MATERIAL","materialType":"MATERIAL_EXCHANGE","stackLimit":999}
                        """,
                        ItemData.class);
        GameData.getItemDataMap().put(ITEM, item);
        player = new TestPlayer();
        session =
                new GameSession(null) {
                    @Override
                    public void send(BasePacket packet) {
                        sent.add(packet);
                    }
                };
        session.setPlayer(player);
    }

    @AfterEach
    void clearFixtures() {
        GameData.getItemDataMap().remove(ITEM);
        GameData.getRewardPreviewDataMap().remove(SCORE_REWARD);
    }

    @Test
    void claimAllKeepsRejectedAndUnconfiguredRewardsPending() throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        player.server = (GameServer) ((Unsafe) field.get(null)).allocateInstance(GameServer.class);
        var expeditionField = GameServer.class.getDeclaredField("expeditionSystem");
        expeditionField.setAccessible(true);
        var system = new ExpeditionSystem(player.server);
        expeditionField.set(player.server, system);
        system.getExpeditionRewardDataList().clear();
        system.getExpeditionRewardDataList()
                .put(
                        101,
                        List.of(
                                GSON.fromJson(
                                        """
                                        {"hourTime":4,"expeditionRewardData":[{"itemId":981051,"minCount":2,"maxCount":2}]}
                                        """,
                                        ExpeditionRewardDataList.class)));
        player.addExpeditionInfo(11, 101, 4, Utils.getCurrentSeconds() - 16_000);
        player.addExpeditionInfo(22, 999, 4, Utils.getCurrentSeconds() - 16_000);

        var blocked = claimExpeditions();
        assertEquals(Retcode.RET_ITEM_EXCEED_LIMIT_VALUE, blocked.getRetcode());
        assertEquals(0, blocked.getExpeditionRewardListCount());
        assertEquals(2, blocked.getExpeditionInfoMapCount());
        assertEquals(2, player.getExpeditionInfo(11).getState());
        assertEquals(0, player.inventory.delivered);

        player.inventory.accept = true;
        var paid = claimExpeditions();
        assertEquals(Retcode.RET_SUCC_VALUE, paid.getRetcode());
        assertTrue(
                paid.getExpeditionRewardListList().stream()
                        .anyMatch(reward ->
                                reward.getBasicInfo().getAvatarGuid() == 11
                                        && reward.getItemListCount() == 1));
        assertEquals(6, player.inventory.delivered);
        assertNull(player.getExpeditionInfo(11));
        // Missing payout data must not erase a completed assignment.
        assertEquals(2, player.getExpeditionInfo(22).getState());
        assertEquals(1, paid.getExpeditionRewardListCount());
        assertEquals(
                Retcode.RET_AVATAR_EXPEDITION_NO_AVATAR_CAN_TAKE_REWARD_VALUE,
                claimExpeditions().getRetcode());
        assertEquals(6, player.inventory.delivered);
    }

    @Test
    void delayedRecallLeavesTheRecentlyCompletedAssignmentForClaim() throws Exception {
        int now = Utils.getCurrentSeconds();
        player.addExpeditionInfo(11, 101, 4, now - 16_000);
        player.addExpeditionInfo(22, 102, 4, now);
        var request = AvatarExpeditionCallBackReq.newBuilder().addAvatarGuid(11).addAvatarGuid(22);
        new HandlerAvatarExpeditionCallBackReq()
                .handle(session, null, request.build().toByteArray());
        var response = AvatarExpeditionCallBackRsp.parseFrom(sent.getFirst().getData());
        assertEquals(Retcode.RET_SUCC_VALUE, response.getRetcode());
        assertEquals(1, response.getExpeditionInfoMapCount());
        assertEquals(2, response.getExpeditionInfoMapOrThrow(11).getStateValue());
        assertEquals(2, player.getExpeditionInfo(11).getState());
        assertNull(player.getExpeditionInfo(22));
    }

    @Test
    void dailyCommissionBonusRetriesAndAcknowledgesAnAlreadyPaidClaim() throws Exception {
        GameData.getRewardPreviewDataMap()
                .put(
                        SCORE_REWARD,
                        GSON.fromJson(
                                """
                                {"id":981052,"previewItemsArray":[{"id":107004,"count":0},{"id":981051,"count":2}]}
                                """,
                                RewardPreviewData.class));
        for (int i = 0; i < 4; i++) {
            player.daily.getDailyTasks().add(GSON.fromJson("{\"finished\":true}", DailyTask.class));
        }
        var generationDate = DailyTaskManager.class.getDeclaredField("lastGenerationDate");
        generationDate.setAccessible(true);
        generationDate.setInt(player.daily, GameDay.dateKey(Utils.getCurrentSeconds()));

        var blocked = claimDailyBonus();
        assertEquals(Retcode.RET_FAIL_VALUE, blocked.getRetcode());
        assertEquals(0, blocked.getItemListCount());
        assertFalse(player.daily.isScoreRewardTaken());

        player.inventory.accept = true;
        var paid = claimDailyBonus();
        assertEquals(Retcode.RET_SUCC_VALUE, paid.getRetcode());
        assertEquals(1, paid.getItemListCount());
        assertEquals(2, paid.getItemList(0).getCount());
        assertTrue(player.daily.isScoreRewardTaken());
        assertEquals(Retcode.RET_SUCC_VALUE, claimDailyBonus().getRetcode());
        generationDate.setInt(player.daily, 20200101);
        assertEquals(Retcode.RET_DAILY_TASK_NOT_FINISH_VALUE, claimDailyBonus().getRetcode());
        assertEquals(2, player.inventory.delivered);
    }

    private AvatarExpeditionGetRewardRsp claimExpeditions() throws Exception {
        sent.clear();
        new HandlerAvatarExpeditionGetRewardReq()
                .handle(
                        session,
                        null,
                        AvatarExpeditionGetRewardReq.newBuilder()
                                .setIsClaimAll(true)
                                .build()
                                .toByteArray());
        assertEquals(PacketOpcodes.AvatarExpeditionGetRewardRsp, sent.getFirst().getOpcode());
        return AvatarExpeditionGetRewardRsp.parseFrom(sent.getFirst().getData());
    }

    private _TakeDailyTaskScoreRewardRsp claimDailyBonus() throws Exception {
        sent.clear();
        new HandlerTakeDailyTaskScoreRewardReq()
                .handle(
                        session,
                        null,
                        _TakeDailyTaskScoreRewardReq.getDefaultInstance().toByteArray());
        assertEquals(PacketOpcodes.TakeDailyTaskScoreRewardRsp, sent.getFirst().getOpcode());
        return _TakeDailyTaskScoreRewardRsp.parseFrom(sent.getFirst().getData());
    }

    private static class TestPlayer extends Player {
        GameServer server;
        final TestInventory inventory = new TestInventory(this);
        final DailyTaskManager daily =
                new DailyTaskManager(this) {
                    @Override
                    public int getScoreRewardId() {
                        return SCORE_REWARD;
                    }

                    @Override
                    public void save() {}

                    @Override
                    public void syncAll() {}
                };

        @Override
        public GameServer getServer() {
            return server;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public DailyTaskManager getDailyTaskManager() {
            return daily;
        }

        @Override
        public int getExpeditionLimit() {
            return 2;
        }

        @Override
        public void save() {}
    }

    private static class TestInventory extends Inventory {
        boolean accept;
        int delivered;

        TestInventory(Player player) {
            super(player);
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
            if (!accept) return InventoryAddResult.rejected(items, Status.CAPACITY_FULL);
            delivered += items.stream().mapToInt(GameItem::getCount).sum();
            return new InventoryAddResult(
                    items.stream()
                            .map(item ->
                                    new InventoryAddResult.Entry(
                                            item.getItemId(),
                                            item.getCount(),
                                            item.getCount(),
                                            Status.ADDED))
                            .toList());
        }
    }
}
