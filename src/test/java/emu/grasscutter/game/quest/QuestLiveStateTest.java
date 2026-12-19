package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_COMPLETE_TALK;
import static emu.grasscutter.game.quest.enums.QuestState.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class QuestLiveStateTest {
    private static final Gson GSON = new Gson();

    @Test
    void reattachingStoredParentRestoresItsTransientManager() throws ReflectiveOperationException {
        var player = new Player();
        var parent = loadParent(player);

        assertNull(parent.getQuestManager());
        parent.setOwner(player);
        assertSame(player, parent.getOwner());
        assertSame(player.getQuestManager(), parent.getQuestManager());
    }

    @Test
    void latestFlavorQuestStateSelectsTheCorrectDialogueBranch()
            throws ReflectiveOperationException {
        var player = new Player();
        var parent = loadParent(player);
        parent.setOwner(player);
        player.getQuestManager().getMainQuests().put(14044, parent);
        var flavorData =
                GSON.fromJson(
                        "{subId:1404417,mainId:14044,finishCond:[],failCond:[]}", QuestData.class);
        var previous = GameData.getQuestDataMap().put(1404417, flavorData);
        try {
            var flavor = new GameQuest(parent, flavorData);
            parent.getChildQuests().put(1404417, flavor);
            var choiceData =
                    GSON.fromJson(
                            """
                            {"subId":1404410,"mainId":14044,"finishCond":[
                              {"type":"QUEST_CONTENT_QUEST_STATE_EQUAL","param":[1404417,3]},
                              {"type":"QUEST_CONTENT_COMPLETE_TALK","param":[1404421,0]}],
                            "failCond":[
                              {"type":"QUEST_CONTENT_COMPLETE_TALK","param":[1404421,0]},
                              {"type":"QUEST_CONTENT_QUEST_STATE_NOT_EQUAL","param":[1404417,3]}]}
                            """,
                            QuestData.class);
            var choice = new GameQuest(parent, choiceData);
            var system = new QuestSystem(null);

            choice.setFailProgress(1, 1); // Previously latched before the flavor task finished.
            flavor.setState(QUEST_STATE_FINISHED);
            assertTrue(
                    GameMainQuest.updateContentProgress(
                            system,
                            choice,
                            choiceData.getFailCond(),
                            choice.getFailProgressList(),
                            QUEST_CONTENT_COMPLETE_TALK,
                            "",
                            1404421));
            assertArrayEquals(new int[] {1, 0}, choice.getFailProgressList());
            assertTrue(
                    GameMainQuest.updateContentProgress(
                            system,
                            choice,
                            choiceData.getFinishCond(),
                            choice.getFinishProgressList(),
                            QUEST_CONTENT_COMPLETE_TALK,
                            "",
                            1404421));
            assertArrayEquals(new int[] {1, 1}, choice.getFinishProgressList());
        } finally {
            if (previous == null) GameData.getQuestDataMap().remove(1404417);
            else GameData.getQuestDataMap().put(1404417, previous);
        }
    }

    private static GameMainQuest loadParent(Player player) throws ReflectiveOperationException {
        // Simulate Morphia filling persisted fields without calling the gameplay constructor.
        var parent = new GameMainQuest();
        setPersistedField(parent, "ownerUid", player.getUid());
        setPersistedField(parent, "parentQuestId", 14044);
        setPersistedField(parent, "childQuests", new HashMap<Integer, GameQuest>());
        return parent;
    }

    private static void setPersistedField(GameMainQuest parent, String name, Object value)
            throws ReflectiveOperationException {
        var field = GameMainQuest.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(parent, value);
    }
}
