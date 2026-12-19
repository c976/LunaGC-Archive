package emu.grasscutter.game.props.ItemUseAction;

import emu.grasscutter.game.props.ItemUseOp;

public class ItemUseChestSelectItem extends ItemUseSelectItems {
    private final int[] optionItemCounts;

    public ItemUseChestSelectItem(String[] useParam) {
        String[] options =
                useParam == null || useParam.length == 0 || useParam[0] == null
                        ? new String[0]
                        : useParam[0].split(",", -1);
        this.optionItemIds = new int[options.length];
        this.optionItemCounts = new int[options.length];
        for (int i = 0; i < options.length; i++) {
            String[] optionParts = options[i].split(":", -1);
            if (optionParts.length != 2) continue;
            try {
                this.optionItemIds[i] = Integer.parseInt(optionParts[0].trim());
                this.optionItemCounts[i] = Integer.parseInt(optionParts[1].trim());
            } catch (NumberFormatException ignored) {
                // Leave malformed entries unavailable without shifting later choice indices.
            }
        }
    }

    @Override
    public ItemUseOp getItemUseOp() {
        return ItemUseOp.ITEM_USE_CHEST_SELECT_ITEM;
    }

    @Override
    protected int getItemCount(int index) {
        if (index < 0 || index >= optionItemCounts.length) return INVALID;
        return this.optionItemCounts[index];
    }
}
