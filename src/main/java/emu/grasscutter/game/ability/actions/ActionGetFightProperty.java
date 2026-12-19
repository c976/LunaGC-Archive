package emu.grasscutter.game.ability.actions;

import com.google.protobuf.ByteString;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.ability.SkirkCunningHelper;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.props.FightProperty;
import it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap;

@AbilityAction(AbilityModifierAction.Type.GetFightProperty)
public final class ActionGetFightProperty extends AbilityActionHandler {
    @Override
    public boolean execute(
            Ability ability,
            AbilityModifierAction action,
            ByteString abilityData,
            GameEntity target) {

        var owner = ability.getOwner();
        var resolvedTarget = resolveTarget(ability, target != null ? target : owner, action.target);
        if (resolvedTarget == null || action.globalValueKey == null || action.fightProp == null)
            return false;
        var source = action.target == null && owner != null ? owner : resolvedTarget;
        var properties = new Object2FloatOpenHashMap<String>();

        for (var property : FightProperty.values()) {
            properties.put(property.name(), source.getFightProperty(property));
        }

        properties.putAll(ability.getAbilitySpecials());
        float fightPropertyValue = action.fightProp.get(properties, 0f);
        resolvedTarget.getGlobalAbilityValues().put(action.globalValueKey, fightPropertyValue);
        resolvedTarget.onAbilityValueUpdate();
        notifyGlobalValue(ability, resolvedTarget, action.globalValueKey, fightPropertyValue);
        if (SkirkCunningHelper.isSkirk(source)) SkirkCunningHelper.syncNyxFromSpecial(source);

        return true;
    }
}
