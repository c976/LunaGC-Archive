package emu.grasscutter.game.battlepass;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static emu.grasscutter.game.props.BattlePassMissionStatus.*;
import static emu.grasscutter.game.props.WatcherTriggerType.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.GameConstants;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.BattlePassMissionData;
import emu.grasscutter.game.dailytask.DailyTask;
import emu.grasscutter.game.dailytask.DailyTaskManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.BattlePassAllDataNotifyOuterClass.BattlePassAllDataNotify;
import emu.grasscutter.server.packet.send.PacketBattlePassAllDataNotify;
import emu.grasscutter.utils.JsonUtils;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class BattlePassGameplayTest {
    @Test
    void configuredScheduleMissionIsShownAndCanEarnPoints() throws Exception {
        var definitions = GameData.getBattlePassMissionDataMap();
        var current = seasonMission(40011, 6700);
        var previous = seasonMission(49998, 2701);
        var originalCurrent = definitions.put(current.getId(), current);
        var originalPrevious = definitions.put(previous.getId(), previous);
        try {
            var player = new RecordingPlayer();
            var pass = player.getBattlePassManager();

            var data =
                    BattlePassAllDataNotify.parseFrom(
                            new PacketBattlePassAllDataNotify(player).getData());
            var visible =
                    data.getMissionListList().stream()
                            .map(mission -> mission.getMissionId())
                            .toList();
            assertTrue(visible.contains(40011));
            assertFalse(visible.contains(49998));

            new BattlePassSystem(null).triggerMission(player, TRIGGER_GACHA_NUM, 0, 50);
            assertEquals(MISSION_STATUS_FINISHED, pass.loadMissionById(40011).getStatus());
            assertFalse(pass.hasMission(49998));
            pass.loadMissionById(49998).setStatus(MISSION_STATUS_FINISHED);

            pass.takeMissionPoint(List.of(49998, 40011));
            assertEquals(MISSION_STATUS_POINT_TAKEN, pass.loadMissionById(40011).getStatus());
            assertEquals(MISSION_STATUS_FINISHED, pass.loadMissionById(49998).getStatus());
        } finally {
            if (originalCurrent == null) definitions.remove(current.getId());
            else definitions.put(current.getId(), originalCurrent);
            if (originalPrevious == null) definitions.remove(previous.getId());
            else definitions.put(previous.getId(), originalPrevious);
        }
    }

    @Test
    void seasonPointsLeaveTheWeeklyAllowanceAvailable() {
        var pass = new BattlePassManager();
        int cap = GameConstants.BATTLE_PASS_POINT_PER_WEEK;
        pass.addPointsDirectly(cap - 100, true);
        pass.addPointsDirectly(1200, false);
        assertEquals(cap - 100, pass.getCyclePoints());
        pass.addPointsDirectly(500, true);
        assertEquals(cap, pass.getCyclePoints());
        assertEquals(
                cap + 1200,
                pass.getLevel() * GameConstants.BATTLE_PASS_POINT_PER_LEVEL + pass.getPoint());
    }

    @Test
    void missionCycleSwitchesAtTheShanghaiWeeklyReset() {
        long mondayReset = OffsetDateTime.parse("2026-10-26T04:00:00+08:00").toEpochSecond();
        var before = SafeBattlePassSchedule.build(null, mondayReset - 1).getCurCycle();
        var after = SafeBattlePassSchedule.build(null, mondayReset).getCurCycle();

        assertEquals(mondayReset - 1, before.getEndTime());
        assertEquals(mondayReset, after.getBeginTime());
        assertEquals(mondayReset + 7 * 24 * 3600 - 1, after.getEndTime());
        assertEquals(
                SafeBattlePassSchedule.END_TIME,
                SafeBattlePassSchedule.build(null, SafeBattlePassSchedule.END_TIME + 1L)
                        .getCurCycle()
                        .getEndTime());
    }

    @Test
    void commissionCompletionCountsOnceEvenIfRepeated() {
        var player = new RecordingPlayer();
        var commissions =
                new DailyTaskManager() {
                    @Override
                    public boolean hasCurrentBoard() {
                        return true;
                    }

                    @Override
                    public void save() {}
                };
        commissions.setPlayer(player);
        commissions
                .getDailyTasks()
                .add(JsonUtils.decode("{\"taskId\":10102,\"finishProgress\":3}", DailyTask.class));

        assertTrue(commissions.finishDailyTask(10102));
        assertFalse(commissions.finishDailyTask(10102));
        assertFalse(commissions.finishDailyTask(10103));
        assertEquals(List.of(new Trigger(TRIGGER_DAILY_TASK, 0, 1)), player.triggers);
    }

    @Test
    void spendingOriginalResinCreditsItsMissionOnlyForSuccessfulPayments() {
        var options = GAME_OPTIONS.resinOptions;
        boolean previous = options.resinUsage;
        var definitions = GameData.getBattlePassMissionDataMap();
        var resin =
                JsonUtils.decode(
                        """
                        {"id":72004,"addPoint":225,"progress":150,
                        "triggerConfig":{"triggerType":"TRIGGER_CONSUME_RESIN","paramList":["","","",""]}}
                        """,
                        BattlePassMissionData.class);
        resin.onLoad();
        var original = definitions.put(resin.getId(), resin);
        var player = new RecordingPlayer();
        player.missionSystem = new BattlePassSystem(null);
        player.getProperties().put(PlayerProperty.PROP_PLAYER_RESIN.getId(), 80);
        try {
            options.resinUsage = true;
            player.missionSystem.triggerMission(player, TRIGGER_COST_MATERIAL, 202, 100);
            assertFalse(player.getBattlePassManager().hasMission(resin.getId()));
            assertTrue(player.getResinManager().useResin(20));
            assertEquals(60, player.getProperty(PlayerProperty.PROP_PLAYER_RESIN));
            assertFalse(player.getResinManager().useResin(61));
            options.resinUsage = false;
            assertTrue(player.getResinManager().useResin(20));
            assertEquals(List.of(new Trigger(TRIGGER_COST_MATERIAL, 106, 20)), player.triggers);
            assertEquals(
                    20, player.getBattlePassManager().loadMissionById(resin.getId()).getProgress());
        } finally {
            options.resinUsage = previous;
            if (original == null) definitions.remove(resin.getId());
            else definitions.put(resin.getId(), original);
        }
    }

    private static BattlePassMissionData seasonMission(int id, int scheduleId) {
        var mission =
                JsonUtils.decode(
                        """
                        {"id":%d,"scheduleId":%d,"addPoint":1200,"progress":50,
                        "refreshType":"BATTLE_PASS_MISSION_REFRESH_SCHEDULE",
                        "triggerConfig":{"triggerType":"TRIGGER_GACHA_NUM","paramList":["","","",""]}}
                        """
                                .formatted(id, scheduleId),
                        BattlePassMissionData.class);
        mission.onLoad();
        return mission;
    }

    private record Trigger(WatcherTriggerType type, int param, int amount) {}

    private static final class RecordingPlayer extends Player {
        final List<Trigger> triggers = new ArrayList<>();
        BattlePassSystem missionSystem;
        private final BattlePassManager pass =
                new BattlePassManager(this) {
                    @Override
                    public void triggerMission(WatcherTriggerType type) {
                        triggerMission(type, 0, 1);
                    }

                    @Override
                    public void triggerMission(WatcherTriggerType type, int param, int progress) {
                        triggers.add(new Trigger(type, param, progress));
                        if (missionSystem != null)
                            missionSystem.triggerMission(
                                    RecordingPlayer.this, type, param, progress);
                    }

                    @Override
                    public void save() {}
                };

        @Override
        public BattlePassManager getBattlePassManager() {
            return pass;
        }

        @Override
        public void sendPacket(BasePacket packet) {}
    }
}
