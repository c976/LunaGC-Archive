package emu.grasscutter.game.quest.conditions;

import static emu.grasscutter.game.quest.enums.QuestCond.QUEST_COND_DAILY_TASK_VAR_GT;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.QuestValueCond;

@QuestValueCond(QUEST_COND_DAILY_TASK_VAR_GT)
public final class ConditionDailyTaskVarGreater extends BaseCondition {
    @Override
    public boolean execute(
            Player owner,
            QuestData questData,
            QuestData.QuestAcceptCondition condition,
            String paramStr,
            int... params) {
        if (owner == null
                || owner.getDailyTaskManager() == null
                || condition.getParam() == null
                || condition.getParam().length < 3) {
            return false;
        }
        int[] p = condition.getParam();
        return owner.getDailyTaskManager().getDailyTaskVar(p[0], p[1]) > p[2];
    }
}
