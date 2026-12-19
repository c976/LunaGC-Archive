package emu.grasscutter.game.activity;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardData;
import emu.grasscutter.data.excels.activity.ActivityWatcherData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ActivityTakeWatcherRewardReqOuterClass.ActivityTakeWatcherRewardReq;
import emu.grasscutter.net.proto.ActivityTakeWatcherRewardRspOuterClass.ActivityTakeWatcherRewardRsp;
import emu.grasscutter.net.proto.ActivityUpdateWatcherNotifyOuterClass.ActivityUpdateWatcherNotify;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerActivityTakeWatcherRewardReq;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class ActivityWatcherRewardClaimTest {
    private static final int ACTIVITY = 5072;
    private static final int WATCHER = 15072001;
    private static final int REWARD = 3043001;
    private static final Map<Integer, Integer> EXPECTED = Map.of(201, 60, 202, 20000, 104003, 3);
    private final Map<Integer, ItemData> originalItems = new HashMap<>();
    private ActivityWatcherData originalWatcher;
    private RewardData originalReward;
    private RecordingPlayer player;
    private CaptureSession session;
    private RecordingActivity activity;
    private PlayerActivityData.WatcherInfo watcher;

    @BeforeEach
    void setUp() {
        var gson = new Gson();
        originalWatcher =
                GameData.getActivityWatcherDataMap()
                        .put(
                                WATCHER,
                                gson.fromJson(
                                        "{id:15072001,rewardID:3043001,progress:1}",
                                        ActivityWatcherData.class));
        originalReward =
                GameData.getRewardDataMap()
                        .put(
                                REWARD,
                                gson.fromJson(
                                        """
                                        {"rewardId":3043001,"rewardItemList":[{"itemId":201,"itemCount":60},
                                        {"itemId":202,"itemCount":20000},{"itemId":104003,"itemCount":3}]}
                                        """,
                                        RewardData.class));
        for (int id : EXPECTED.keySet()) {
            var type = id == 104003 ? "ITEM_MATERIAL" : "ITEM_VIRTUAL";
            var item =
                    gson.fromJson(
                            "{id:%d,itemType:'%s',materialType:'MATERIAL_NONE',stackLimit:99999}"
                                    .formatted(id, type),
                            ItemData.class);
            originalItems.put(id, GameData.getItemDataMap().put(id, item));
        }
        player = new RecordingPlayer();
        player.setUid(991891);
        session = new CaptureSession(player);
        watcher = PlayerActivityData.WatcherInfo.of().watcherId(WATCHER).totalProgress(1).build();
        activity = new RecordingActivity(player, watcher);
        player.getActivityManager().getPlayerActivityDataMap().put(ACTIVITY, activity);
    }

    @AfterEach
    void restore() {
        if (originalWatcher == null) GameData.getActivityWatcherDataMap().remove(WATCHER);
        else GameData.getActivityWatcherDataMap().put(WATCHER, originalWatcher);
        if (originalReward == null) GameData.getRewardDataMap().remove(REWARD);
        else GameData.getRewardDataMap().put(REWARD, originalReward);
        originalItems.forEach((id, item) -> {
            if (item == null) GameData.getItemDataMap().remove(id.intValue());
            else GameData.getItemDataMap().put(id.intValue(), item);
        });
    }

    @Test
    void refusesUnfinishedOrClosedWatcherAndHonorsOldTakenState() throws Exception {
        watcher.setTotalProgress(0); // An older record can be missing its required count.
        assertEquals(
                Retcode.RET_ACTIVITY_WATCHER_REWARD_NOT_FINISHED.getNumber(), claim().getRetcode());
        watcher.setCurProgress(1);
        player.open = false;
        assertEquals(Retcode.RET_ACTIVITY_CLOSE.getNumber(), claim().getRetcode());
        player.open = true;
        watcher.setTakenReward(true); // A saved claim remains consumed after reloading.
        assertEquals(Retcode.RET_ACTIVITY_WATCHER_REWARD_TAKEN.getNumber(), claim().getRetcode());
        assertEquals(0, player.inventory.attempts);
        assertEquals(0, activity.saves);
    }

    @Test
    void inventoryRefusalLeavesTheAuthoredRewardAvailableForRetry() throws Exception {
        watcher.setCurProgress(1);
        player.inventory.full = true;
        assertEquals(Retcode.RET_PACK_EXCEED_MAX_WEIGHT.getNumber(), claim().getRetcode());
        assertFalse(watcher.isTakenReward());
        assertEquals(0, activity.saves);
        assertTrue(player.inventory.received.isEmpty());

        player.inventory.full = false;
        var response = claim();
        assertEquals(Retcode.RET_SUCC.getNumber(), response.getRetcode());
        assertEquals(ACTIVITY, response.getActivityId());
        assertEquals(WATCHER, response.getWatcherId());
        assertEquals(EXPECTED, player.inventory.received);
        assertEquals(1, activity.saves);
        assertTrue(watcher.isTakenReward());
        var notification =
                player.packets.stream()
                        .filter(packet ->
                                packet.getOpcode() == PacketOpcodes.ActivityUpdateWatcherNotify)
                        .findFirst()
                        .orElseThrow();
        assertTrue(
                ActivityUpdateWatcherNotify.parseFrom(notification.getData())
                        .getWatcherInfo()
                        .getIsTakenReward());
        assertEquals(Retcode.RET_ACTIVITY_WATCHER_REWARD_TAKEN.getNumber(), claim().getRetcode());
        assertEquals(2, player.inventory.attempts);
    }

    @Test
    void anotherClaimCannotGrantWhileTheSameWatcherIsBeingPaid() throws Exception {
        watcher.setCurProgress(1);
        player.inventory.duringGrant =
                () -> assertEquals(Retcode.RET_FAIL, activity.takeWatcherReward(WATCHER));
        assertEquals(Retcode.RET_SUCC.getNumber(), claim().getRetcode());
        assertEquals(1, player.inventory.attempts);
        assertEquals(EXPECTED, player.inventory.received);
    }

    private ActivityTakeWatcherRewardRsp claim() throws Exception {
        new HandlerActivityTakeWatcherRewardReq()
                .handle(
                        session,
                        new byte[0],
                        ActivityTakeWatcherRewardReq.newBuilder()
                                .setActivityId(ACTIVITY)
                                .setWatcherId(WATCHER)
                                .build()
                                .toByteArray());
        var packet = session.responses.getLast();
        assertEquals(PacketOpcodes.ActivityTakeWatcherRewardRsp, packet.getOpcode());
        return ActivityTakeWatcherRewardRsp.parseFrom(packet.getData());
    }

    private static final class RecordingActivity extends PlayerActivityData {
        int saves;

        RecordingActivity(Player player, WatcherInfo watcher) {
            super(null, player.getUid(), ACTIVITY, Map.of(WATCHER, watcher), null, player, null);
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class RecordingPlayer extends Player {
        final List<BasePacket> packets = new ArrayList<>();
        final RecordingInventory inventory = new RecordingInventory(this);
        boolean open = true;
        final ActivityManager activities =
                new ActivityManager(this) {
                    @Override
                    public boolean isActivityOpen(int id) {
                        return open && id == ACTIVITY;
                    }
                };

        @Override
        public ActivityManager getActivityManager() {
            return activities;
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

    private static final class RecordingInventory extends Inventory {
        final Map<Integer, Integer> received = new HashMap<>();
        int attempts;
        boolean full;
        Runnable duringGrant = () -> {};

        RecordingInventory(Player player) {
            super(player);
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
            assertEquals(ActionReason.ActivityWatcher, reason);
            attempts++;
            duringGrant.run();
            if (full)
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
            var result = new ArrayList<InventoryAddResult.Entry>();
            for (var item : items) {
                received.merge(item.getItemId(), item.getCount(), Integer::sum);
                result.add(
                        new InventoryAddResult.Entry(
                                item.getItemId(),
                                item.getCount(),
                                item.getCount(),
                                InventoryAddResult.Status.ADDED));
            }
            return new InventoryAddResult(result);
        }
    }

    private static final class CaptureSession extends GameSession {
        final List<BasePacket> responses = new ArrayList<>();
        final Player player;

        CaptureSession(Player player) {
            super(null);
            this.player = player;
        }

        @Override
        public Player getPlayer() {
            return player;
        }

        @Override
        public void send(BasePacket packet) {
            responses.add(packet);
        }
    }
}
