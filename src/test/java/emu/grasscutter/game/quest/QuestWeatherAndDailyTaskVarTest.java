package emu.grasscutter.game.quest;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.world.WeatherData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.dailytask.DailyTaskManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ClimateType;
import emu.grasscutter.game.quest.conditions.ConditionDailyTaskVarEqual;
import emu.grasscutter.game.quest.conditions.ConditionDailyTaskVarGreater;
import emu.grasscutter.game.quest.conditions.ConditionDailyTaskVarLess;
import emu.grasscutter.game.quest.exec.ExecDecDailyTaskVar;
import emu.grasscutter.game.quest.exec.ExecIncDailyTaskVar;
import emu.grasscutter.game.quest.exec.ExecModifyWeatherArea;
import emu.grasscutter.game.quest.exec.ExecSetDailyTaskVar;
import emu.grasscutter.utils.JsonUtils;
import java.lang.reflect.Field;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Regression tests for QUEST_EXEC_MODIFY_WEATHER_AREA and daily-task var execs/conditions (#253). */
final class QuestWeatherAndDailyTaskVarTest {
    private static final int AREA_A = 997043;
    private static final int AREA_B = 997044;
    private static final int AREA_OTHER_SCENE = 997045;

    @AfterEach
    void cleanup() {
        GameData.getWeatherDataMap().remove(AREA_A);
        GameData.getWeatherDataMap().remove(AREA_B);
        GameData.getWeatherDataMap().remove(AREA_OTHER_SCENE);
    }

    @Test
    void modifyWeatherAreaHandlesSingleAndSemicolonBatchTransitionsAtomically() {
        registerWeather(AREA_A, 3, "CLIMATE_SNOW");
        registerWeather(AREA_B, 3, "CLIMATE_RAIN");
        registerWeather(AREA_OTHER_SCENE, 4, "CLIMATE_SUNNY");

        int[] recordedWeather = new int[] {0};
        ClimateType[] recordedClimate = new ClimateType[] {ClimateType.CLIMATE_SUNNY};
        var player =
                new Player() {
                    @Override
                    public int getWeatherId() {
                        return recordedWeather[0];
                    }

                    @Override
                    public void setWeather(int weatherId) {
                        recordedWeather[0] = weatherId;
                    }

                    @Override
                    public void setWeather(int weatherId, ClimateType climate) {
                        recordedWeather[0] = weatherId;
                        recordedClimate[0] = climate;
                    }
                };
        player.setSceneId(3);
        var quest = stubQuest(player);
        var exec = new ExecModifyWeatherArea();

        // Single activation in owning scene.
        assertTrue(exec.execute(quest, null, String.valueOf(AREA_A), "1"));
        assertEquals(AREA_A, recordedWeather[0]);

        // Semicolon batch clears AREA_A and activates AREA_B in one step.
        assertTrue(exec.execute(quest, null, AREA_A + ";" + AREA_B, "0;1"));
        assertEquals(AREA_B, recordedWeather[0]);

        // Clearing works even after teleporting out of the owning scene.
        player.setSceneId(5);
        assertTrue(exec.execute(quest, null, String.valueOf(AREA_B), "0"));
        assertEquals(0, recordedWeather[0]);
        assertEquals(ClimateType.CLIMATE_SUNNY, recordedClimate[0]);

        // Activating a weather area from another scene is deferred (returns false, no change).
        assertFalse(exec.execute(quest, null, String.valueOf(AREA_OTHER_SCENE), "1"));
        assertEquals(0, recordedWeather[0]);

        // Mismatched batch lengths or unknown IDs are rejected atomically.
        assertFalse(exec.execute(quest, null, AREA_A + ";" + AREA_B, "1"));
        assertFalse(exec.execute(quest, null, AREA_A + ";99999999", "1;1"));
        assertFalse(exec.execute(quest, null, String.valueOf(AREA_A), "2"));
        assertEquals(0, recordedWeather[0]);
    }

    @Test
    void dailyTaskVarExecsAndConditionsReadAndUpdatePersistedValues() throws Exception {
        var player = new Player();
        var manager = new DailyTaskManager();
        manager.setPlayer(player);
        Field field = Player.class.getDeclaredField("dailyTaskManager");
        field.setAccessible(true);
        field.set(player, manager);

        var quest = stubQuest(player);
        var setExec = new ExecSetDailyTaskVar();
        var incExec = new ExecIncDailyTaskVar();
        var decExec = new ExecDecDailyTaskVar();
        var eqCond = new ConditionDailyTaskVarEqual();
        var gtCond = new ConditionDailyTaskVarGreater();
        var ltCond = new ConditionDailyTaskVarLess();

        // Default is 0.
        assertEquals(0, manager.getDailyTaskVar(29400, 1));

        // 2-arg INC increments by +1 (matching real QuestExcel rows like ["29400", "1"]).
        assertTrue(incExec.execute(quest, null, "29400", "1"));
        assertEquals(1, manager.getDailyTaskVar(29400, 1));
        assertTrue(incExec.execute(quest, null, "29400", "1", "2"));
        assertEquals(3, manager.getDailyTaskVar(29400, 1));

        // Conditions evaluate EQ / GT / LT accurately.
        assertTrue(eqCond.execute(player, null, acceptCond(29400, 1, 3), ""));
        assertFalse(eqCond.execute(player, null, acceptCond(29400, 1, 2), ""));
        assertTrue(gtCond.execute(player, null, acceptCond(29400, 1, 2), ""));
        assertFalse(gtCond.execute(player, null, acceptCond(29400, 1, 3), ""));
        assertTrue(ltCond.execute(player, null, acceptCond(29400, 1, 4), ""));
        assertFalse(ltCond.execute(player, null, acceptCond(29400, 1, 3), ""));

        // DEC decrements and SET overwrites.
        assertTrue(decExec.execute(quest, null, "29400", "1"));
        assertEquals(2, manager.getDailyTaskVar(29400, 1));
        assertTrue(setExec.execute(quest, null, "29400", "1", "0"));
        assertEquals(0, manager.getDailyTaskVar(29400, 1));

        // Malformed args return false cleanly.
        assertFalse(setExec.execute(quest, null, "29400", "1"));
        assertFalse(incExec.execute(quest, null, "notanint", "1"));
    }

    private static void registerWeather(int areaId, int sceneId, String climate) {
        var data =
                JsonUtils.decode(
                        "{\"areaID\":%d,\"sceneID\":%d,\"defaultClimate\":\"%s\"}"
                                .formatted(areaId, sceneId, climate),
                        WeatherData.class);
        GameData.getWeatherDataMap().put(areaId, data);
    }

    private static GameQuest stubQuest(Player owner) {
        return new GameQuest() {
            @Override
            public Player getOwner() {
                return owner;
            }
        };
    }

    private static QuestData.QuestAcceptCondition acceptCond(int taskId, int varIndex, int target) {
        return JsonUtils.decode(
                "{\"param\":[%d,%d,%d]}".formatted(taskId, varIndex, target),
                QuestData.QuestAcceptCondition.class);
    }
}
