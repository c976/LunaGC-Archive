package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarPromoteRspOuterClass.AvatarPromoteRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketAvatarPromoteRsp extends BasePacket {

    public PacketAvatarPromoteRsp(long guid, Retcode reason) {
        super(PacketOpcodes.AvatarPromoteRsp);
        this.setData(AvatarPromoteRsp.newBuilder().setGuid(guid).setRetcode(reason.getNumber()));
    }

    public PacketAvatarPromoteRsp(Avatar avatar) {
        super(PacketOpcodes.AvatarPromoteRsp);

        AvatarPromoteRsp proto = AvatarPromoteRsp.newBuilder().setGuid(avatar.getGuid()).build();

        this.setData(proto);
    }
}
