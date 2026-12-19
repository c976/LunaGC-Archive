package emu.grasscutter.game.managers.forging;

import static emu.grasscutter.net.proto.ForgeQueueManipulateTypeOuterClass.ForgeQueueManipulateType.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ForgeData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ForgeQueueManipulateReqOuterClass.ForgeQueueManipulateReq;
import emu.grasscutter.net.proto.ForgeQueueManipulateRspOuterClass.ForgeQueueManipulateRsp;
import emu.grasscutter.net.proto.ForgeQueueManipulateTypeOuterClass.ForgeQueueManipulateType;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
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
final class ForgeCancellationTest {
    private static final int FORGE = 991936;
    private static final int FIRST_MATERIAL = 991937;
    private static final int SECOND_MATERIAL = 991938;
    private static final int MORA = 202;
    private static final int FORGE_SECONDS = 3600;
    private static final Gson GSON = new Gson();

    private final Map<Integer, ItemData> previousItems = new HashMap<>();
    private ForgeData previousForge;
    private RecordingPlayer player;

    @BeforeEach
    void setUp() {
        putItem(FIRST_MATERIAL, "ITEM_MATERIAL");
        putItem(SECOND_MATERIAL, "ITEM_MATERIAL");
        putItem(MORA, "ITEM_VIRTUAL");
        previousForge =
                GameData.getForgeDataMap()
                        .put(
                                FORGE,
                                recipe(
                                        5,
                                        List.of(
                                                "{id:" + FIRST_MATERIAL + ",count:1}",
                                                "{id:" + SECOND_MATERIAL + ",count:1}",
                                                "{}")));
        player = new RecordingPlayer();
        player.setMora(40);
        player.setForgePoints(299_990);
    }

    @AfterEach
    void restore() {
        if (previousForge == null) GameData.getForgeDataMap().remove(FORGE);
        else GameData.getForgeDataMap().put(FORGE, previousForge);
        previousItems.forEach((id, previous) -> {
            if (previous == null) GameData.getItemDataMap().remove(id.intValue());
            else GameData.getItemDataMap().put(id.intValue(), previous);
        });
    }

    @Test
    void blockedRefundKeepsTheEntireOrderAndCanBeRetried() throws Exception {
        var first = stock(FIRST_MATERIAL, 3);
        var second = stock(SECOND_MATERIAL, 9);
        var forge = addOrder(2, 0);

        var refused = request(1, ForgeQueueManipulateType_STOP_FORGE);
        assertEquals(Retcode.RET_FORGE_OUTPUT_STACK_LIMIT.getNumber(), refused.getRetcode());
        assertTrue(refused.getReturnItemListList().isEmpty());
        assertEquals(List.of(forge), player.getActiveForges());
        assertEquals(3, first.getCount());
        assertEquals(9, second.getCount());
        assertEquals(40, player.getMora());
        assertEquals(299_990, player.getForgePoints());

        second.setCount(8);
        var refund = request(1, ForgeQueueManipulateType_STOP_FORGE);
        assertEquals(Retcode.RET_SUCC.getNumber(), refund.getRetcode());
        var items = new HashMap<Integer, Integer>();
        refund.getReturnItemListList()
                .forEach(item -> items.put(item.getItemId(), item.getCount()));
        assertEquals(Map.of(FIRST_MATERIAL, 2, SECOND_MATERIAL, 2, MORA, 10), items);
        assertTrue(player.getActiveForges().isEmpty());
        assertEquals(5, first.getCount());
        assertEquals(10, second.getCount());
        assertEquals(50, player.getMora());
        assertEquals(300_000, player.getForgePoints());

        assertEquals(
                Retcode.RET_FORGE_QUEUE_NOT_FOUND.getNumber(),
                request(1, ForgeQueueManipulateType_STOP_FORGE).getRetcode());
        assertEquals(50, player.getMora());
        assertEquals(5, first.getCount());
    }

    @Test
    void zeroCostOrderCanBeCancelledWithoutACurrencyDefinition() throws Exception {
        GameData.getForgeDataMap().put(FORGE, recipe(0, List.of("{}")));
        GameData.getItemDataMap().remove(MORA);
        addOrder(1, 0);

        var refund = request(1, ForgeQueueManipulateType_STOP_FORGE);
        assertEquals(Retcode.RET_SUCC.getNumber(), refund.getRetcode());
        assertTrue(refund.getReturnItemListList().isEmpty());
        assertTrue(player.getActiveForges().isEmpty());
        assertEquals(40, player.getMora());
        assertEquals(299_999, player.getForgePoints());
    }

    @Test
    void invalidSlotsAndAlreadyFinishedOrdersAreNotMutated() throws Exception {
        var forge = addOrder(1, FORGE_SECONDS + 1);

        for (var type :
                List.of(
                        ForgeQueueManipulateType_STOP_FORGE,
                        ForgeQueueManipulateType_RECEIVE_OUTPUT)) {
            for (int invalidSlot : new int[] {0, 2, Integer.MIN_VALUE}) {
                var rsp = request(invalidSlot, type);
                assertEquals(Retcode.RET_FORGE_QUEUE_NOT_FOUND.getNumber(), rsp.getRetcode());
                assertEquals(type, rsp.getManipulateType());
                assertTrue(rsp.getOutputItemListList().isEmpty());
                assertTrue(rsp.getReturnItemListList().isEmpty());
            }
        }
        assertNotEquals(
                Retcode.RET_SUCC.getNumber(),
                request(1, ForgeQueueManipulateType_STOP_FORGE).getRetcode());
        assertEquals(List.of(forge), player.getActiveForges());
        assertEquals(40, player.getMora());
        assertEquals(299_990, player.getForgePoints());
    }

    private static ForgeData recipe(int cost, List<String> materials) {
        return GSON.fromJson(
                "{id:%d,scoinCost:%d,forgePoint:9,materialItems:[%s]}"
                        .formatted(FORGE, cost, String.join(",", materials)),
                ForgeData.class);
    }

    private void putItem(int id, String type) {
        var item =
                GSON.fromJson(
                        "{id:%d,itemType:%s,stackLimit:10}".formatted(id, type), ItemData.class);
        previousItems.put(id, GameData.getItemDataMap().put(id, item));
    }

    private GameItem stock(int id, int count) {
        var item =
                new GameItem(GameData.getItemDataMap().get(id), count) {
                    @Override
                    public void save() {}
                };
        player.getInventory().getInventoryTab(ItemType.ITEM_MATERIAL).onAddItem(item);
        return item;
    }

    private ActiveForgeData addOrder(int count, int elapsedSeconds) {
        var forge = new ActiveForgeData();
        forge.setForgeId(FORGE);
        forge.setCount(count);
        forge.setForgeTime(FORGE_SECONDS);
        forge.setStartTime(Utils.getCurrentSeconds() - elapsedSeconds);
        player.getActiveForges().add(forge);
        return forge;
    }

    private ForgeQueueManipulateRsp request(int queueId, ForgeQueueManipulateType type)
            throws Exception {
        player.packets.clear();
        player.getForgingManager()
                .handleForgeQueueManipulateReq(
                        ForgeQueueManipulateReq.newBuilder()
                                .setForgeQueueId(queueId)
                                .setManipulateType(type)
                                .build());
        var packets =
                player.packets.stream()
                        .filter(packet ->
                                packet.getOpcode() == PacketOpcodes.ForgeQueueManipulateRsp)
                        .toList();
        assertEquals(1, packets.size());
        return ForgeQueueManipulateRsp.parseFrom(packets.getFirst().getData());
    }

    private static final class RecordingPlayer extends Player {
        private final List<BasePacket> packets = new ArrayList<>();

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }

        @Override
        public void save() {}
    }
}
