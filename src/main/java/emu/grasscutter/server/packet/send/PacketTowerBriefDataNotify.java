package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.tower.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.TowerBriefDataNotifyOuterClass.TowerBriefDataNotify;
import emu.grasscutter.utils.helpers.DateHelper;

public class PacketTowerBriefDataNotify extends BasePacket {

    public PacketTowerBriefDataNotify(TowerSystem towerSystem, TowerManager towerManager) {
        super(PacketOpcodes.TowerBriefDataNotify);

        var schedule = towerSystem.getCurrentTowerScheduleData();

        var proto =
                TowerBriefDataNotify.newBuilder()
                        .setTowerScheduleId(schedule != null ? schedule.getScheduleId() : 0)
                        .setScheduleStartTime(DateHelper.getUnixTime(towerSystem.getScheduleStartTime()))
                        .setNextScheduleChangeTime(
                                DateHelper.getUnixTime(towerSystem.getNextScheduleChangeTime()))
                        .setIsFinishedEntranceFloor(towerManager.canEnterScheduleFloor())
                        .build();

        this.setData(proto);
    }
}
