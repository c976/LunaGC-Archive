package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.systems.CombatSequence;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.CombatInvocationsNotifyOuterClass.CombatInvocationsNotify;
import emu.grasscutter.net.proto.CombatInvokeEntryOuterClass.CombatInvokeEntry;
import emu.grasscutter.net.proto.CombatTypeArgumentOuterClass.CombatTypeArgument;
import emu.grasscutter.net.proto.EvtBeingHealedNotifyOuterClass.EvtBeingHealedNotify;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;

public class PacketEvtBeingHealedNotify extends BasePacket {
    public PacketEvtBeingHealedNotify(
            GameEntity source, GameEntity target, float healAmount, float realHealAmount) {
        this(source, target, healAmount, realHealAmount, null);
    }

    public PacketEvtBeingHealedNotify(
            GameEntity source,
            GameEntity target,
            float healAmount,
            float realHealAmount,
            String healTag) {
        super(PacketOpcodes.CombatInvocationsNotify, true);

        var healed =
                EvtBeingHealedNotify.newBuilder()
                        .setHealAmount(healAmount)
                        .setTargetId(target.getId())
                        .setRealHealAmount(realHealAmount)
                        .setHealTag(healTag != null ? healTag : "")
                        .setSourceId(source != null ? source.getId() : target.getId())
                        .build();
        CombatInvokeEntry entry =
                CombatInvokeEntry.newBuilder()
                        .setArgumentType(
                                CombatTypeArgument.CombatTypeArgument_COMBAT_BEING_HEALED_NTF)
                        .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                        .setCombatData(healed.toByteString())
                        .build();

        CombatInvocationsNotify proto =
                CombatInvocationsNotify.newBuilder()
                        .setClientSequenceId(CombatSequence.next())
                        .addInvokeList(entry)
                        .build();

        this.setData(proto);
    }
}
