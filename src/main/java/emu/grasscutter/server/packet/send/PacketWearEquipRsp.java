package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.WearEquipRspOuterClass.WearEquipRsp;

public class PacketWearEquipRsp extends BasePacket {

    public PacketWearEquipRsp(long avatarGuid, long equipGuid) {
        this(avatarGuid, equipGuid, Retcode.RET_SUCC);
    }

    public PacketWearEquipRsp(long avatarGuid, long equipGuid, Retcode retcode) {
        super(PacketOpcodes.WearEquipRsp);

        WearEquipRsp proto =
                WearEquipRsp.newBuilder()
                        .setAvatarGuid(avatarGuid)
                        .setEquipGuid(equipGuid)
                        .setRetcode(retcode.getNumber())
                        .build();

        this.setData(proto);
    }
}
