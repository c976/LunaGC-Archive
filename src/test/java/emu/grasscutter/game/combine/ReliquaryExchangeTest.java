package emu.grasscutter.game.combine;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.EquipInventoryTab;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.inventory.InventoryTab;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ReliquaryDecomposeRspOuterClass.ReliquaryDecomposeRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class ReliquaryExchangeTest {
    private static final int CONFIG = 991871;
    private static final int RESULT = 991872;
    private static final Gson GSON = new Gson();
    private Int2ObjectMap<List<Integer>> drops;
    private List<Integer> previousDrop;
    private ItemData previousResult;
    private TestPlayer player;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        var field = CombineManger.class.getDeclaredField("reliquaryDecomposeData");
        field.setAccessible(true);
        drops = (Int2ObjectMap<List<Integer>>) field.get(null);
        previousDrop = drops.put(CONFIG, List.of(RESULT));
        previousResult = GameData.getItemDataMap().put(RESULT, relicData(RESULT, 5));
        player = new TestPlayer();
        player.setUid(991873);
    }

    @AfterEach
    void restore() {
        if (previousDrop == null) drops.remove(CONFIG);
        else drops.put(CONFIG, previousDrop);
        if (previousResult == null) GameData.getItemDataMap().remove(RESULT);
        else GameData.getItemDataMap().put(RESULT, previousResult);
    }

    @Test
    void invalidArtifactInputsLeaveTheWholeBatchIntact() throws Exception {
        var first = stock(991874, 5);
        var second = stock(991875, 5);
        var third = stock(991876, 5);
        assertRefused(List.of(first.getGuid(), first.getGuid(), third.getGuid()));
        var ids = List.of(first.getGuid(), second.getGuid(), third.getGuid());
        second.setLocked(true);
        assertRefused(ids);
        second.setLocked(false);
        second.setEquipCharacter(10000001);
        assertRefused(ids);
        second.setEquipCharacter(0);
        second.setItemData(relicData(second.getItemId(), 4));
        assertRefused(ids);
        second.setItemData(
                GSON.fromJson(
                        "{id:%d,itemType:'ITEM_MATERIAL',rankLevel:5}"
                                .formatted(second.getItemId()),
                        ItemData.class));
        assertRefused(ids);
    }

    @Test
    void validExchangeWorksAtCapacityAndARepeatedRequestDoesNotConsumeAgain() throws Exception {
        var ids =
                List.of(
                        stock(991874, 5).getGuid(),
                        stock(991875, 5).getGuid(),
                        stock(991876, 5).getGuid());
        var response = exchange(ids);
        assertEquals(0, response.getRetcode());
        assertEquals(1, response.getGuidListCount());
        assertEquals(1, player.inventory.getItems().size());
        assertEquals(RESULT, player.inventory.getItemByGuid(response.getGuidList(0)).getItemId());
        assertEquals(Retcode.RET_RELIQUARY_DECOMPOSE_PARAM_ERROR_VALUE, exchange(ids).getRetcode());
        assertEquals(1, player.inventory.getItems().size());
    }

    @Test
    void missingOutputDefinitionPreservesIngredients() throws Exception {
        var ids =
                List.of(
                        stock(991874, 5).getGuid(),
                        stock(991875, 5).getGuid(),
                        stock(991876, 5).getGuid());
        GameData.getItemDataMap().remove(RESULT);
        assertRefused(ids);
    }

    private static ItemData relicData(int id, int rank) {
        return GSON.fromJson(
                "{id:%d,itemType:'ITEM_RELIQUARY',rankLevel:%d}".formatted(id, rank),
                ItemData.class);
    }

    private GameItem stock(int id, int rank) {
        var item =
                new GameItem(relicData(id, rank)) {
                    @Override
                    public void save() {}
                };
        player.inventory.store(item);
        return item;
    }

    private ReliquaryDecomposeRsp exchange(List<Long> ids) throws Exception {
        player.responses.clear();
        new CombineManger(null).decomposeReliquaries(player, CONFIG, 1, ids);
        return ReliquaryDecomposeRsp.parseFrom(player.responses.getFirst().getData());
    }

    private void assertRefused(List<Long> ids) throws Exception {
        assertEquals(Retcode.RET_RELIQUARY_DECOMPOSE_PARAM_ERROR_VALUE, exchange(ids).getRetcode());
        assertEquals(3, player.inventory.getItems().size());
        for (long id : ids) assertNotNull(player.inventory.getItemByGuid(id));
    }

    private static final class TestPlayer extends Player {
        private final TestInventory inventory = new TestInventory(this);
        private final List<BasePacket> responses = new ArrayList<>();

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            if (packet.getOpcode() == PacketOpcodes.ReliquaryDecomposeRsp) responses.add(packet);
        }
    }

    private static final class TestInventory extends Inventory {
        private final EquipInventoryTab relics = new EquipInventoryTab(3);

        TestInventory(Player player) {
            super(player);
        }

        @Override
        public InventoryTab getInventoryTab(ItemType type) {
            return type == ItemType.ITEM_RELIQUARY ? relics : super.getInventoryTab(type);
        }

        void store(GameItem item) {
            item.setOwner(getPlayer());
            getItems().put(item.getGuid(), item);
            relics.onAddItem(item);
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items) {
            if (relics.getSize() + items.size() > relics.getMaxCapacity()) {
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
            }
            items.forEach(this::store);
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
