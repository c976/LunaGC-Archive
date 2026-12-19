package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.TowerCurLevelRecordChangeNotifyOuterClass.TowerCurLevelRecordChangeNotify;
import emu.grasscutter.net.proto.TowerCurLevelRecordOuterClass.TowerCurLevelRecord;

public class PacketTowerCurLevelRecordChangeNotify extends BasePacket {

    private PacketTowerCurLevelRecordChangeNotify(TowerCurLevelRecord record) {
        super(PacketOpcodes.TowerCurLevelRecordChangeNotify);

        this.setData(TowerCurLevelRecordChangeNotify.newBuilder().setCurLevelRecord(record).build());
    }

    public PacketTowerCurLevelRecordChangeNotify(int curFloorId, int curLevelIndex) {
        this(curFloorId, curLevelIndex, true, 0);
    }

    public PacketTowerCurLevelRecordChangeNotify(
            int curFloorId, int curLevelIndex, boolean isUpperPart, int towerBuffId) {
        this(toProto(curFloorId, curLevelIndex, isUpperPart, towerBuffId));
    }

    public static PacketTowerCurLevelRecordChangeNotify empty() {
        return new PacketTowerCurLevelRecordChangeNotify(emptyProto());
    }

    public static TowerCurLevelRecord emptyProto() {
        return TowerCurLevelRecord.newBuilder().setIsEmpty(true).build();
    }

    public static TowerCurLevelRecord toProto(
            int curFloorId, int curLevelIndex, boolean isUpperPart, int towerBuffId) {
        var record =
                TowerCurLevelRecord.newBuilder()
                        .setCurFloorId(curFloorId)
                        .setCurLevelIndex(curLevelIndex)
                        .setIsUpperPart(isUpperPart);

        if (towerBuffId > 0) {
            record.addBuffIdList(towerBuffId);
        }

        return record.build();
    }
}
