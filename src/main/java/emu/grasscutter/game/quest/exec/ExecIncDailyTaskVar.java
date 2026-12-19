package emu.grasscutter.game.quest.exec;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestValueExec;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.handlers.QuestExecHandler;

/** Increments a persisted daily-task variable ({@code [dailyTaskId, varIndex(, delta=1)]}). */
@QuestValueExec(QuestExec.QUEST_EXEC_INC_DAILY_TASK_VAR)
public final class ExecIncDailyTaskVar extends QuestExecHandler {
    @Override
    public boolean execute(GameQuest quest, QuestData.QuestExecParam condition, String... args) {
        if (args.length < 2) return false;
        final int taskId;
        final int varIndex;
        final int delta;
        try {
            taskId = Integer.parseInt(args[0].trim());
            varIndex = Integer.parseInt(args[1].trim());
            delta = (args.length >= 3 && !args[2].isBlank()) ? Integer.parseInt(args[2].trim()) : 1;
        } catch (NumberFormatException ignored) {
            return false;
        }
        var manager = quest.getOwner().getDailyTaskManager();
        if (manager == null) return false;
        manager.incDailyTaskVar(taskId, varIndex, delta);
        return true;
    }
}
