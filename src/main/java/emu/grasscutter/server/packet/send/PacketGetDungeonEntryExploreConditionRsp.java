package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.DungeonEntryBlockReasonOuterClass.DungeonEntryBlockReason;
import emu.grasscutter.net.proto.DungeonEntryCondOuterClass.DungeonEntryCond;
import emu.grasscutter.net.proto.GetDungeonEntryExploreConditionRspOuterClass.GetDungeonEntryExploreConditionRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketGetDungeonEntryExploreConditionRsp extends BasePacket {
    public PacketGetDungeonEntryExploreConditionRsp(
            Retcode retcode, DungeonEntryBlockReason reason, int parameter) {
        super(PacketOpcodes.GetDungeonEntryExploreConditionRsp);
        var proto = GetDungeonEntryExploreConditionRsp.newBuilder().setRetcode(retcode.getNumber());
        if (reason != null) {
            proto.setDungeonEntryCond(
                    DungeonEntryCond.newBuilder().setCondReason(reason).setParam1(parameter));
        }
        this.setData(proto);
    }
}
