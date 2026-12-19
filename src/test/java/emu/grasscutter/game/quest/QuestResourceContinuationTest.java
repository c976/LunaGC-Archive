package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestState.*;
import static emu.grasscutter.net.proto.RetcodeOuterClass.Retcode.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.binout.ScriptSceneData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.QuestTransmitReqOuterClass.QuestTransmitReq;
import emu.grasscutter.net.proto.QuestTransmitRspOuterClass.QuestTransmitRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerQuestTransmitReq;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class QuestResourceContinuationTest {
    private static final int PARENT = 990001;
    private static final int FIRST = 99010001;
    private static final int SECOND = 99010002;
    private static final int THIRD = 99010003;
    private static final String GLOBALS = "flat.luas.scenes.full_globals.lua.json";

    @Test
    void retiredSavedChildDoesNotHideOrEraseTheRestOfTheQuest() throws Exception {
        var definitions = GameData.getQuestDataMap();
        var first = definitions.put(FIRST, quest(FIRST, 1, false));
        try {
            var saved =
                    savedParent(
                            savedChild(FIRST, QUEST_STATE_FINISHED),
                            savedChild(SECOND, QUEST_STATE_UNFINISHED));
            saved.restoreChildQuests();

            assertEquals(QUEST_STATE_FINISHED, saved.getChildQuestById(FIRST).getState());
            assertNull(saved.getChildQuestById(SECOND));
            assertTrue(saved.getActiveQuests().isEmpty());

            var persisted = GameMainQuest.class.getDeclaredField("unconfiguredChildQuests");
            persisted.setAccessible(true);
            assertTrue(((Map<?, ?>) persisted.get(saved)).containsKey(SECOND));

            var second = definitions.put(SECOND, quest(SECOND, 2, false));
            try {
                saved.restoreChildQuests();
                assertEquals(QUEST_STATE_UNFINISHED, saved.getChildQuestById(SECOND).getState());
            } finally {
                restore(definitions, SECOND, second);
            }
        } finally {
            restore(definitions, FIRST, first);
        }
    }

    @Test
    void newAuthoredChildIsAddedToAnExistingSaveWithoutResettingOldSteps() {
        var definitions = GameData.getQuestDataMap();
        var parents = GameData.getMainQuestDataMap();
        var first = definitions.put(FIRST, quest(FIRST, 1, false));
        var second = definitions.put(SECOND, quest(SECOND, 2, false));
        var parent =
                parents.put(
                        PARENT,
                        JsonUtils.decode(
                                "{subQuests:[{subId:%d},{subId:%d}]}".formatted(FIRST, SECOND),
                                MainQuestData.class));
        try {
            var completed = savedChild(FIRST, QUEST_STATE_FINISHED);
            completed.setFinishTime(123);
            var saved = savedParent(completed);
            saved.restoreChildQuests();

            assertEquals(123, saved.getChildQuestById(FIRST).getFinishTime());
            var added = saved.getChildQuestById(SECOND);
            assertEquals(QUEST_STATE_UNSTARTED, added.getState());
            assertSame(saved, added.getMainQuest());
            assertSame(definitions.get(SECOND), added.getQuestData());
        } finally {
            restore(definitions, FIRST, first);
            restore(definitions, SECOND, second);
            restore(parents, PARENT, parent);
        }
    }

    @Test
    void transmitUsesTheSavedQuestAndItsRequestedAuthoredPoint() throws Exception {
        var definitions = GameData.getQuestDataMap();
        var teleports = GameData.getTeleportDataMap();
        var scripts = GameData.getScriptSceneDataMap();
        var previous = definitions.put(FIRST, quest(FIRST, 1, false));
        // Q1010ShareConfig includes a second point. The fixture also uses an irregular sub/parent
        // ID.
        var oldTeleport =
                teleports.put(
                        FIRST,
                        JsonUtils.decode(
                                """
                                {"transmit_points":[{"point_id":1,"scene_id":3,"pos":"First"},
                                                    {"point_id":2,"scene_id":5,"pos":"Second"}]}
                                """,
                                TeleportData.class));
        var oldGlobals =
                scripts.put(
                        GLOBALS,
                        JsonUtils.decode(
                                """
                                {"scriptObjectList":{"3/scene3_dummy_points.lua":{"dummy_points":{"First.pos":[1,2,3]}},
                                 "5/scene5_dummy_points.lua":{"dummy_points":{"Second.pos":[4,5,6]}}}}
                                """,
                                ScriptSceneData.class));
        try {
            var packets = new ArrayList<BasePacket>();
            var server = TestPlayers.server();
            var player = new Player();
            var session =
                    new GameSession(server) {
                        @Override
                        public void send(BasePacket packet) {
                            packets.add(packet);
                        }
                    };
            player.setSession(session);
            session.setPlayer(player);
            var transfers = new ArrayList<Integer>();
            player.setWorld(
                    new World(server, player) {
                        @Override
                        public boolean transferPlayerToScene(
                                Player player, int sceneId, Position position) {
                            transfers.add(sceneId);
                            assertEquals(4, position.getX());
                            return true;
                        }
                    });
            var saved = savedParent(savedChild(FIRST, QUEST_STATE_UNFINISHED));
            saved.restoreChildQuests();
            player.getQuestManager().getMainQuests().put(PARENT, saved);

            var handler = new HandlerQuestTransmitReq();
            var request = QuestTransmitReq.newBuilder().setQuestId(FIRST).setPointId(2);
            handler.handle(session, null, request.build().toByteArray());
            handler.handle(session, null, request.setPointId(99).build().toByteArray());
            assertEquals(List.of(5), transfers);
            assertEquals(
                    RET_SUCC_VALUE,
                    QuestTransmitRsp.parseFrom(packets.get(0).getData()).getRetcode());
            assertEquals(
                    RET_FAIL_VALUE,
                    QuestTransmitRsp.parseFrom(packets.get(1).getData()).getRetcode());
        } finally {
            restore(definitions, FIRST, previous);
            restore(teleports, FIRST, oldTeleport);
            restore(scripts, GLOBALS, oldGlobals);
        }
    }

    @Test
    void rewindSkipsIncompleteAnchorsAndUsesTheNearestEarlierOne() {
        var definitions = GameData.getQuestDataMap();
        var rewinds = GameData.getRewindDataMap();
        var scripts = GameData.getScriptSceneDataMap();
        var first = definitions.put(FIRST, quest(FIRST, 1, true));
        var second = definitions.put(SECOND, quest(SECOND, 2, true));
        var third = definitions.put(THIRD, quest(THIRD, 3, true));
        var firstRewind = rewinds.put(FIRST, rewindAt("First"));
        var secondRewind = rewinds.put(SECOND, rewindAt("Second"));
        var thirdRewind = rewinds.put(THIRD, rewindAt("Incomplete"));
        var oldGlobals =
                scripts.put(
                        GLOBALS,
                        JsonUtils.decode(
                                """
                                {"scriptObjectList":{"3/scene3_dummy_points.lua":{"dummy_points":{
                                   "First.pos":[1,1,1],"First.rot":[0,1,0],
                                   "Second.pos":[2,2,2],"Second.rot":[0,2,0],
                                   "Incomplete.pos":[3,3,3]}}}}
                                """,
                                ScriptSceneData.class));
        try {
            var saved =
                    savedParent(
                            savedChild(FIRST, QUEST_STATE_FINISHED),
                            savedChild(SECOND, QUEST_STATE_FINISHED));
            saved.restoreChildQuests();
            var target =
                    new GameQuest(saved, definitions.get(THIRD)) {
                        @Override
                        public boolean rewind(boolean notifyDelete) {
                            return true;
                        }
                    };

            var positionAndRotation = saved.rewindTo(target, false);
            assertNotNull(positionAndRotation);
            assertEquals(2, positionAndRotation.get(0).getX());
            assertEquals(2, positionAndRotation.get(1).getY());
        } finally {
            restore(definitions, FIRST, first);
            restore(definitions, SECOND, second);
            restore(definitions, THIRD, third);
            restore(rewinds, FIRST, firstRewind);
            restore(rewinds, SECOND, secondRewind);
            restore(rewinds, THIRD, thirdRewind);
            restore(scripts, GLOBALS, oldGlobals);
        }
    }

    @Test
    void cookingQuestUsesItsNativePotAndOutputFilter() {
        var system = new QuestSystem(null);
        var data =
                JsonUtils.decode(
                        """
                        {"subId":7603303,"mainId":76033,"finishCond":[
                          {"type":"QUEST_CONTENT_FINISH_ANY_FOOD_COOK",
                           "param":[133601030,30001],"param_str":"108880,108881"}],"failCond":[]}
                        """,
                        QuestData.class);
        var quest = new GameQuest(null, data);
        var condition = data.getFinishCond().getFirst();
        assertFalse(system.triggerContent(quest, condition, "", 133601031, 30001, 108880));
        assertFalse(system.triggerContent(quest, condition, "", 133601030, 30002, 108880));
        assertFalse(system.triggerContent(quest, condition, "", 133601030, 30001, 108895));
        assertTrue(system.triggerContent(quest, condition, "", 133601030, 30001, 108880));
        assertTrue(system.triggerContent(quest, condition, "", 133601030, 30001, 108881));
    }

    private static GameMainQuest savedParent(GameQuest... children) {
        var parent = new GameMainQuest();
        setPersistedField(parent, "parentQuestId", PARENT);
        var saved = new HashMap<Integer, GameQuest>();
        for (var child : children) saved.put(child.getSubQuestId(), child);
        setPersistedField(parent, "childQuests", saved);
        return parent;
    }

    private static GameQuest savedChild(int id, QuestState state) {
        var child = new GameQuest();
        setPersistedField(child, "subQuestId", id);
        setPersistedField(child, "mainQuestId", PARENT);
        child.setState(state);
        return child;
    }

    private static void setPersistedField(Object target, String name, Object value) {
        try {
            var field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static QuestData quest(int id, int order, boolean rewind) {
        return JsonUtils.decode(
                """
                {"subId":%d,"mainId":%d,"order":%d,"isRewind":%b,
                 "guide":{"guideScene":3},"finishCond":[],"failCond":[]}
                """
                        .formatted(id, PARENT, order, rewind),
                QuestData.class);
    }

    private static RewindData rewindAt(String point) {
        return JsonUtils.decode("{\"avatar\":{\"pos\":\"%s\"}}".formatted(point), RewindData.class);
    }

    private static <K, V> void restore(Map<K, V> map, K key, V previous) {
        if (previous == null) map.remove(key);
        else map.put(key, previous);
    }
}
