package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BeyondEnterRandomPublicHallRspOuterClass.BeyondEnterRandomPublicHallRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public final class PacketBeyondEnterRandomPublicHallRsp extends BasePacket {
    public PacketBeyondEnterRandomPublicHallRsp(Retcode retcode, int clientSequence) {
        super(PacketOpcodes.BeyondEnterRandomPublicHallRsp, clientSequence);
        setData(BeyondEnterRandomPublicHallRsp.newBuilder().setRetcode(retcode.getNumber()));
    }
}
