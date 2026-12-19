package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketQuestProgressUpdateNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class QuestSavedConditionsRegressionTest {
    @Test
    void startingOrResumingAQuestRechecksSavedSubquestStates() {
        var recorder = new QuestEventRecorder(new Player());
        var quest =
                quest(
                        null,
                        """
                        {"subId":7722202,"mainId":77222,"finishCond":[
                          {"type":"QUEST_CONTENT_QUEST_STATE_EQUAL","param":[7721603,3]},
                          {"type":"QUEST_CONTENT_QUEST_STATE_EQUAL","param":[7721703,3]}],
                         "failCond":[{"type":"QUEST_CONTENT_QUEST_STATE_NOT_EQUAL","param":[7721803,3]}]}
                        """);

        recorder.manager().checkQuestAlreadyFulfilled(quest);

        assertEquals(
                List.of(QUEST_CONTENT_QUEST_STATE_EQUAL, QUEST_CONTENT_QUEST_STATE_NOT_EQUAL),
                recorder.types());
    }

    @Test
    void loginRechecksInventoryPredicatesInFailConditions() {
        var recorder = new QuestEventRecorder(new Player());
        var quest =
                quest(
                        null,
                        """
                        {"subId":2003604,"mainId":20036,"finishCond":[],
                         "failCond":[{"type":"QUEST_CONTENT_ITEM_LESS_THAN","param":[100057,3]}]}
                        """);

        recorder.manager().checkQuestAlreadyFulfilled(quest);

        assertEquals(List.of(QUEST_CONTENT_ITEM_LESS_THAN), recorder.types());
        assertEquals(List.of(100057), recorder.firstParams());
    }

    @Test
    void gameplayClockChecksOncePerAbsoluteHourAndOnQuestStart() {
        var recorder = new QuestEventRecorder(new Player());
        var manager = recorder.manager();
        manager.checkGameTimeWindow(23);
        manager.checkGameTimeWindow(23);
        manager.checkGameTimeWindow(24);
        manager.checkGameTimeWindow(24);
        manager.checkGameTimeWindow(48);
        assertEquals(
                List.of(
                        QUEST_CONTENT_GAME_TIME_TICK,
                        QUEST_CONTENT_GAME_TIME_TICK,
                        QUEST_CONTENT_GAME_TIME_TICK),
                recorder.types());

        var quest =
                quest(
                        null,
                        """
                        {"subId":2074207,"mainId":20742,"finishCond":[
                          {"type":"QUEST_CONTENT_GAME_TIME_TICK","param":[1,0],"param_str":"18,6"}],
                         "failCond":[]}
                        """);
        manager.checkQuestAlreadyFulfilled(quest);
        assertEquals(4, recorder.types().size());
    }

    @Test
    void nativeCricketConditionMatchesOnlyAnObtainedMaterialOfItsSubtype() {
        var items = GameData.getItemDataMap();
        var oldCricket =
                items.put(
                        100121,
                        JsonUtils.decode(
                                "{id:100121,itemType:ITEM_MATERIAL,materialType:MATERIAL_CRICKET}",
                                ItemData.class));
        var oldIngredient =
                items.put(
                        100057,
                        JsonUtils.decode(
                                "{id:100057,itemType:ITEM_MATERIAL,materialType:MATERIAL_FOOD}",
                                ItemData.class));
        try {
            var system = new QuestSystem(null);
            var quest =
                    quest(
                            null,
                            """
                            {"subId":40702,"mainId":407,"finishCond":[
                              {"type":"QUEST_CONTENT_OBTAIN_MATERIAL_WITH_SUBTYPE","param":[9,0]}],
                             "failCond":[]}
                            """);
            var condition = quest.getQuestData().getFinishCond().getFirst();
            assertFalse(system.triggerContent(quest, condition, ""));
            assertFalse(system.triggerContent(quest, condition, "", 100057));
            assertTrue(system.triggerContent(quest, condition, "", 100121));

            var recorder = new QuestEventRecorder(new Player());
            recorder.manager().checkQuestAlreadyFulfilled(quest);
            assertTrue(recorder.types().isEmpty());
        } finally {
            if (oldCricket == null) items.remove(100121);
            else items.put(100121, oldCricket);
            if (oldIngredient == null) items.remove(100057);
            else items.put(100057, oldIngredient);
        }
    }

    @Test
    void completingOneOfThreePrologueDungeonsPersistsPartialQuestProgress() throws Exception {
        var server = TestPlayers.server();
        var questSystem = GameServer.class.getDeclaredField("questSystem");
        questSystem.setAccessible(true);
        questSystem.set(server, new QuestSystem(server));
        var player =
                new Player() {
                    @Override
                    public void sendPacket(BasePacket packet) {
                        if (packet instanceof PacketQuestProgressUpdateNotify) packets.add(packet);
                    }

                    private final List<BasePacket> packets = new ArrayList<>();
                };
        player.setSession(new GameSession(server));
        var parents = GameData.getMainQuestDataMap();
        var oldParent = parents.put(309, JsonUtils.decode("{subQuests:[]}", MainQuestData.class));
        try {
            var snapshots = new ArrayList<int[]>();
            var parent =
                    new GameMainQuest(player, 309) {
                        @Override
                        public void save() {
                            snapshots.add(getChildQuestById(30901).getFinishProgressList().clone());
                        }
                    };
            var quest =
                    quest(
                            parent,
                            """
                            {"subId":30901,"mainId":309,"finishCondComb":"LOGIC_AND","finishCond":[
                              {"type":"QUEST_CONTENT_FINISH_DUNGEON","param":[1001,0]},
                              {"type":"QUEST_CONTENT_FINISH_DUNGEON","param":[1002,0]},
                              {"type":"QUEST_CONTENT_FINISH_DUNGEON","param":[1003,0]}],
                             "failCond":[]}
                            """);
            parent.getChildQuests().put(30901, quest);
            quest.setState(QuestState.QUEST_STATE_UNFINISHED);
            player.getPlayerProgress().getCompletedDungeons().add(1001);

            parent.tryFinishSubQuests(QUEST_CONTENT_FINISH_DUNGEON, "", 1001);
            parent.tryFinishSubQuests(QUEST_CONTENT_FINISH_DUNGEON, "", 1001);

            assertEquals(QuestState.QUEST_STATE_UNFINISHED, quest.getState());
            assertEquals(1, player.packets.size());
            assertEquals(1, snapshots.size());
            assertArrayEquals(new int[] {1, 0, 0}, snapshots.getFirst());
        } finally {
            if (oldParent == null) parents.remove(309);
            else parents.put(309, oldParent);
        }
    }

    private static GameQuest quest(GameMainQuest parent, String definition) {
        return new GameQuest(parent, JsonUtils.decode(definition, QuestData.class));
    }
}
