package emu.grasscutter.data.excels;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.*;
import emu.grasscutter.game.battlepass.SafeBattlePassSchedule;
import emu.grasscutter.game.props.*;
import emu.grasscutter.net.proto.BattlePassMissionOuterClass.BattlePassMission.MissionStatus;
import java.util.*;
import java.util.stream.Collectors;
import lombok.Getter;

@ResourceType(name = {"BattlePassMissionExcelConfigData.json"})
@Getter
public class BattlePassMissionData extends GameResource {
    @Getter(onMethod_ = @Override)
    private int id;

    private int addPoint;
    private int scheduleId;
    private int progress;
    private TriggerConfig triggerConfig;
    private BattlePassMissionRefreshType refreshType;

    private transient Set<Integer> mainParams;

    public WatcherTriggerType getTriggerType() {
        return triggerConfig == null
                ? WatcherTriggerType.TRIGGER_NONE
                : triggerConfig.getTriggerType();
    }

    public boolean isCycleRefresh() {
        return getRefreshType() == null
                || getRefreshType()
                        == BattlePassMissionRefreshType.BATTLE_PASS_MISSION_REFRESH_DAILY
                || getRefreshType()
                        == BattlePassMissionRefreshType
                                .BATTLE_PASS_MISSION_REFRESH_CYCLE_CROSS_SCHEDULE;
    }

    public boolean isValidRefreshType() {
        return isCycleRefresh() || getScheduleId() == SafeBattlePassSchedule.SCHEDULE_ID;
    }

    @Override
    public void onLoad() {
        if (triggerConfig != null && triggerConfig.isResinConsumption()) {
            this.mainParams = Set.of(106);
        } else if (triggerConfig != null
                && triggerConfig.paramList != null
                && triggerConfig.paramList.length > 0) {
            var params = getTriggerConfig().getParamList()[0];
            if ((params != null) && !params.isEmpty()) {
                this.mainParams =
                        Arrays.stream(params.split("[:;,]"))
                                .filter(s -> s.matches("\\d+"))
                                .map(Integer::parseInt)
                                .collect(Collectors.toSet());
            }
        }
    }

    public emu.grasscutter.net.proto.BattlePassMissionOuterClass.BattlePassMission toProto() {
        var protoBuilder =
                emu.grasscutter.net.proto.BattlePassMissionOuterClass.BattlePassMission
                        .newBuilder();

        protoBuilder
                .setMissionId(getId())
                .setTotalProgress(this.getProgress())
                .setRewardBattlePassPoint(this.getAddPoint())
                .setMissionStatus(MissionStatus.MissionStatus_MISSION_UNFINISHED)
                .setMissionType(
                        this.getRefreshType() == null ? 0 : this.getRefreshType().getValue());

        return protoBuilder.build();
    }

    @Getter
    public static class TriggerConfig {
        @SerializedName("triggerType")
        private String triggerName;

        private String[] paramList;

        public WatcherTriggerType getTriggerType() {
            // The authored resin watcher subscribes to the server's original-resin spending event.
            return isResinConsumption()
                    ? WatcherTriggerType.TRIGGER_COST_MATERIAL
                    : WatcherTriggerType.getTypeByName(triggerName);
        }

        private boolean isResinConsumption() {
            return "TRIGGER_CONSUME_RESIN".equals(triggerName);
        }
    }
}
