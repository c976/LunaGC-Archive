package emu.grasscutter.game.ability.actions;

import com.google.protobuf.ByteString;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.GameEntity;

@AbilityAction(AbilityModifierAction.Type.ReviveSpecialEnergy)
public final class ActionReviveSpecialEnergy extends AbilityActionHandler {
    @Override
    public boolean execute(
            Ability ability, AbilityModifierAction action, ByteString abilityData, GameEntity target) {
        var resolved = this.getTarget(ability, target, action.target);
        if (resolved == null) return false;

        float amount = action.ratio.get(ability);

        if (resolved instanceof EntityAvatar entityAvatar) {
            entityAvatar.getAvatar().addSpecialEnergy(amount);
            return true;
        }

        resolved.addSpecialEnergy(amount);
        return true;
    }
}
