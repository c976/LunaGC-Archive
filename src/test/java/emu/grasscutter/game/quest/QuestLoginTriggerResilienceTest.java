package emu.grasscutter.game.quest;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.excels.TriggerExcelConfigData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.server.packet.send.PacketQuestListUpdateNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;

@ExtendWith(ServerResourceFixture.class)
@ResourceLock("GameData")
final class QuestLoginTriggerResilienceTest {
    @Test
    void startingPrologueTriggerQuestWithMissingGroupScriptStillNotifiesAndSaves() throws Exception {
        emu.grasscutter.scripts.ScriptLoader.init();
        int triggerId = 991053;
        var previousTrigger = GameData.getTriggerExcelConfigDataMap().get(triggerId);
        var previousMain = GameData.getMainQuestDataMap().get(351);
        var previousSub = GameData.getQuestDataMap().get(35100);
        try {
            var trigger =
                    JsonUtils.decode(
                            """
                            {"id":991053,"sceneId":3,"groupId":199999999,"triggerName":"ENTER_REGION_84"}
                            """,
                            TriggerExcelConfigData.class);
            GameData.getTriggerExcelConfigDataMap().put(triggerId, trigger);

            var questData =
                    JsonUtils.decode(
                            """
                            {
                              "subId": 35100,
                              "mainId": 351,
                              "order": 2,
                              "isRewind": true,
                              "finishCondComb": "LOGIC_OR",
                              "finishCond": [
                                {"type": "QUEST_CONTENT_FINISH_PLOT", "param": [35100, 0]},
                                {"type": "QUEST_CONTENT_TRIGGER_FIRE", "param": [991053, 0]}
                              ],
                              "failCond": [],
                              "beginExec": [],
                              "finishExec": [],
                              "failExec": []
                            }
                            """,
                            QuestData.class);
            GameData.getQuestDataMap().put(35100, questData);

            var mainData =
                    JsonUtils.decode(
                            """
                            {"id":351,"subQuests":[{"subId":35100,"order":2}]}
                            """,
                            MainQuestData.class);
            GameData.getMainQuestDataMap().put(351, mainData);

            var player = new RecordingPlayer();
            var world =
                    new TestWorldWithScene(
                            player,
                            3);
            player.setWorld(world);
            var parent = new RecordingMainQuest(player, 351);
            var subQuest = new GameQuest(parent, questData);
            parent.getChildQuests().put(35100, subQuest);

            assertDoesNotThrow(subQuest::start);
            assertEquals(QuestState.QUEST_STATE_UNFINISHED, subQuest.getState());
            assertTrue(
                    player.packets.stream().anyMatch(PacketQuestListUpdateNotify.class::isInstance),
                    "Client must still receive QuestListUpdateNotify when group script is absent");
            assertEquals(1, parent.saves);
        } finally {
            if (previousTrigger == null) GameData.getTriggerExcelConfigDataMap().remove(triggerId);
            else GameData.getTriggerExcelConfigDataMap().put(triggerId, previousTrigger);
            if (previousMain == null) GameData.getMainQuestDataMap().remove(351);
            else GameData.getMainQuestDataMap().put(351, previousMain);
            if (previousSub == null) GameData.getQuestDataMap().remove(35100);
            else GameData.getQuestDataMap().put(35100, previousSub);
        }
    }

    @Test
    void questManagerOnLoginIsolatesSingleBrokenQuestAndResumesRemainingQuests() {
        var player = new RecordingPlayer();
        var questManager = player.getQuestManager();

        var broken =
                new RecordingMainQuest(player, 99901) {
                    @Override
                    public List<Position> resumeOnLogin() {
                        throw new NullPointerException("simulated broken quest");
                    }
                };
        var healthy =
                new RecordingMainQuest(player, 99902) {
                    int resumed;
                    int checked;

                    @Override
                    public List<Position> resumeOnLogin() {
                        resumed++;
                        return null;
                    }

                    @Override
                    public void checkProgress() {
                        checked++;
                    }
                };

        questManager.getMainQuests().put(99901, broken);
        questManager.getMainQuests().put(99902, healthy);

        assertDoesNotThrow(questManager::onLogin);
        assertEquals(1, healthy.resumed);
        assertEquals(1, healthy.checked);
    }

    private static final class TestWorldWithScene {
        private final TestWorld delegate;
        private final Scene scene;

        private TestWorldWithScene(Player host, int sceneId) {
            this.delegate = TestWorld.create(host);
            this.scene = new TestWorld.TestScene(delegate, sceneId, SceneType.SCENE_WORLD);
            try {
                var scenesField = emu.grasscutter.game.world.World.class.getDeclaredField("scenes");
                scenesField.setAccessible(true);
                var map = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<Scene>();
                map.put(sceneId, scene);
                scenesField.set(delegate, map);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
    }

    private static final class RecordingPlayer extends Player {
        final List<BasePacket> packets = new ArrayList<>();
        private final QuestManager questManager;

        RecordingPlayer() {
            this.questManager = new QuestManager(this);
        }

        void setWorld(TestWorldWithScene holder) {
            super.setWorld(holder.delegate);
        }

        @Override
        public QuestManager getQuestManager() {
            return questManager;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }

        @Override
        public void save() {}
    }

    private static class RecordingMainQuest extends GameMainQuest {
        int saves;

        RecordingMainQuest(Player player, int parentId) {
            super(player, parentId);
        }

        @Override
        public void save() {
            saves++;
        }
    }
}
