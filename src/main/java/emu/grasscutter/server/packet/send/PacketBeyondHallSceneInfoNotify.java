package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.excels.scene.BeyondHallData;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BGPMKIPANNHOuterClass.BGPMKIPANNH;
import emu.grasscutter.net.proto.KMJMKPNLACPOuterClass.KMJMKPNLACP;
import emu.grasscutter.net.proto.PKELGCNBKFJOuterClass.PKELGCNBKFJ;

/** The actual local hall scene/theme; archive contents and custom template indices stay absent. */
public final class PacketBeyondHallSceneInfoNotify extends BasePacket {
    public PacketBeyondHallSceneInfoNotify(BeyondHallData hall) {
        super(PacketOpcodes.BeyondHallSceneInfoNotify);
        setData(
                KMJMKPNLACP
                        .newBuilder()
                        .setSceneId(hall.getMainSceneId())
                        .setHDKPAGFBNGK(
                                BGPMKIPANNH
                                        .newBuilder()
                                        .setBasicInfo(
                                                PKELGCNBKFJ
                                                        .newBuilder()
                                                        .setCKOMAKMKPCH(hall.getId()))));
    }
}
