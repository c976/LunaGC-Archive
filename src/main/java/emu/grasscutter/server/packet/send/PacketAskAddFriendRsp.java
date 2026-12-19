package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AskAddFriendRspOuterClass.AskAddFriendRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketAskAddFriendRsp extends BasePacket {

    public PacketAskAddFriendRsp(int targetUid) {
        this(targetUid, Retcode.RET_SUCC);
    }

    public PacketAskAddFriendRsp(int targetUid, Retcode retcode) {
        super(PacketOpcodes.AskAddFriendRsp);

        AskAddFriendRsp proto =
                AskAddFriendRsp.newBuilder()
                        .setTargetUid(targetUid)
                        .setRetcode(retcode.getNumber())
                        .build();

        this.setData(proto);
    }
}
