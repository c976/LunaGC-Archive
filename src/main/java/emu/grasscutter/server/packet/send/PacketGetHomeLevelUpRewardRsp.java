package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetHomeLevelUpRewardRspOuterClass.GetHomeLevelUpRewardRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketGetHomeLevelUpRewardRsp extends BasePacket {

    public PacketGetHomeLevelUpRewardRsp(int level, Retcode retcode) {
        super(PacketOpcodes.GetHomeLevelUpRewardRsp);

        GetHomeLevelUpRewardRsp proto =
                GetHomeLevelUpRewardRsp.newBuilder()
                        .setLevel(level)
                        .setRetcode(retcode.getNumber())
                        .build();

        this.setData(proto);
    }
}
