package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SelectWorktopOptionRspOuterClass.SelectWorktopOptionRsp;

public class PacketSelectWorktopOptionRsp extends BasePacket {

    public PacketSelectWorktopOptionRsp(int entityId, int optionId, Retcode retcode) {
        super(PacketOpcodes.SelectWorktopOptionRsp);

        SelectWorktopOptionRsp proto =
                SelectWorktopOptionRsp.newBuilder()
                        .setGadgetEntityId(entityId)
                        .setOptionId(optionId)
                        .setRetcode(retcode.getNumber())
                        .build();

        this.setData(proto);
    }
}
