package emu.grasscutter.game.achievement;

import static emu.grasscutter.net.proto.AchievementOuterClass.Achievement.Status.Status_FINISHED;
import static emu.grasscutter.net.proto.AchievementOuterClass.Achievement.Status.Status_UNFINISHED;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.achievement.AchievementData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.net.packet.BasePacket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class AchievementGroupedWatcherProgressTest {
    private static final int FIRST = 899008;
    private static final int SECOND = 899009;
    private static final int LAST = 899010;

    @Test
    void eachWatcherEventAdvancesSharedStagesOnceAndPreservesTheFullDelta() {
        var data = GameData.getAchievementDataMap();
        var previous = new HashMap<Integer, AchievementData>();
        for (int id : List.of(FIRST, SECOND, LAST)) {
            var row =
                    new Gson()
                            .fromJson(
                                    """
                                    {"id":%d,"progress":%d,"groupAchievementIdList":[%d,%d,%d],
                                    "triggerConfig":{"triggerType":"TRIGGER_UNLOCK_RECIPE","paramList":[""]}}
                                    """
                                            .formatted(id, 10 << (id - FIRST), FIRST, SECOND, LAST),
                                    AchievementData.class);
            previous.put(id, data.put(id, row));
        }
        try {
            var player = new RecordingPlayer();
            int trigger = WatcherTriggerType.TRIGGER_UNLOCK_RECIPE.getValue();

            AchievementWatchers.onTypeEvent(player, trigger, List.of(), 5);
            for (int id : List.of(FIRST, SECOND, LAST)) {
                assertEquals(5, player.achievements.getAchievement(id).getCurProgress());
            }
            assertEquals(1, player.achievements.saves);

            AchievementWatchers.onTypeEvent(player, trigger, List.of(), 20);
            assertTrue(player.achievements.isFinished(FIRST));
            assertTrue(player.achievements.isFinished(SECOND));
            assertFalse(player.achievements.isFinished(LAST));
            assertEquals(25, player.achievements.getAchievement(LAST).getCurProgress());
            assertEquals(2, player.achievements.saves);

            var first = player.achievements.getAchievement(FIRST);
            first.setStatus(Status_UNFINISHED);
            first.setCurProgress(2);
            var last = player.achievements.getAchievement(LAST);
            last.setStatus(Status_FINISHED);
            last.setCurProgress(40);
            AchievementWatchers.onTypeEvent(player, trigger, List.of(), 1);
            assertTrue(player.achievements.isFinished(FIRST));
            assertTrue(player.achievements.isFinished(LAST));
            assertEquals(40, last.getCurProgress());
        } finally {
            previous.forEach((id, old) -> {
                if (old == null) data.remove(id.intValue());
                else data.put(id.intValue(), old);
            });
        }
    }

    private static final class RecordingPlayer extends Player {
        final RecordingAchievements achievements = new RecordingAchievements(this);

        @Override
        public Achievements getAchievements() {
            return achievements;
        }

        @Override
        public void sendPacket(BasePacket packet) {}
    }

    private static final class RecordingAchievements extends Achievements {
        int saves;

        RecordingAchievements(Player player) {
            super(null, 1, player, new HashMap<>(), 0, new ArrayList<>());
        }

        @Override
        public void save() {
            saves++;
        }
    }
}
