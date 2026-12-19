package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_LEAVE_SCENE;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.binout.MainQuestData.TalkData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.content.ContentQuestVarEqual;
import emu.grasscutter.game.quest.exec.ExecBatchSetQuestVar;
import emu.grasscutter.game.quest.exec.ExecSetGameTimeLocked;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.utils.JsonUtils;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class NativeQuestFollowupTest {
    @Test
    void extendedQuestSlotUsesExistingValuesAndCanFinishAnAuthoredObjective() {
        var player = new RecordingPlayer();
        var parent = parent(player, 16019);
        var stage =
                quest(
                        parent,
                        """
                        {"subId":1601936,"mainId":16019,"finishCond":[
                          {"type":"QUEST_CONTENT_QUEST_VAR_EQUAL","param":[10,1]}],"failCond":[]}
                        """);
        var predicate = stage.getQuestData().getFinishCond().getFirst();
        parent.setQuestVar(1, 2);
        assertEquals(5, parent.getQuestVars().length);
        assertEquals(0, parent.getQuestVar(10));
        assertFalse(new ContentQuestVarEqual().execute(stage, predicate, "", 10));
        assertTrue(new ExecBatchSetQuestVar().execute(stage, null, "10,19", "1,4"));
        assertEquals(2, parent.getQuestVar(1));
        assertEquals(4, parent.getQuestVar(19));
        assertEquals(1, parent.saves);
        assertTrue(new ContentQuestVarEqual().execute(stage, predicate, "", 10, 1, 16019));
        assertFalse(new ExecBatchSetQuestVar().execute(stage, null, "10,20", "0,9"));
        assertEquals(1, parent.getQuestVar(10));
    }

    @Test
    void onlyLeavingAnActuallyLoadedDifferentSceneEmitsTheOrigin() {
        var recorder = new QuestEventRecorder(new RecordingPlayer());
        var manager = recorder.manager();
        manager.onSceneReady(0);
        manager.onSceneReady(3);
        manager.onSceneReady(3);
        manager.onSceneReady(1025);
        manager.onSceneReady(3);
        assertEquals(
                List.of(QUEST_CONTENT_LEAVE_SCENE, QUEST_CONTENT_LEAVE_SCENE), recorder.types());
        assertEquals(List.of(3, 1025), recorder.firstParams());
    }

    @Test
    void windriseRecoveryRequiresOneOfTheExistingNativeTalkReceipts() {
        var parent = parent(new RecordingPlayer(), 311);
        var windrise =
                quest(
                        parent,
                        """
                        {"subId":31101,"mainId":311,"finishCondComb":"LOGIC_OR","finishCond":[
                          {"type":"QUEST_CONTENT_COMPLETE_TALK","param":[30902,0]},
                          {"type":"QUEST_CONTENT_COMPLETE_TALK","param":[30904,0]}],"failCond":[]}
                        """);
        parent.getChildQuests().put(31101, windrise);
        windrise.setState(QUEST_STATE_UNFINISHED);
        parent.getTalks().put(30903, new TalkData(30903, ""));
        assertEquals(0, WindriseTalkRecovery.completedTalk(parent));
        parent.getTalks().put(30904, new TalkData(30904, ""));
        assertEquals(30904, WindriseTalkRecovery.completedTalk(parent));
        windrise.setState(QUEST_STATE_FINISHED);
        assertEquals(0, WindriseTalkRecovery.completedTalk(parent));
    }

    @Test
    void rewindClearsTheAuthoredCounterInAdditionToTheSubQuestId() {
        var player = new RecordingPlayer();
        var parent = parent(player, 3029);
        var stage =
                quest(
                        parent,
                        """
                        {"subId":302922,"mainId":3029,"finishCond":[
                          {"type":"QUEST_CONTENT_FINISH_PLOT","param":[302922,0]},
                          {"type":"QUEST_CONTENT_ADD_QUEST_PROGRESS","param":[30292201,0],"count":1}],
                          "failCond":[]}
                        """);
        stage.setState(QUEST_STATE_UNFINISHED);
        var progress = player.getPlayerProgress();
        progress.addToCurrentProgress("30292201", 1);
        progress.addToCurrentProgress("302922", 1);
        progress.addToCurrentProgress("302923", 5);

        assertTrue(stage.clearProgress(false));
        assertEquals(0, progress.getCurrentProgress("30292201"));
        assertEquals(0, progress.getCurrentProgress("302922"));
        assertEquals(5, progress.getCurrentProgress("302923"));
    }

    @Test
    void nativeLisaFailureActionWithNoFlagUnlocksTime() {
        var player = new RecordingPlayer();
        var world = TestWorld.create(player);
        world.getPlayers().clear();
        var parent = parent(player, 10101);
        var stage =
                quest(
                        parent,
                        """
                        {"subId":1010111,"mainId":10101,"finishCond":[],"failCond":[]}
                        """);
        var action = new ExecSetGameTimeLocked();

        assertTrue(action.execute(stage, null, "1"));
        assertTrue(world.isTimeLocked());
        assertFalse(action.execute(stage, null, "invalid"));
        assertTrue(world.isTimeLocked());
        assertTrue(action.execute(stage, null));
        assertFalse(world.isTimeLocked());
    }

    private static GameQuest quest(GameMainQuest parent, String data) {
        return new GameQuest(parent, JsonUtils.decode(data, QuestData.class));
    }

    private static RecordingParent parent(Player player, int id) {
        var map = GameData.getMainQuestDataMap();
        var previous = map.put(id, JsonUtils.decode("{subQuests:[]}", MainQuestData.class));
        try {
            return new RecordingParent(player, id);
        } finally {
            if (previous == null) map.remove(id);
            else map.put(id, previous);
        }
    }

    private static final class RecordingParent extends GameMainQuest {
        private int saves;

        private RecordingParent(Player player, int id) {
            super(player, id);
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class RecordingPlayer extends Player {
        @Override
        public void sendPacket(BasePacket packet) {}
    }
}
