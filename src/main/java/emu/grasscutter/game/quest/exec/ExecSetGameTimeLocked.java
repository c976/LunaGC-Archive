package emu.grasscutter.game.quest.exec;

import emu.grasscutter.data.excels.quest.QuestData.QuestExecParam;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.handlers.QuestExecHandler;

@QuestValueExec(QuestExec.QUEST_EXEC_SET_IS_GAME_TIME_LOCKED)
public final class ExecSetGameTimeLocked extends QuestExecHandler {
    @Override
    public boolean execute(GameQuest quest, QuestExecParam condition, String... paramStr) {
        final boolean locked;
        if (paramStr.length == 0 && quest.getMainQuestId() == 10101) {
            // The native Lisa dungeon failure cleanup omits its legacy false flag.
            int subQuestId = quest.getSubQuestId();
            if (subQuestId != 1010111
                    && subQuestId != 1010112
                    && subQuestId != 1010113
                    && subQuestId != 1010116) return false;
            locked = false;
        } else {
            if (paramStr.length != 1 || !("0".equals(paramStr[0]) || "1".equals(paramStr[0])))
                return false;
            locked = "1".equals(paramStr[0]);
        }
        var world = quest.getOwner().getWorld();
        if (world == null) return false;
        world.lockTime(locked);
        return true;
    }
}
