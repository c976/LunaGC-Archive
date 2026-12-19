package emu.grasscutter.game.quest.exec;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestGroupSuite;
import emu.grasscutter.game.quest.QuestValueExec;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.handlers.QuestExecHandler;
import emu.grasscutter.game.world.Scene;
import java.util.Arrays;

/** Register the resource's dynamic groups in the quest owner's current scene. */
@QuestValueExec(QuestExec.QUEST_EXEC_REGISTER_DYNAMIC_GROUP_ONLY)
public final class ExecRegisterDynamicGroupOnly extends QuestExecHandler {
    @Override
    public boolean execute(GameQuest quest, QuestData.QuestExecParam condition, String... params) {
        int[] groups = parseGroupIds(params);
        if (groups.length == 0) return false;

        var owner = quest.getOwner();
        var scene = owner.getScene();
        if (scene == null || scene.getWorld().getHost() != owner) return false;
        var scripts = scene.getScriptManager();
        if (scripts.isDestroyed()) return false;
        if (scripts.isInit()) return registerGroups(quest, scene, groups);

        var state = quest.getState();
        scripts.whenInitialized(ready -> {
            if (!ready) return;
            scene.getScheduler()
                    .scheduleDelayedTask(
                            () -> {
                                if (!scripts.isDestroyed()
                                        && owner.getScene() == scene
                                        && quest.getState() == state) {
                                    registerGroups(quest, scene, groups);
                                }
                            },
                            1);
        });
        return true;
    }

    static int[] parseGroupIds(String... params) {
        if (params == null || params.length != 1 || params[0] == null) return new int[0];
        try {
            var ids =
                    Arrays.stream(params[0].split(",", -1))
                            .map(String::trim)
                            .mapToInt(Integer::parseInt)
                            .distinct()
                            .toArray();
            return Arrays.stream(ids).allMatch(id -> id > 0) ? ids : new int[0];
        } catch (NumberFormatException ignored) {
            return new int[0];
        }
    }

    static boolean registerGroups(GameQuest quest, Scene scene, int... groups) {
        var parent = quest.getMainQuest();
        boolean success = true;
        boolean changed = false;
        for (int group : groups) {
            int initialSuite = scene.loadDynamicGroup(group);
            if (initialSuite < 0) {
                success = false;
                continue;
            }
            changed |=
                    parent.rememberRegisteredGroup(
                            QuestGroupSuite.of()
                                    .scene(scene.getId())
                                    .group(group)
                                    .suite(initialSuite)
                                    .build());
        }
        if (changed) parent.save();
        return success;
    }
}
