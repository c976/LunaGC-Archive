package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketSetUpLunchBoxWidgetRsp extends BasePacket {

    public PacketSetUpLunchBoxWidgetRsp(LunchBoxDataOuterClass.LunchBoxData lunchBoxData) {
        this(lunchBoxData, Retcode.RET_SUCC);
    }

    public PacketSetUpLunchBoxWidgetRsp(
            LunchBoxDataOuterClass.LunchBoxData lunchBoxData, Retcode retcode) {
        super(PacketOpcodes.SetUpLunchBoxWidgetRsp);
        var rsp = SetUpLunchBoxWidgetRspOuterClass.SetUpLunchBoxWidgetRsp.newBuilder();
        rsp.setLunchBoxData(lunchBoxData).setRetcode(retcode.getNumber());

        setData(rsp.build());
    }
}
