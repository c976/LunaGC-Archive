package emu.grasscutter.game.ability.actions;

import com.google.protobuf.ByteString;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.entity.GameEntity;

@AbilityAction(AbilityModifierAction.Type.SetOverrideMapValue)
public final class ActionSetOverrideMapValue extends AbilityActionHandler {
    @Override
    public boolean execute(
            Ability ability,
            AbilityModifierAction action,
            ByteString abilityData,
            GameEntity target) {
        if (action.overrideMapKey == null) return false;
        float value = action.writtenValue().get(propertiesFor(ability), 0f);
        ability.getAbilitySpecials().put(action.overrideMapKey, value);
        return true;
    }
}
