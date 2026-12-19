package emu.grasscutter.game.quest;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ItemUseAction.UseItemParams;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.systems.InventorySystem;
import emu.grasscutter.utils.JsonUtils;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class QuestItemActionsTest {
    @Test
    void onlySuccessfulInventoryUseReportsUseToQuestManager() {
        var player = new RecordingPlayer();
        var potion = new GameItem(material(120448, "MATERIAL_QUEST"), 1);
        player.items.put(120448, potion);
        var inventorySystem =
                new InventorySystem(null) {
                    @Override
                    public boolean useItemDirect(ItemData data, UseItemParams params) {
                        return true;
                    }
                };

        assertNull(inventorySystem.useItem(player, 0, 120448, 0, 0, false));
        assertNull(inventorySystem.useItem(player, 0, 120448, 2, 0, false));
        assertTrue(player.recorder.types().isEmpty());
        assertSame(potion, inventorySystem.useItem(player, 0, 120448, 1, 0, false));
        assertEquals(List.of(QuestContent.QUEST_CONTENT_USE_ITEM), player.recorder.types());
        assertEquals(List.of(120448), player.recorder.firstParams());
        assertNull(inventorySystem.useItem(player, 0, 120448, 1, 0, false));
        assertEquals(1, player.recorder.types().size());
    }

    private static ItemData material(int id, String materialType) {
        return JsonUtils.decode(
                "{id:%d,itemType:ITEM_MATERIAL,materialType:%s}".formatted(id, materialType),
                ItemData.class);
    }

    private static final class RecordingPlayer extends Player {
        private final HashMap<Integer, GameItem> items = new HashMap<>();
        private final QuestEventRecorder recorder = new QuestEventRecorder(this);
        private final Inventory inventory =
                new Inventory(this) {
                    @Override
                    public GameItem getItemByGuid(long guid) {
                        return items.get((int) guid);
                    }

                    @Override
                    public synchronized boolean removeItem(GameItem item, int count) {
                        if (count != item.getCount()) return false;
                        return items.remove(item.getItemId(), item);
                    }
                };

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public QuestManager getQuestManager() {
            return recorder.manager();
        }
    }
}
