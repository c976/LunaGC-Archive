package emu.grasscutter.game.ability.actions;

import com.google.protobuf.ByteString;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.net.proto.ChangeEnergyReasonOuterClass.ChangeEnergyReason;
import emu.grasscutter.net.proto.PropChangeReasonOuterClass.PropChangeReason;
import emu.grasscutter.server.packet.send.PacketEntityFightPropChangeReasonNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;

@AbilityAction(AbilityModifierAction.Type.ReviveElemEnergy)
public final class ActionReviveElemEnergy extends AbilityActionHandler {
    @Override
    public boolean execute(
            Ability ability, AbilityModifierAction action, ByteString abilityData, GameEntity target) {
        if (!(this.getTarget(ability, target, action.target) instanceof EntityAvatar avatar)) {
            return false;
        }

        var depot = avatar.getAvatar().getSkillDepot();
        var element = depot == null ? null : depot.getElementType();
        if (element == null) return false;

        var curEnergyProp = element.getCurEnergyProp();
        float maxEnergy = avatar.getFightProperty(element.getMaxEnergyProp());
        float newEnergy =
                Math.max(0f, avatar.getFightProperty(curEnergyProp) + action.ratio.get(ability));
        if (maxEnergy > 0f) {
            newEnergy = Math.min(maxEnergy, newEnergy);
        }

        avatar.getAvatar().setCurrentEnergy(curEnergyProp, newEnergy);
        avatar.getScene().broadcastPacket(new PacketEntityFightPropUpdateNotify(avatar, curEnergyProp));
        avatar
                .getScene()
                .broadcastPacket(
                        new PacketEntityFightPropChangeReasonNotify(
                                avatar,
                                curEnergyProp,
                                newEnergy,
                                PropChangeReason.PropChangeReason_PROP_CHANGE_ABILITY,
                                ChangeEnergyReason.ChangeEnergyReason_CHANGE_ENERGY_ABILITY));

        return true;
    }
}
