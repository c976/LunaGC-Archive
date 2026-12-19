package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestCond.QUEST_COND_PLAYER_LEVEL_EQUAL_GREATER;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.utils.JsonUtils;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class QuestGateRegressionTest {
    @Test
    void discoveringQuestsAtAHigherRankFindsBothNativeThresholds() {
        var amber = JsonUtils.decode("{subId:48101,mainId:481}", QuestData.class);
        var razor = JsonUtils.decode("{subId:45101,mainId:451}", QuestData.class);
        var index = GameData.getBeginCondQuestMap();
        String amberKey =
                QuestData.questConditionKey(QUEST_COND_PLAYER_LEVEL_EQUAL_GREATER, 8, null);
        String razorKey =
                QuestData.questConditionKey(QUEST_COND_PLAYER_LEVEL_EQUAL_GREATER, 21, null);
        var oldAmber = index.put(amberKey, List.of(amber));
        var oldRazor = index.put(razorKey, List.of(razor));
        try {
            assertFalse(QuestManager.questsAtOrBelowAdventureRank(7).contains(amber));
            assertTrue(QuestManager.questsAtOrBelowAdventureRank(9).contains(amber));
            assertFalse(QuestManager.questsAtOrBelowAdventureRank(20).contains(razor));
            var afterJump = QuestManager.questsAtOrBelowAdventureRank(22);
            assertTrue(afterJump.containsAll(List.of(amber, razor)));
        } finally {
            if (oldAmber == null) index.remove(amberKey);
            else index.put(amberKey, oldAmber);
            if (oldRazor == null) index.remove(razorKey);
            else index.put(razorKey, oldRazor);
        }
    }

    @Test
    void nativePuzzleTagIsInactiveForAPlayerWithoutThatSceneTagSet() {
        var player = new Player();
        var progress = player.getProgressManager();
        // Scene 3 group 133301038 branches on tags 1101 and 1103.
        assertFalse(progress.checkSceneTag(3, 1101));
        player.getSceneTags().put(3, new HashSet<>(List.of(1101)));
        assertTrue(progress.checkSceneTag(3, 1101));
        assertFalse(progress.checkSceneTag(3, 1103));
        assertFalse(progress.checkSceneTag(4, 1101));
    }
}
