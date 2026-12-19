package emu.grasscutter.game.quest.exec;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.handlers.QuestExecHandler;

/** ["i1,i2,...", "v1,v2,..."]: sets several quest variables of the main quest at once. */
@QuestValueExec(QuestExec.QUEST_EXEC_BATCH_SET_QUEST_VAR)
public final class ExecBatchSetQuestVar extends QuestExecHandler {
    @Override
    public boolean execute(
            GameQuest quest, QuestData.QuestExecParam condition, String... paramStr) {
        if (paramStr.length < 2) return false;
        String[] indexes = paramStr[0].split(",", -1);
        String[] values = paramStr[1].split(",", -1);
        if (indexes.length != values.length) return false;
        var mainQuest = quest.getMainQuest();
        int[] parsedIndexes = new int[indexes.length];
        int[] parsedValues = new int[values.length];
        try {
            for (int i = 0; i < indexes.length; i++) {
                parsedIndexes[i] = Integer.parseInt(indexes[i].trim());
                parsedValues[i] = Integer.parseInt(values[i].trim());
                if (!mainQuest.hasQuestVarSlot(parsedIndexes[i])) return false;
            }
        } catch (NumberFormatException ignored) {
            return false;
        }
        for (int i = 0; i < indexes.length; i++) {
            mainQuest.setQuestVar(parsedIndexes[i], parsedValues[i]);
        }
        mainQuest.save();
        return true;
    }
}
