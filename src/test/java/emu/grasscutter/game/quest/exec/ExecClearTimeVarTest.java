package emu.grasscutter.game.quest.exec;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.GameMainQuest;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.quest.QuestSystem;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.utils.JsonUtils;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class ExecClearTimeVarTest {
    private static final int TIMER_QUEST = 71035;
    private static final int TRIGGER_QUEST = 71830;
    private MainQuestData previousTimerData;
    private MainQuestData previousTriggerData;
    private Player player;
    private RecordingMainQuest timerQuest;
    private RecordingMainQuest triggerQuest;
    private GameQuest step;

    @BeforeEach
    void setUp() {
        var data = JsonUtils.decode("{subQuests:[]}", MainQuestData.class);
        previousTimerData = GameData.getMainQuestDataMap().put(TIMER_QUEST, data);
        previousTriggerData = GameData.getMainQuestDataMap().put(TRIGGER_QUEST, data);
        player = new Player();
        timerQuest = new RecordingMainQuest(player, TIMER_QUEST);
        triggerQuest = new RecordingMainQuest(player, TRIGGER_QUEST);
        player.getQuestManager().getMainQuests().put(TIMER_QUEST, timerQuest);
        player.getQuestManager().getMainQuests().put(TRIGGER_QUEST, triggerQuest);
        timerQuest.getTimeVar()[0] = 120;
        triggerQuest.getTimeVar()[0] = 60;
        player.getActiveQuestTimers().add(TIMER_QUEST);
        player.getActiveQuestTimers().add(TRIGGER_QUEST);
        step =
                new GameQuest(
                        triggerQuest,
                        JsonUtils.decode(
                                "{subId:7183001,mainId:71830,finishCond:[],failCond:[]}",
                                QuestData.class));
    }

    @AfterEach
    void restore() {
        restoreQuestData(TIMER_QUEST, previousTimerData);
        restoreQuestData(TRIGGER_QUEST, previousTriggerData);
    }

    @Test
    void authoredOneArgumentActionClearsAndSavesTheOtherQuestsDefaultTimer() throws Exception {
        var action =
                JsonUtils.decode(
                        "{type:'QUEST_EXEC_CLEAR_TIME_VAR',param:['71035']}",
                        QuestData.QuestExecParam.class);
        assertEquals(QuestExec.QUEST_EXEC_CLEAR_TIME_VAR, action.getType());
        new QuestSystem(null).triggerExec(step, action, action.getParam());
        QuestManager.eventExecutor.submit(() -> {}).get(5, TimeUnit.SECONDS);

        assertEquals(-1, timerQuest.getTimeVar()[0]);
        assertFalse(player.getActiveQuestTimers().contains(TIMER_QUEST));
        assertEquals(1, timerQuest.saves);
        assertEquals(60, triggerQuest.getTimeVar()[0]);
        assertTrue(player.getActiveQuestTimers().contains(TRIGGER_QUEST));
        assertEquals(0, triggerQuest.saves);
    }

    @Test
    void explicitSlotLeavesOtherTimersActive() {
        timerQuest.getTimeVar()[1] = 240;
        var handler = new ExecClearTimeVar();
        assertTrue(handler.execute(step, null, "71035", "1"));
        assertTrue(handler.execute(step, null, "71035", "1"));
        assertEquals(-1, timerQuest.getTimeVar()[1]);
        assertEquals(120, timerQuest.getTimeVar()[0]);
        assertTrue(player.getActiveQuestTimers().contains(TIMER_QUEST));
        assertEquals(1, timerQuest.saves);
    }

    @Test
    void absentQuestAndBadParametersLeaveTimersUntouched() {
        var handler = new ExecClearTimeVar();
        assertFalse(handler.execute(step, null));
        assertFalse(handler.execute(step, null, "bad"));
        assertFalse(handler.execute(step, null, "991813"));
        assertFalse(handler.execute(step, null, "71035", "-1"));
        assertFalse(handler.execute(step, null, "71035", "10"));
        assertFalse(handler.execute(step, null, "71035", "bad"));
        assertFalse(handler.execute(step, null, "71035", "0", "1"));
        assertEquals(120, timerQuest.getTimeVar()[0]);
        assertEquals(0, timerQuest.saves);
    }

    private static void restoreQuestData(int id, MainQuestData previous) {
        if (previous == null) GameData.getMainQuestDataMap().remove(id);
        else GameData.getMainQuestDataMap().put(id, previous);
    }

    private static final class RecordingMainQuest extends GameMainQuest {
        private int saves;

        RecordingMainQuest(Player player, int id) {
            super(player, id);
        }

        @Override
        public void save() {
            saves++;
        }
    }
}
