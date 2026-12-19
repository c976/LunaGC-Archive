package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ActivityTakeWatcherRewardRspOuterClass;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketActivityTakeWatcherRewardRsp extends BasePacket {

    public PacketActivityTakeWatcherRewardRsp(int activityId, int watcherId, Retcode retcode) {
        super(PacketOpcodes.ActivityTakeWatcherRewardRsp);

        var proto =
                ActivityTakeWatcherRewardRspOuterClass.ActivityTakeWatcherRewardRsp.newBuilder();

        proto.setActivityId(activityId).setWatcherId(watcherId).setRetcode(retcode.getNumber());

        this.setData(proto);
    }
}
