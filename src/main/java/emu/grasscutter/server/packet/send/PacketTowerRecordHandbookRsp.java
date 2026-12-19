package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.tower.TowerBrief;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PFKDJJKPFHCOuterClass.PFKDJJKPFHC;
import emu.grasscutter.net.proto.TowerRecordHandbookRspOuterClass.TowerRecordHandbookRsp;
import java.util.List;

public class PacketTowerRecordHandbookRsp extends BasePacket {

    public PacketTowerRecordHandbookRsp(List<TowerBrief> briefs) {
        super(PacketOpcodes.TowerRecordHandbookRsp);

        this.setData(
                TowerRecordHandbookRsp.newBuilder()
                        .addAllMIFCPDBBMIK(
                                briefs.stream()
                                        .map(
                                                brief ->
                                                        PFKDJJKPFHC.newBuilder()
                                                                .setMonthlyBrief(brief.toProto())
                                                                .build())
                                        .toList())
                        .build());
    }
}
