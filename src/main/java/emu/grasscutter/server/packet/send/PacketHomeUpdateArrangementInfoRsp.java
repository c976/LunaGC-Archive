package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.HomeUpdateArrangementInfoRspOuterClass.HomeUpdateArrangementInfoRsp;

public class PacketHomeUpdateArrangementInfoRsp extends BasePacket {

    public PacketHomeUpdateArrangementInfoRsp() {
        this(0);
    }

    public PacketHomeUpdateArrangementInfoRsp(int retcode) {
        super(PacketOpcodes.HomeUpdateArrangementInfoRsp);
        setData(HomeUpdateArrangementInfoRsp.newBuilder().setRetcode(retcode));
    }
}
