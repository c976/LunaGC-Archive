package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.DealAddFriendResultTypeOuterClass.DealAddFriendResultType;
import emu.grasscutter.net.proto.DealAddFriendRspOuterClass.DealAddFriendRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketDealAddFriendRsp extends BasePacket {

    public PacketDealAddFriendRsp(int targetUid, DealAddFriendResultType result) {
        this(targetUid, result, Retcode.RET_SUCC);
    }

    public PacketDealAddFriendRsp(int targetUid, DealAddFriendResultType result, Retcode retcode) {
        super(PacketOpcodes.DealAddFriendRsp);

        var proto =
                DealAddFriendRsp.newBuilder()
                        .setTargetUid(targetUid)
                        .setRetcode(retcode.getNumber());
        if (result != DealAddFriendResultType.UNRECOGNIZED) proto.setDealAddFriendResult(result);
        this.setData(proto);
    }
}
