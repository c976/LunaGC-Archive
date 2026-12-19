package emu.grasscutter.game.quest;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.content.ContentAddQuestProgress;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.exec.ExecRegisterDynamicGroupOnly;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.scripts.SceneScriptManager;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class NativeQuestContinuationTest {
    @Test
    void existingCountedProgressResumesOnlyItsAuthoredQuestObjective() {
        var player = new RecordingPlayer();
        var data =
                JsonUtils.decode(
                        """
                        {"subId":1909206,"mainId":19092,"finishCond":[
                          {"type":"QUEST_CONTENT_ADD_QUEST_PROGRESS","param":[1909206,0],"count":12}],
                          "failCond":[]}
                        """,
                        QuestData.class);
        var quest =
                new GameQuest(null, data) {
                    @Override
                    public Player getOwner() {
                        return player;
                    }
                };
        var condition = data.getFinishCond().getFirst();
        player.getPlayerProgress().addToCurrentProgress("1909206", 11);
        assertEquals(0, QuestManager.replayableProgressId(player, condition));
        player.getPlayerProgress().addToCurrentProgress("1909206", 1);
        assertEquals(1909206, QuestManager.replayableProgressId(player, condition));
        var handler = new ContentAddQuestProgress();
        assertFalse(handler.execute(quest, condition, "", 1909219));
        assertTrue(handler.execute(quest, condition, "", 1909206));
    }

    @Test
    void originalSumeruActionRegistersItsNativeGroupAndKeepsExistingOverrides() throws Exception {
        var player = new RecordingPlayer();
        var previousCombat = GameData.getConfigGlobalCombat();
        var parents = GameData.getMainQuestDataMap();
        var oldParent = parents.put(3003, JsonUtils.decode("{subQuests:[]}", MainQuestData.class));
        try {
            var world = TestWorld.create(player);
            var groups = new ArrayList<Integer>();
            var scene =
                    new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD) {
                        @Override
                        public int loadDynamicGroup(int groupId) {
                            groups.add(groupId);
                            return groupId == 133302057 ? 1 : -1;
                        }
                    };
            player.setScene(scene);
            var readyField = SceneScriptManager.class.getDeclaredField("isInit");
            readyField.setAccessible(true);
            readyField.setBoolean(scene.getScriptManager(), true);
            var parent =
                    new GameMainQuest(player, 3003) {
                        @Override
                        public void save() {
                            player.saves++;
                        }
                    };
            var quest =
                    new GameQuest(
                            parent,
                            JsonUtils.decode(
                                    "{subId:300307,mainId:3003,finishCond:[],failCond:[]}",
                                    QuestData.class));
            var actions =
                    new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<
                            emu.grasscutter.game.quest.handlers.QuestExecHandler>();
            new QuestSystem(null).registerHandler(actions, ExecRegisterDynamicGroupOnly.class);
            var action = actions.get(QuestExec.QUEST_EXEC_REGISTER_DYNAMIC_GROUP_ONLY.getValue());

            assertTrue(action.execute(quest, null, "133302057"));
            assertEquals(List.of(133302057), groups);
            var registered = parent.getQuestGroupSuites().getFirst();
            assertEquals(1, registered.getSuite());
            assertEquals(1, player.saves);
            registered.setSuite(2);
            assertTrue(action.execute(quest, null, "133302057"));
            assertEquals(1, parent.getQuestGroupSuites().size());
            assertEquals(2, registered.getSuite());
            assertEquals(1, player.saves);
        } finally {
            GameData.setConfigGlobalCombat(previousCombat);
            if (oldParent == null) parents.remove(3003);
            else parents.put(3003, oldParent);
        }
    }

    @Test
    void chasmSceneTagChangesPersistBeforeTheNextLogin() {
        var player = new RecordingPlayer();
        var progress = player.getProgressManager();
        progress.addSceneTag(6, 150); // The original 101902 transition.
        assertEquals(1, player.saves);
        assertTrue(progress.checkSceneTag(6, 150));
        progress.addSceneTag(6, 150);
        assertEquals(1, player.saves);
        progress.delSceneTag(6, 150); // The original 101903 transition.
        assertEquals(2, player.saves);
        assertFalse(progress.checkSceneTag(6, 150));
        progress.delSceneTag(6, 150);
        assertEquals(2, player.saves);
    }

    private static final class RecordingPlayer extends Player {
        private int saves;

        @Override
        public void sendPacket(BasePacket packet) {}

        @Override
        public void save() {
            saves++;
        }
    }
}
