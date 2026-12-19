package emu.grasscutter.game.managers.forging;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ForgeData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.battlepass.BattlePassManager;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ForgeQueueManipulateReqOuterClass.ForgeQueueManipulateReq;
import emu.grasscutter.net.proto.ForgeQueueManipulateRspOuterClass.ForgeQueueManipulateRsp;
import emu.grasscutter.net.proto.ForgeQueueManipulateTypeOuterClass.ForgeQueueManipulateType;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto._TakeAllForgeOutputRspOuterClass._TakeAllForgeOutputRsp;
import emu.grasscutter.utils.Utils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class ForgeOutputClaimTest {
    private static final int FIRST_ITEM = 991962;
    private static final int SECOND_ITEM = 991963;
    private static final int FIRST_FORGE = 991964;
    private static final int SECOND_FORGE = 991965;
    private static final int FORGE_SECONDS = 3600;
    private static final Gson GSON = new Gson();

    private final Map<Integer, ItemData> oldItems = new HashMap<>();
    private final Map<Integer, ForgeData> oldForges = new HashMap<>();
    private RecordingPlayer player;

    @BeforeEach
    void setup() {
        player = new RecordingPlayer();
        configure(FIRST_FORGE, FIRST_ITEM);
        configure(SECOND_FORGE, SECOND_ITEM);
    }

    @AfterEach
    void restoreResources() {
        oldItems.forEach((id, previous) -> {
            if (previous == null) GameData.getItemDataMap().remove(id.intValue());
            else GameData.getItemDataMap().put(id.intValue(), previous);
        });
        oldForges.forEach((id, previous) -> {
            if (previous == null) GameData.getForgeDataMap().remove(id.intValue());
            else GameData.getForgeDataMap().put(id.intValue(), previous);
        });
    }

    @Test
    void singleClaimKeepsTheQueueUntilTheFinishedOutputFits() throws Exception {
        var stock = stock(FIRST_ITEM, 9);
        var forge = begunForge(FIRST_FORGE, 2);
        var refused = claimFirst();

        assertEquals(Retcode.RET_FORGE_OUTPUT_STACK_LIMIT.getNumber(), refused.getRetcode());
        assertTrue(refused.getOutputItemListList().isEmpty());
        assertEquals(List.of(forge), player.getActiveForges());
        assertEquals(9, stock.getCount());
        assertEquals(0, player.forged);

        stock.setCount(8);
        var accepted = claimFirst();
        assertEquals(Retcode.RET_SUCC.getNumber(), accepted.getRetcode());
        assertEquals(FIRST_ITEM, accepted.getOutputItemList(0).getItemId());
        assertEquals(2, accepted.getOutputItemList(0).getCount());
        assertEquals(10, stock.getCount());
        assertEquals(1, player.forged);
        assertEquals(1, player.getActiveForges().size());
        var remaining = player.getActiveForges().getFirst();
        assertEquals(1, remaining.getCount());
        assertEquals(forge.getStartTime() + FORGE_SECONDS, remaining.getStartTime());
    }

    @Test
    void takeAllReportsOnlyReceivedItemsAndKeepsRejectedQueuesForRetry() throws Exception {
        var blocked = stock(FIRST_ITEM, 10);
        var accepted = stock(SECOND_ITEM, 6);
        var waitingQueue = begunForge(FIRST_FORGE, 1);
        begunForge(SECOND_FORGE, 1);

        var partial = claimAll();
        assertEquals(Retcode.RET_SUCC.getNumber(), partial.getRetcode());
        assertEquals(1, partial.getOutputItemListCount());
        assertEquals(SECOND_ITEM, partial.getOutputItemList(0).getItemId());
        assertEquals(List.of(waitingQueue), player.getActiveForges());
        assertEquals(8, accepted.getCount());
        assertEquals(1, player.forged);

        var refused = claimAll();
        assertEquals(Retcode.RET_FORGE_OUTPUT_STACK_LIMIT.getNumber(), refused.getRetcode());
        assertTrue(refused.getOutputItemListList().isEmpty());
        assertEquals(List.of(waitingQueue), player.getActiveForges());
        assertEquals(1, player.forged);

        blocked.setCount(8);
        var retry = claimAll();
        assertEquals(Retcode.RET_SUCC.getNumber(), retry.getRetcode());
        assertEquals(1, retry.getOutputItemListCount());
        assertEquals(FIRST_ITEM, retry.getOutputItemList(0).getItemId());
        assertTrue(player.getActiveForges().isEmpty());
        assertEquals(10, blocked.getCount());
        assertEquals(8, accepted.getCount());
        assertEquals(2, player.forged);
    }

    private void configure(int forgeId, int itemId) {
        var item =
                GSON.fromJson(
                        "{id:%d,itemType:ITEM_MATERIAL,materialType:MATERIAL_NONE,stackLimit:10}"
                                .formatted(itemId),
                        ItemData.class);
        oldItems.put(itemId, GameData.getItemDataMap().put(itemId, item));
        var forge =
                GSON.fromJson(
                        "{id:%d,resultItemId:%d,resultItemCount:2,forgeTime:%d}"
                                .formatted(forgeId, itemId, FORGE_SECONDS),
                        ForgeData.class);
        oldForges.put(forgeId, GameData.getForgeDataMap().put(forgeId, forge));
    }

    private GameItem stock(int itemId, int count) {
        var item =
                new GameItem(GameData.getItemDataMap().get(itemId), count) {
                    @Override
                    public void save() {}
                };
        player.getInventory().getInventoryTab(ItemType.ITEM_MATERIAL).onAddItem(item);
        return item;
    }

    private ActiveForgeData begunForge(int forgeId, int count) {
        var forge = new ActiveForgeData();
        forge.setForgeId(forgeId);
        forge.setCount(count);
        forge.setForgeTime(FORGE_SECONDS);
        forge.setStartTime(Utils.getCurrentSeconds() - FORGE_SECONDS - 30);
        player.getActiveForges().add(forge);
        return forge;
    }

    private ForgeQueueManipulateRsp claimFirst() throws Exception {
        player.packets.clear();
        player.getForgingManager()
                .handleForgeQueueManipulateReq(
                        ForgeQueueManipulateReq.newBuilder()
                                .setForgeQueueId(1)
                                .setManipulateType(
                                        ForgeQueueManipulateType
                                                .ForgeQueueManipulateType_RECEIVE_OUTPUT)
                                .build());
        return ForgeQueueManipulateRsp.parseFrom(
                player.response(PacketOpcodes.ForgeQueueManipulateRsp).getData());
    }

    private _TakeAllForgeOutputRsp claimAll() throws Exception {
        player.packets.clear();
        player.getForgingManager().handleTakeAllForgeOutputReq();
        return _TakeAllForgeOutputRsp.parseFrom(
                player.response(PacketOpcodes._TakeAllForgeOutputRsp).getData());
    }

    private static final class RecordingPlayer extends Player {
        private final List<BasePacket> packets = new ArrayList<>();
        private int forged;
        private final BattlePassManager battlePass =
                new BattlePassManager(this) {
                    @Override
                    public void triggerMission(WatcherTriggerType type, int param, int progress) {
                        if (type == WatcherTriggerType.TRIGGER_DO_FORGE) forged += progress;
                    }
                };

        @Override
        public BattlePassManager getBattlePassManager() {
            return battlePass;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }

        @Override
        public void save() {}

        private BasePacket response(int opcode) {
            return packets.stream()
                    .filter(packet -> packet.getOpcode() == opcode)
                    .findFirst()
                    .orElseThrow();
        }
    }
}
