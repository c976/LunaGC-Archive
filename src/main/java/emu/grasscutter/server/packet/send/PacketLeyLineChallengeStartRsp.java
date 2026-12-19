package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.LeyLineChallengeStartRspOuterClass.LeyLineChallengeStartRsp;

public class PacketLeyLineChallengeStartRsp extends BasePacket {
    public PacketLeyLineChallengeStartRsp(int retcode) {
        super(PacketOpcodes.LeyLineChallengeStartRsp);

        this.setData(LeyLineChallengeStartRsp.newBuilder().setRetcode(retcode));
    }
}
