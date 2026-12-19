package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeoffEquipRspOuterClass.TakeoffEquipRsp;

public class PacketTakeoffEquipRsp extends BasePacket {

    public PacketTakeoffEquipRsp(long avatarGuid, int slot) {
        this(avatarGuid, slot, Retcode.RET_SUCC);
    }

    public PacketTakeoffEquipRsp(long avatarGuid, int slot, Retcode retcode) {
        super(PacketOpcodes.TakeoffEquipRsp);

        TakeoffEquipRsp proto =
                TakeoffEquipRsp.newBuilder()
                        .setAvatarGuid(avatarGuid)
                        .setSlot(slot)
                        .setRetcode(retcode.getNumber())
                        .build();

        this.setData(proto);
    }
}
