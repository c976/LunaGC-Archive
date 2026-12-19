package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.beyond.BeyondGachaCatalog;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BeyondGachaBriefInfo._BeyondGachaBriefInfo;
import emu.grasscutter.net.proto.BeyondGachaBriefInfoNotify._BeyondGachaBriefInfoNotify;

public final class PacketBeyondGachaBriefInfoNotify extends BasePacket {
    public PacketBeyondGachaBriefInfoNotify() {
        super(PacketOpcodes._BeyondGachaBriefInfoNotify);
        var data = _BeyondGachaBriefInfoNotify.newBuilder();
        for (var banner : BeyondGachaCatalog.banners())
            data.addBriefInfoList(
                    _BeyondGachaBriefInfo.newBuilder()
                            .setScheduleId(banner.getScheduleId())
                            .setBeyondGachaType(banner.getBeyondGachaType())
                            .setNPGMIFEJBGC(banner.getNPGMIFEJBGC()));
        setData(data);
    }
}
