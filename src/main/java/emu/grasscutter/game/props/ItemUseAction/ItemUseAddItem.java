package emu.grasscutter.game.props.ItemUseAction;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

import emu.grasscutter.game.props.*;

public class ItemUseAddItem extends ItemUseInt {
    private int count = 0;

    @Override
    public ItemUseOp getItemUseOp() {
        return ItemUseOp.ITEM_USE_ADD_ITEM;
    }

    public ItemUseAddItem(String[] useParam) {
        super(useParam);
        try {
            this.count = Integer.parseInt(useParam[1]);
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) {
        }
    }

    @Override
    public boolean useItem(UseItemParams params) {
        // Resin items must remain usable later when the server currently suppresses resin gains.
        if (this.i == 106 && !GAME_OPTIONS.resinOptions.resinUsage) {
            return false;
        }
        long quantity = (long) this.count * params.count;
        if (this.count <= 0 || quantity <= 0 || quantity > Integer.MAX_VALUE) return false;
        return params.player
                .getInventory()
                .addItem(this.i, (int) quantity, ActionReason.PlayerUseItem);
    }
}
