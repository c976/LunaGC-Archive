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
class CookingCompoundRecoveryTest {
    private static final int RECIPE = 991350;
    private static final int PRODUCT = 991351;
    private ItemData previousProduct;
    private CompoundData previousRecipe;

    @BeforeEach
    void installRecipe() {
        var gson = new Gson();
        previousRecipe =
                GameData.getCompoundDataMap()
                        .put(
                                RECIPE,
                                gson.fromJson(
                                        """
                                        {"id":991350,"groupID":1,"isDefaultUnlocked":true,"queueSize":99,"costTime":60,
                                        "inputVec":[{"id":100017,"count":1},{}],
                                        "outputVec":[{"id":991351,"count":1},{}]}
                                        """,
                                        CompoundData.class));
        previousProduct =
                GameData.getItemDataMap()
                        .put(
                                PRODUCT,
                                gson.fromJson(
                                        """
                                        {"id":991351,"itemType":"ITEM_MATERIAL","stackLimit":999}
                                        """,
                                        ItemData.class));
        CookingCompoundManager.initialize();
    }

    @AfterEach
    void restoreRecipe() {
        if (previousRecipe == null) GameData.getCompoundDataMap().remove(RECIPE);
        else GameData.getCompoundDataMap().put(RECIPE, previousRecipe);
        if (previousProduct == null) GameData.getItemDataMap().remove(PRODUCT);
        else GameData.getItemDataMap().put(PRODUCT, previousProduct);
        CookingCompoundManager.initialize();
    }

    @Test
    void newAndExistingQueuesRespectTheConfiguredMaximum() throws Exception {
        var player = new TestPlayer();
        var manager = new CookingCompoundManager(player);

        assertEquals(Retcode.RET_COMPOUND_QUEUE_FULL_VALUE, start(player, manager, 100));
        assertEquals(Retcode.RET_FAIL_VALUE, start(player, manager, 0));
        assertEquals(0, player.inventory.ingredientsSpent);
        assertTrue(player.getActiveCookCompounds().isEmpty());

        assertEquals(0, start(player, manager, 98));
        assertEquals(Retcode.RET_COMPOUND_QUEUE_FULL_VALUE, start(player, manager, 2));
        assertEquals(0, start(player, manager, 1));
        assertEquals(99, player.getActiveCookCompounds().get(RECIPE).getTotalCount());
        assertEquals(99, player.inventory.ingredientsSpent);
    }

    @Test
    void refusedOutputIsStillCollectibleAndKeepsLaterItemsQueued() throws Exception {
        var player = new TestPlayer();
        var manager = new CookingCompoundManager(player);
        var queue = new ActiveCookCompoundData(RECIPE, 60, 5, Utils.getCurrentSeconds() - 125);
        player.getActiveCookCompounds().put(RECIPE, queue);

        player.inventory.refuseOutput = true;
        assertEquals(Retcode.RET_ITEM_EXCEED_LIMIT_VALUE, claim(player, manager).getRetcode());
        assertSame(queue, player.getActiveCookCompounds().get(RECIPE));
        assertEquals(5, queue.getTotalCount());
        assertEquals(0, player.inventory.productsReceived);
        assertEquals(0, player.saves);

        player.inventory.refuseOutput = false;
        var result = claim(player, manager);
        assertEquals(0, result.getRetcode());
        assertEquals(1, result.getItemListCount());
        assertEquals(PRODUCT, result.getItemList(0).getItemId());
        assertEquals(2, result.getItemList(0).getCount());
        assertEquals(2, player.inventory.productsReceived);
        assertEquals(3, queue.getTotalCount());
        assertEquals(1, player.saves);

        assertEquals(Retcode.RET_COMPOUND_NOT_FINISH_VALUE, claim(player, manager).getRetcode());
        assertEquals(2, player.inventory.productsReceived);
    }

    private static int start(TestPlayer player, CookingCompoundManager manager, int count)
            throws Exception {
        manager.handlePlayerCompoundMaterialReq(
                PlayerCompoundMaterialReq.newBuilder()
                        .setCompoundId(RECIPE)
                        .setCount(count)
                        .build());
        return PlayerCompoundMaterialRsp.parseFrom(player.packets.getLast().getData()).getRetcode();
    }

    private static TakeCompoundOutputRsp claim(TestPlayer player, CookingCompoundManager manager)
            throws Exception {
        player.packets.clear();
        manager.handleTakeCompoundOutputReq(
                TakeCompoundOutputReq.newBuilder().setCompoundId(RECIPE).build());
        var reply =
                player.packets.stream()
                        .filter(p -> p.getOpcode() == PacketOpcodes.TakeCompoundOutputRsp)
                        .findFirst()
                        .orElseThrow();
        return TakeCompoundOutputRsp.parseFrom(reply.getData());
    }

    private static class TestPlayer extends Player {
        final TestInventory inventory = new TestInventory(this);
        final List<BasePacket> packets = new ArrayList<>();
        int saves;

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static class TestInventory extends Inventory {
        int ingredientsSpent;
        int productsReceived;
        boolean refuseOutput;

        TestInventory(Player owner) {
            super(owner);
        }

        @Override
        public boolean payItems(Iterable<ItemParamData> items, int quantity) {
            ingredientsSpent += quantity;
            return true;
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
            if (refuseOutput)
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.STACK_LIMIT);
            productsReceived += items.stream().mapToInt(GameItem::getCount).sum();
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
