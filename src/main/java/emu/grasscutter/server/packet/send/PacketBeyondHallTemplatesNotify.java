package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.scene.BeyondHallData;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AGIDOALKBGPOuterClass.AGIDOALKBGP;
import emu.grasscutter.net.proto.GJKNOMIPCDNOuterClass.GJKNOMIPCDN;
import java.util.Comparator;

/** Resource-backed built-in themes. No personal archive is claimed to exist. */
public final class PacketBeyondHallTemplatesNotify extends BasePacket {
    public PacketBeyondHallTemplatesNotify() {
        super(PacketOpcodes.BeyondHallTemplatesNotify);
        var data = GJKNOMIPCDN.newBuilder();
        GameData.getBeyondHallDataMap().values().stream()
                .filter(hall -> "BEYOND_HALL_PRIVATE".equals(hall.getHallType()))
                .filter(hall -> GameData.getSceneDataMap().containsKey(hall.getMainSceneId()))
                .sorted(Comparator.comparingInt(BeyondHallData::getId))
                .forEach(hall ->
                        data.addPICPMGKEJDC(AGIDOALKBGP.newBuilder().setCKOMAKMKPCH(hall.getId())));
        setData(data);
    }
}
