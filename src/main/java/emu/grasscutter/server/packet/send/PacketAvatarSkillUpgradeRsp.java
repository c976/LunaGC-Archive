package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarSkillUpgradeRspOuterClass.AvatarSkillUpgradeRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketAvatarSkillUpgradeRsp extends BasePacket {

    public PacketAvatarSkillUpgradeRsp(long guid, int skillId, Retcode reason) {
        super(PacketOpcodes.AvatarSkillUpgradeRsp);
        this.setData(
                AvatarSkillUpgradeRsp.newBuilder()
                        .setAvatarGuid(guid)
                        .setAvatarSkillId(skillId)
                        .setRetcode(reason.getNumber()));
    }

    public PacketAvatarSkillUpgradeRsp(Avatar avatar, int skillId, int oldLevel, int newLevel) {
        super(PacketOpcodes.AvatarSkillUpgradeRsp);

        AvatarSkillUpgradeRsp proto =
                AvatarSkillUpgradeRsp.newBuilder()
                        .setAvatarGuid(avatar.getGuid())
                        .setAvatarSkillId(skillId)
                        .setOldLevel(oldLevel)
                        .setCurLevel(newLevel)
                        .build();

        this.setData(proto);
    }
}
