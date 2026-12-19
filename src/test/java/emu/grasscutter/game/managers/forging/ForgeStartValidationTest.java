package emu.grasscutter.game.managers.forging;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ForgeData;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ForgeStartReqOuterClass.ForgeStartReq;
import emu.grasscutter.net.proto.ForgeStartRspOuterClass.ForgeStartRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class ForgeStartValidationTest {
    private static final int RECIPE = 981001;
    private TestPlayer player;
    private ForgingManager manager;
    private ForgeData original;

    @BeforeEach
    void setUp() {
        original = GameData.getForgeDataMap().get(RECIPE);
        player = new TestPlayer();
        manager = new ForgingManager(player);
    }

    @AfterEach
    void restore() {
        if (original == null) GameData.getForgeDataMap().remove(RECIPE);
        else GameData.getForgeDataMap().put(RECIPE, original);
    }

    @Test
    void enforcesAuthoredBatchSizeBeforeCharging() throws Exception {
        register(true);
        for (int count : new int[] {0, 6, -1}) {
            assertEquals(Retcode.RET_FORGE_QUEUE_CAPACITY_VALUE, start(count));
        }
        assertEquals(0, player.inventory.paidCount);
        assertEquals(100, player.points);
        assertTrue(player.getActiveForges().isEmpty());

        assertEquals(Retcode.RET_SUCC_VALUE, start(5));
        assertEquals(5, player.inventory.paidCount);
        assertEquals(85, player.points);
        assertEquals(5, player.getActiveForges().getFirst().getCount());
    }

    @Test
    void aLearnedBlueprintStillNeedsTheAuthoredAdventureRank() throws Exception {
        register(false);
        assertEquals(Retcode.RET_FORGE_IS_LOCKED_VALUE, start(1));
        assertTrue(manager.unlockForgingBlueprint(RECIPE));
        player.rank = 9;
        assertEquals(Retcode.RET_FORGE_IS_LOCKED_VALUE, start(1));
        assertEquals(0, player.inventory.paidCount);

        player.rank = 15;
        assertEquals(Retcode.RET_SUCC_VALUE, start(1));
        assertEquals(1, player.inventory.paidCount);
    }

    private void register(boolean defaultShow) {
        var recipe =
                new Gson()
                        .fromJson(
                                """
                                {"id":981001,"queueNum":5,"forgePoint":3,"playerLevel":10,
                                "forgeTime":120,"materialItems":[{"id":101001,"count":2}],"isDefaultShow":%s}
                                """
                                        .formatted(defaultShow),
                                ForgeData.class);
        GameData.getForgeDataMap().put(RECIPE, recipe);
    }

    private int start(int count) throws Exception {
        player.sent.clear();
        manager.handleForgeStartReq(
                ForgeStartReq.newBuilder().setForgeId(RECIPE).setForgeCount(count).build());
        var response = player.sent.getLast();
        assertEquals(PacketOpcodes.ForgeStartRsp, response.getOpcode());
        return ForgeStartRsp.parseFrom(response.getData()).getRetcode();
    }

    private static class TestPlayer extends Player {
        final List<BasePacket> sent = new ArrayList<>();
        final TestInventory inventory = new TestInventory(this);
        int rank = 15;
        int points = 100;

        @Override
        public int getLevel() {
            return rank;
        }

        @Override
        public int getForgePoints() {
            return points;
        }

        @Override
        public boolean setForgePoints(int value) {
            points = value;
            return true;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            sent.add(packet);
        }
    }

    private static class TestInventory extends Inventory {
        int paidCount;

        TestInventory(Player player) {
            super(player);
        }

        @Override
        public boolean payItems(Iterable<ItemParamData> costs, int count, ActionReason reason) {
            paidCount += count;
            return true;
        }
    }
}
