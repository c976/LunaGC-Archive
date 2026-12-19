package emu.grasscutter.game.activity.leyline;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.leyline.*;
import emu.grasscutter.game.activity.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActivityType;
import emu.grasscutter.net.proto.ActivityInfoOuterClass.ActivityInfo;
import emu.grasscutter.net.proto.LeyLineChallengeResidentInfoOuterClass.LeyLineChallengeResidentInfo;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto._LeyLineChallengeDetailInfoOuterClass._LeyLineChallengeDetailInfo;
import emu.grasscutter.server.packet.send.PacketLeyLineChallengeStartRsp;
import emu.grasscutter.utils.helpers.DateHelper;
import java.time.*;
import java.util.*;

@GameActivity(ActivityType.NEW_ACTIVITY_LEY_LINE_CHALLENGE)
public class LeyLineChallengeActivityHandler extends ActivityHandler {
    private static final String ENTRANCE_TYPE = "LeyLineChallenge";

    private final ZoneId scheduleZone = DateHelper.getScheduleZone();
    private LeyLineChallengeScheduleData schedule;

    @Override
    public void onInitPlayerActivityData(PlayerActivityData playerActivityData) {}

    @Override
    public void onProtoBuild(
            PlayerActivityData playerActivityData, ActivityInfo.Builder activityInfo) {
        activityInfo.setLeyLineChallengeDetailInfo(
                _LeyLineChallengeDetailInfo.newBuilder()
                        .setIsDisturbanceOutbreak(this.isDisturbanceOutbreak(new Date()))
                        .setResidentInfo(LeyLineChallengeResidentInfo.getDefaultInstance()));
    }

    @Override
    public void updateSchedule(Date now) {
        var current = this.scheduleAt(now);
        if (current == null) return;

        var openTime = current.getOpenTime(this.scheduleZone);
        var closeTime = current.getCloseTime(this.scheduleZone);
        var config = this.getActivityConfigItem();
        config.setScheduleId(current.getScheduleId());
        config.setBeginTime(openTime);
        config.setFirstDayStartTime(DateHelper.getGameDayStart(openTime, this.scheduleZone));
        config.setOpenTime(openTime);
        config.setEndTime(closeTime);
        config.setCloseTime(closeTime);
        this.schedule = current;
    }

    public void startChallenge(Player player, int difficulty) {
        int dungeonId = this.isStartable(difficulty) ? this.battlefieldDungeonId(0) : 0;
        if (dungeonId == 0) {
            player.sendPacket(new PacketLeyLineChallengeStartRsp(Retcode.RET_FAIL_VALUE));
            return;
        }

        player.sendPacket(new PacketLeyLineChallengeStartRsp(Retcode.RET_SUCC_VALUE));
        player
                .getServer()
                .getDungeonSystem()
                .enterDungeon(player, this.entrancePointId(player), dungeonId, true);
    }

    private boolean isStartable(int difficulty) {
        var config = this.getActivityConfigItem();
        var now = new Date();
        if (now.before(config.getBeginTime()) || now.after(config.getEndTime())) return false;

        var unlock = GameData.getLeyLineDifficultyDataMap().get(difficulty);
        return unlock != null && unlock.getRequiredClearedDifficulty() == 0 && this.levelOf(difficulty) != null;
    }

    private LeyLineLevelData levelOf(int difficulty) {
        if (this.schedule == null || this.schedule.getLevelIds() == null) return null;

        return this.schedule.getLevelIds().stream()
                .map(levelId -> GameData.getLeyLineLevelDataMap().get((int) levelId))
                .filter(level -> level != null && level.getDifficulty() == difficulty)
                .findFirst()
                .orElse(null);
    }

    private int battlefieldDungeonId(int index) {
        if (this.schedule == null || this.schedule.getBattlefieldIds() == null) return 0;
        if (index >= this.schedule.getBattlefieldIds().size()) return 0;

        var battlefield =
                GameData.getLeyLineDungeonDataMap().get((int) this.schedule.getBattlefieldIds().get(index));
        return battlefield != null ? battlefield.getDungeonId() : 0;
    }

    private int entrancePointId(Player player) {
        int sceneId = player.getSceneId();
        var pointIds = GameData.getScenePointsPerScene().getOrDefault(sceneId, List.of());

        return pointIds.stream()
                .map(pointId -> GameData.getScenePointEntryById(sceneId, pointId))
                .filter(Objects::nonNull)
                .map(ScenePointEntry::getPointData)
                .filter(point -> ENTRANCE_TYPE.equals(point.getDungeonEntryType()) && point.getPos() != null)
                .min(Comparator.comparingDouble(point -> point.getPos().computeDistance(player.getPosition())))
                .map(PointData::getId)
                .orElse(0);
    }

    private boolean isDisturbanceOutbreak(Date now) {
        if (this.schedule == null) return false;

        var outbreakEnd =
                this.getActivityConfigItem()
                        .getFirstDayStartTime()
                        .toInstant()
                        .plus(Duration.ofDays(this.schedule.getDisturbanceOutbreakDays()));
        return now.toInstant().isBefore(outbreakEnd);
    }

    private LeyLineChallengeScheduleData scheduleAt(Date now) {
        var schedules =
                GameData.getLeyLineChallengeScheduleDataMap().values().stream()
                        .filter(LeyLineChallengeScheduleData::hasTimes)
                        .sorted(Comparator.comparing(candidate -> candidate.getOpenTime(this.scheduleZone)))
                        .toList();
        if (schedules.isEmpty()) return null;

        return schedules.stream()
                .filter(candidate -> !candidate.getOpenTime(this.scheduleZone).after(now))
                .reduce((earlier, later) -> later)
                .orElse(schedules.get(0));
    }
}
