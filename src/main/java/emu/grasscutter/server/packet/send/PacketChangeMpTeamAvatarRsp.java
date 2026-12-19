package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ChangeMpTeamAvatarRspOuterClass.ChangeMpTeamAvatarRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketChangeMpTeamAvatarRsp extends BasePacket {

    public PacketChangeMpTeamAvatarRsp(Retcode reason) {
        super(PacketOpcodes.ChangeMpTeamAvatarRsp);
        this.setData(ChangeMpTeamAvatarRsp.newBuilder().setRetcode(reason.getNumber()));
    }

    public PacketChangeMpTeamAvatarRsp(Player player, TeamInfo teamInfo) {
        super(PacketOpcodes.ChangeMpTeamAvatarRsp);

        ChangeMpTeamAvatarRsp.Builder proto =
                ChangeMpTeamAvatarRsp.newBuilder()
                        .setCurAvatarGuid(player.getTeamManager().getCurrentCharacterGuid());

        for (int avatarId : teamInfo.getAvatars()) {
            proto.addAvatarGuidList(player.getAvatars().getAvatarById(avatarId).getGuid());
        }

        this.setData(proto);
    }
}
