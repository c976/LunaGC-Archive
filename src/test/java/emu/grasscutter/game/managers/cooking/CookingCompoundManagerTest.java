package emu.grasscutter.game.managers.cooking;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.CompoundData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.PlayerCompoundMaterialReqOuterClass.PlayerCompoundMaterialReq;
import emu.grasscutter.net.proto.PlayerCompoundMaterialRspOuterClass.PlayerCompoundMaterialRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeCompoundOutputReqOuterClass.TakeCompoundOutputReq;
import emu.grasscutter.net.proto.TakeCompoundOutputRspOuterClass.TakeCompoundOutputRsp;
import emu.grasscutter.utils.Utils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class CookingCompoundManagerTest {
    private static final int COMPOUND = 991850;
    private static final int OUTPUT = 991851;
    private TestPlayer player;
    private CompoundData previousCompound;
    private ItemData previousOutput;

    @BeforeEach
    void setUp() {
        var gson = new Gson();
        previousCompound =
                GameData.getCompoundDataMap()
                        .put(
                                COMPOUND,
                                gson.fromJson(
                                        """
                                        {"id":991850,"isDefaultUnlocked":true,"groupID":1,"costTime":1000,"queueSize":99,
                                        "inputVec":[{"id":100017,"count":1},{}],"outputVec":[{"id":991851,"count":2},{}]}
                                        """,
                                        CompoundData.class));
        previousOutput =
                GameData.getItemDataMap()
                        .put(
                                OUTPUT,
                                gson.fromJson(
                                        """
                                        {"id":991851,"itemType":"ITEM_MATERIAL","materialType":"MATERIAL_FOOD","stackLimit":1000}
                                        """,
                                        ItemData.class));
        CookingCompoundManager.initialize();
        player = new TestPlayer();
    }

    @AfterEach
    void restore() {
        if (previousCompound == null) GameData.getCompoundDataMap().remove(COMPOUND);
        else GameData.getCompoundDataMap().put(COMPOUND, previousCompound);
        if (previousOutput == null) GameData.getItemDataMap().remove(OUTPUT);
        else GameData.getItemDataMap().put(OUTPUT, previousOutput);
        CookingCompoundManager.initialize();
    }

    @Test
    void fullBagKeepsFinishedOutputAndRetryPreservesTheRemainingProduction() throws Exception {
        int now = Utils.getCurrentSeconds();
        var queue = new ActiveCookCompoundData(COMPOUND, 1000, 4, now - 2500);
        player.getActiveCookCompounds().put(COMPOUND, queue);
        player.inventory.full = true;

        var refused = take();
        assertEquals(Retcode.RET_ITEM_EXCEED_LIMIT_VALUE, refused.getRetcode());
        assertEquals(0, refused.getItemListCount());
        assertSame(queue, player.getActiveCookCompounds().get(COMPOUND));
        assertEquals(4, queue.getTotalCount());
        assertEquals(2, queue.getOutputCount(now));

        player.inventory.full = false;
        var received = take();
        assertEquals(Retcode.RET_SUCC_VALUE, received.getRetcode());
        assertEquals(OUTPUT, received.getItemList(0).getItemId());
        assertEquals(4, received.getItemList(0).getCount());
        assertEquals(4, player.inventory.received);
        assertEquals(2, queue.getTotalCount());
        assertEquals(0, queue.getOutputCount(now));
        assertEquals(Retcode.RET_COMPOUND_NOT_FINISH_VALUE, take().getRetcode());
        assertEquals(4, player.inventory.received);
    }

    @Test
    void queueLimitAppliesBeforeChargingForBothNewAndExistingQueues() throws Exception {
        assertEquals(Retcode.RET_COMPOUND_QUEUE_FULL_VALUE, start(100).getRetcode());
        assertTrue(player.getActiveCookCompounds().isEmpty());
        assertEquals(0, player.inventory.paid);

        assertEquals(Retcode.RET_SUCC_VALUE, start(99).getRetcode());
        assertEquals(99, player.getActiveCookCompounds().get(COMPOUND).getTotalCount());
        assertEquals(Retcode.RET_COMPOUND_QUEUE_FULL_VALUE, start(Integer.MAX_VALUE).getRetcode());
        assertEquals(99, player.getActiveCookCompounds().get(COMPOUND).getTotalCount());
        assertEquals(99, player.inventory.paid);
    }

    @Test
    void queueDataReportsFinishedAsOutputAndUnfinishedAsWaiting() throws Exception {
        int now = Utils.getCurrentSeconds();
        player.getActiveCookCompounds()
                .put(COMPOUND, new ActiveCookCompoundData(COMPOUND, 1000, 2, now - 1500));

        var queue = start(2).getCompoundQueData();
        assertEquals(COMPOUND, queue.getCompoundId());
        assertEquals(1, queue.getOutputCount());
        assertEquals(3, queue.getWaitCount());
    }

    private TakeCompoundOutputRsp take() throws Exception {
        player.compounds.handleTakeCompoundOutputReq(
                TakeCompoundOutputReq.newBuilder().setCompoundId(COMPOUND).build());
        return TakeCompoundOutputRsp.parseFrom(
                player.lastPacket(PacketOpcodes.TakeCompoundOutputRsp));
    }

    private PlayerCompoundMaterialRsp start(int count) throws Exception {
        player.compounds.handlePlayerCompoundMaterialReq(
                PlayerCompoundMaterialReq.newBuilder()
                        .setCompoundId(COMPOUND)
                        .setCount(count)
                        .build());
        return PlayerCompoundMaterialRsp.parseFrom(
                player.lastPacket(PacketOpcodes.PlayerCompoundMaterialRsp));
    }

    private static final class TestPlayer extends Player {
        private final List<BasePacket> packets = new ArrayList<>();
        private final TestInventory inventory = new TestInventory(this);
        private final CookingCompoundManager compounds = new CookingCompoundManager(this);

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }

        @Override
        public void save() {}

        byte[] lastPacket(int opcode) {
            return packets.reversed().stream()
                    .filter(packet -> packet.getOpcode() == opcode)
                    .findFirst()
                    .orElseThrow()
                    .getData();
        }
    }

    private static final class TestInventory extends Inventory {
        private boolean full;
        private int paid;
        private int received;

        TestInventory(Player player) {
            super(player);
        }

        @Override
        public boolean payItems(Iterable<ItemParamData> costs, int quantity) {
            paid += quantity;
            return true;
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
            if (full)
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
