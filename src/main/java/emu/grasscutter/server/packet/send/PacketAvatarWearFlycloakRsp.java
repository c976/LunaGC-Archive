package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarWearFlycloakRspOuterClass.AvatarWearFlycloakRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass;
import java.util.List;

public class PacketAvatarWearFlycloakRsp extends BasePacket {
    public PacketAvatarWearFlycloakRsp(List<Long> avatarGuids, int flycloakId) {
        super(PacketOpcodes.AvatarWearFlycloakRsp);

        AvatarWearFlycloakRsp proto =
                AvatarWearFlycloakRsp.newBuilder()
                        .addAllAvatarGuidList(avatarGuids)
                        .setFlycloakId(flycloakId)
                        .build();

        this.setData(proto);
    }

    public PacketAvatarWearFlycloakRsp() {
        super(PacketOpcodes.AvatarWearFlycloakRsp);

        AvatarWearFlycloakRsp proto =
                AvatarWearFlycloakRsp.newBuilder()
                        .setRetcode(RetcodeOuterClass.Retcode.RET_SVR_ERROR_VALUE)
                        .build();

        this.setData(proto);
    }
}
