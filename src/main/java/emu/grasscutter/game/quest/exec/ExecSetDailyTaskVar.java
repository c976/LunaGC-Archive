package emu.grasscutter.game.quest.exec;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestValueExec;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.handlers.QuestExecHandler;

/** Sets a persisted daily-task variable ({@code [dailyTaskId, varIndex, value]}). */
@QuestValueExec(QuestExec.QUEST_EXEC_SET_DAILY_TASK_VAR)
public final class ExecSetDailyTaskVar extends QuestExecHandler {
    @Override
    public boolean execute(GameQuest quest, QuestData.QuestExecParam condition, String... args) {
        if (args.length < 3) return false;
        final int taskId;
        final int varIndex;
        final int value;
        try {
            taskId = Integer.parseInt(args[0].trim());
            varIndex = Integer.parseInt(args[1].trim());
            value = Integer.parseInt(args[2].trim());
        } catch (NumberFormatException ignored) {
            return false;
        }
        var manager = quest.getOwner().getDailyTaskManager();
        if (manager == null) return false;
        manager.setDailyTaskVar(taskId, varIndex, value);
        return true;
    }
}
