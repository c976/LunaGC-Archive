package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_TIME_VAR_GT_EQ;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class QuestTimeVarTest {
    private static final int PARENT_ID = 991821;
    private MainQuestData previousData;
    private Player player;
    private RecordingMainQuest parent;

    @BeforeEach
    void setUp() {
        var data = JsonUtils.decode("{subQuests:[]}", MainQuestData.class);
        previousData = GameData.getMainQuestDataMap().put(PARENT_ID, data);
        player = new Player();
        parent = new RecordingMainQuest(player);
    }

    @AfterEach
    void restore() {
        if (previousData == null) GameData.getMainQuestDataMap().remove(PARENT_ID);
        else GameData.getMainQuestDataMap().put(PARENT_ID, previousData);
    }

    @Test
    void initializationSavesTheTimerAndLoginCanRecoverItsIndex() {
        var manager = player.getQuestManager();
        manager.getMainQuests().put(PARENT_ID, parent);
        TestWorld.create(player);

        assertTrue(parent.initTimeVar(1));
        assertEquals(1, parent.saves);
        assertEquals(parent.getTimeVar()[1], parent.savedTime);
        assertTrue(player.getActiveQuestTimers().contains(PARENT_ID));

        // Quest documents and the historical player timer index were saved separately.
        player.getActiveQuestTimers().clear();
        player.getActiveQuestTimers().add(999999);
        manager.rebuildActiveQuestTimers();
        assertEquals(java.util.Set.of(PARENT_ID), player.getActiveQuestTimers());
    }

    @Test
    void elapsedHourEventFiresAtRelativeDeadlineAfterOffHourInitialization() {
        // 7516511 asks for exactly three game hours after the earlier quest action started a timer.
        parent.getTimeVar()[1] = 37;
        var recorder = new QuestEventRecorder(player);
        var manager = recorder.manager();
        manager.getMainQuests().put(PARENT_ID, parent);
        manager.rebuildActiveQuestTimers();

        manager.checkTimeVars(216);
        assertEquals(
                1, recorder.types().stream().filter(QUEST_CONTENT_TIME_VAR_GT_EQ::equals).count());
        manager.checkTimeVars(217);
        manager.checkTimeVars(217);
        manager.checkTimeVars(218);
        assertEquals(
                2, recorder.types().stream().filter(QUEST_CONTENT_TIME_VAR_GT_EQ::equals).count());
    }

    private static final class RecordingMainQuest extends GameMainQuest {
        private int saves;
        private long savedTime;

        private RecordingMainQuest(Player player) {
            super(player, PARENT_ID);
        }

        @Override
        public void save() {
            saves++;
            savedTime = getTimeVar()[1];
        }
    }
}
