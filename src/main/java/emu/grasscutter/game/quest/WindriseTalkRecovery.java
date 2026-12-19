package emu.grasscutter.game.quest;

import emu.grasscutter.game.quest.enums.LogicType;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.quest.enums.QuestState;
import java.util.HashSet;
import java.util.Set;

/** Recover only a legitimately stored Windrise talk whose completion event was interrupted. */
final class WindriseTalkRecovery {
    private static final Set<Integer> TALK_IDS = Set.of(30902, 30904);

    private WindriseTalkRecovery() {}

    static int completedTalk(GameMainQuest parent) {
        if (parent == null
                || parent.getParentQuestId() != 311
                || parent.isFinished()
                || parent.getTalks() == null) return 0;
        var quest = parent.getChildQuestById(31101);
        if (quest == null || quest.getState() != QuestState.QUEST_STATE_UNFINISHED) return 0;
        var data = quest.getQuestData();
        if (data == null
                || data.getFinishCondComb() != LogicType.LOGIC_OR
                || data.getFinishCond() == null
                || data.getFinishCond().size() != 2) return 0;

        var authored = new HashSet<Integer>();
        for (var condition : data.getFinishCond()) {
            if (condition == null
                    || condition.getType() != QuestContent.QUEST_CONTENT_COMPLETE_TALK
                    || condition.getParam() == null
                    || condition.getParam().length == 0) return 0;
            authored.add(condition.getParam()[0]);
        }
        if (!authored.equals(TALK_IDS)) return 0;
        if (parent.getTalks().containsKey(30904)) return 30904;
        return parent.getTalks().containsKey(30902) ? 30902 : 0;
    }
}
