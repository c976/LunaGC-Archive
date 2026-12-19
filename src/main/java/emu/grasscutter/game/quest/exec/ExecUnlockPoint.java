package emu.grasscutter.game.quest.exec;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.handlers.QuestExecHandler;

@QuestValueExec(QuestExec.QUEST_EXEC_UNLOCK_POINT)
public class ExecUnlockPoint extends QuestExecHandler {
    @Override
    public boolean execute(GameQuest quest, QuestData.QuestExecParam condition, String... paramStr) {
        return unlock(quest.getOwner(), quest.getMainQuestId(), paramStr);
    }

    public static boolean unlock(Player player, int mainQuestId, String... paramStr) {
        int sceneId = Integer.parseInt(paramStr[0]);
        boolean isStatue = mainQuestId == 303 || mainQuestId == 352;
        var progress = player.getProgressManager();

        boolean unlocked = false;
        for (var pointId : paramStr[1].split(",")) {
            unlocked |= progress.unlockTransPoint(sceneId, Integer.parseInt(pointId.trim()), isStatue);
        }
        return unlocked;
    }
}
