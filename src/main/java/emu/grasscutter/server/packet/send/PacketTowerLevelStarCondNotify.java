package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.tower.TowerManager;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.TowerLevelStarCondDataOuterClass.TowerLevelStarCondData;
import emu.grasscutter.net.proto.TowerLevelStarCondNotifyOuterClass.TowerLevelStarCondNotify;
import java.util.List;
import java.util.stream.IntStream;

public class PacketTowerLevelStarCondNotify extends BasePacket {

    private PacketTowerLevelStarCondNotify(
            int floorId, int levelIndex, List<TowerLevelStarCondData> condDataList) {
        super(PacketOpcodes.TowerLevelStarCondNotify);

        this.setData(
                TowerLevelStarCondNotify.newBuilder()
                        .setFloorId(floorId)
                        .setLevelIndex(levelIndex)
                        .addAllCondDataList(condDataList)
                        .build());
    }

    public static PacketTowerLevelStarCondNotify allIntact(int floorId, int levelIndex) {
        return new PacketTowerLevelStarCondNotify(
                floorId,
                levelIndex,
                IntStream.rangeClosed(1, TowerManager.STARS_PER_LEVEL)
                        .mapToObj(
                                starCondIndex ->
                                        TowerLevelStarCondData.newBuilder()
                                                .setStarCondIndex(starCondIndex)
                                                .setCondValue(starCondIndex)
                                                .build())
                        .toList());
    }

    public static PacketTowerLevelStarCondNotify starLost(
            int floorId, int levelIndex, int starCondIndex) {
        return new PacketTowerLevelStarCondNotify(
                floorId,
                levelIndex,
                List.of(
                        TowerLevelStarCondData.newBuilder()
                                .setStarCondIndex(starCondIndex)
                                .setCondValue(starCondIndex)
                                .setIsFail(true)
                                .setIsPause(true)
                                .build()));
    }
}
