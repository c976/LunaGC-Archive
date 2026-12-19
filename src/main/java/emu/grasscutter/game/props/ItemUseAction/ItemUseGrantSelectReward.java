package emu.grasscutter.game.props.ItemUseAction;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.InventoryGrantBuilder;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.ItemUseOp;
import java.util.ArrayList;

public class ItemUseGrantSelectReward extends ItemUseSelectItems {
    public ItemUseGrantSelectReward(String[] useParam) {
        String[] options =
                useParam == null || useParam.length == 0 || useParam[0] == null
                        ? new String[0]
                        : useParam[0].split(",", -1);
        this.optionItemIds = new int[options.length];
        for (int i = 0; i < options.length; i++) {
            try {
                this.optionItemIds[i] = Integer.parseInt(options[i].trim());
            } catch (NumberFormatException ignored) {
                this.optionItemIds[i] = INVALID;
            }
        }
    }

    @Override
    public ItemUseOp getItemUseOp() {
        return ItemUseOp.ITEM_USE_GRANT_SELECT_REWARD;
    }

    @Override
    public boolean useItem(UseItemParams params) {
        if (params.count <= 0 || params.optionId <= 0 || params.optionId > optionItemIds.length) {
            return false;
        }
        var reward = GameData.getRewardDataMap().get(getItemId(params.optionId - 1));
        if (reward == null) return false;

        var output = new ArrayList<GameItem>();
        try {
            for (var item : reward.getAllRewardItems()) {
                output.addAll(
                        InventoryGrantBuilder.create(
                                GameData.getItemDataMap().get(item.getId()),
                                Math.multiplyExact(item.getCount(), params.count),
                                1));
            }
        } catch (IllegalArgumentException | ArithmeticException invalidReward) {
            return false;
        }
        // A refused batch leaves the chest available to use again.
        return !output.isEmpty()
                && params.player.getInventory().addItems(output, ActionReason.Shop).allAccepted();
    }
}
