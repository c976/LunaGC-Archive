package emu.grasscutter.game.props.ItemUseAction;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryGrantBuilder;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.props.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class ItemUseOpenRandomChest extends ItemUseInt {
    public ItemUseOpenRandomChest(String[] useParam) {
        super(useParam);
    }

    @Override
    public ItemUseOp getItemUseOp() {
        return ItemUseOp.ITEM_USE_OPEN_RANDOM_CHEST;
    }

    @Override
    public boolean useItem(UseItemParams params) {
        var data = params.player.getServer().getShopSystem().getShopChestData(this.i);
        return open(params.player.getInventory(), data, params.count);
    }

    static boolean open(Inventory inventory, List<ItemParamData> data, int count) {
        if (data == null || data.isEmpty() || count <= 0) return false;
        var rewardItems = new ArrayList<GameItem>();
        var reliquaryItems = new ArrayList<ItemParamData>();

        try {
            for (var entry : data) {
                var definition = GameData.getItemDataMap().get(entry.getItemId());
                if (definition == null || entry.getItemCount() <= 0) return false;
                if (definition.getItemType() == ItemType.ITEM_RELIQUARY) {
                    reliquaryItems.add(entry);
                } else {
                    int amount = Math.multiplyExact(entry.getItemCount(), count);
                    rewardItems.addAll(InventoryGrantBuilder.create(definition, amount, 1));
                }
            }

            if (!reliquaryItems.isEmpty()) {
                for (int i = 0; i < count; i++) {
                    var entry =
                            reliquaryItems.get(
                                    ThreadLocalRandom.current().nextInt(reliquaryItems.size()));
                    var definition = GameData.getItemDataMap().get(entry.getItemId());
                    rewardItems.addAll(
                            InventoryGrantBuilder.create(definition, entry.getItemCount(), 1));
                }
            }
        } catch (IllegalArgumentException | ArithmeticException e) {
            return false;
        }

        return inventory.addItems(rewardItems, ActionReason.Shop).allAccepted();
    }
}
