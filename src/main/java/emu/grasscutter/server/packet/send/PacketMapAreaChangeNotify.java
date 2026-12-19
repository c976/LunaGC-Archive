package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.MapAreaChangeNotifyOuterClass.MapAreaChangeNotify;
import emu.grasscutter.net.proto.MapAreaInfoOuterClass.MapAreaInfo;
import java.util.Map;

public class PacketMapAreaChangeNotify extends BasePacket {
    public PacketMapAreaChangeNotify(int mapAreaId, boolean open) {
        this(Map.of(mapAreaId, open));
    }

    public PacketMapAreaChangeNotify(Map<Integer, Boolean> states) {
        super(PacketOpcodes.MapAreaChangeNotify);
        var proto = MapAreaChangeNotify.newBuilder();
        if (states != null) {
            states.forEach(
                    (mapAreaId, open) ->
                            proto.addMapAreaInfoList(
                                    MapAreaInfo.newBuilder()
                                            .setMapAreaId(mapAreaId)
                                            .setIsOpen(Boolean.TRUE.equals(open))
                                            .build()));
        }
        this.setData(proto.build());
    }
}
