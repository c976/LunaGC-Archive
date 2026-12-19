package emu.grasscutter.game.combine;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.CombineData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryTab;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.inventory.MaterialInventoryTab;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.CombineRspOuterClass.CombineRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class CombineRequestFailureTest {
    private static final int RECIPE = 991901;
    private static final int INGREDIENT = 991902;
    private static final int OUTPUT = 991903;
    private CombineData previousRecipe;
    private ItemData previousOutput;
    private ItemData output;

    @BeforeEach
    void setup() {
        var recipe =
                JsonUtils.decode(
                        "{combineId:%d,resultItemId:%d,resultItemCount:1,materialItems:[{id:%d,count:2}]}"
                                .formatted(RECIPE, OUTPUT, INGREDIENT),
                        CombineData.class);
        recipe.onLoad();
        previousRecipe = GameData.getCombineDataMap().put(RECIPE, recipe);
        output = material(OUTPUT);
        previousOutput = GameData.getItemDataMap().put(OUTPUT, output);
    }

    @AfterEach
    void restore() {
        if (previousRecipe == null) GameData.getCombineDataMap().remove(RECIPE);
        else GameData.getCombineDataMap().put(RECIPE, previousRecipe);
        if (previousOutput == null) GameData.getItemDataMap().remove(OUTPUT);
        else GameData.getItemDataMap().put(OUTPUT, previousOutput);
    }

    @Test
    void reportsInsufficientIngredientsWhenTheOutputFits() throws Exception {
        var player = new RecordingPlayer(2);
        player.addStock(material(INGREDIENT), 1);

        assertEquals(Retcode.RET_ITEM_COUNT_NOT_ENOUGH_VALUE, failure(player));
        assertEquals(1, player.materials.getItemCountById(INGREDIENT));
        assertEquals(0, player.materials.getItemCountById(OUTPUT));
    }

    @Test
    void distinguishesFullBagFromFullStackAndDoesNotChargeEither() throws Exception {
        var player = new RecordingPlayer(1);
        player.addStock(material(INGREDIENT), 3);

        assertEquals(Retcode.RET_PACK_EXCEED_MAX_WEIGHT_VALUE, failure(player));
        assertEquals(3, player.materials.getItemCountById(INGREDIENT));

        player = new RecordingPlayer(2);
        player.addStock(material(INGREDIENT), 3);
        player.addStock(output, 5);
        assertEquals(Retcode.RET_ITEM_EXCEED_LIMIT_VALUE, failure(player));
        assertEquals(3, player.materials.getItemCountById(INGREDIENT));
        assertEquals(5, player.materials.getItemCountById(OUTPUT));
    }

    private static int failure(RecordingPlayer player) throws Exception {
        assertNull(new CombineManger(null).combineItem(player, RECIPE, 1));
        assertNotNull(player.reply);
        assertEquals(PacketOpcodes.CombineRsp, player.reply.getOpcode());
        return CombineRsp.parseFrom(player.reply.getData()).getRetcode();
    }

    private static ItemData material(int id) {
        return JsonUtils.decode(
                "{id:%d,itemType:'ITEM_MATERIAL',materialType:'MATERIAL_NONE',stackLimit:5}"
                        .formatted(id),
                ItemData.class);
    }

    private static final class RecordingPlayer extends Player {
        private final MaterialInventoryTab materials;
        private final Inventory inventory;
        private BasePacket reply;

        RecordingPlayer(int capacity) {
            materials = new MaterialInventoryTab(capacity);
            inventory =
                    new Inventory(this) {
                        @Override
                        public InventoryTab getInventoryTab(ItemType type) {
                            return type == ItemType.ITEM_MATERIAL
                                    ? materials
                                    : super.getInventoryTab(type);
                        }
                    };
        }

        void addStock(ItemData data, int count) {
            materials.onAddItem(new GameItem(data, count));
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            reply = packet;
        }
    }
}
