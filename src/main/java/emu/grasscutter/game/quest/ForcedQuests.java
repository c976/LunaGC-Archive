package emu.grasscutter.game.quest;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.exec.ExecUnlockPoint;
import emu.grasscutter.server.packet.send.PacketFinishedParentQuestUpdateNotify;
import emu.grasscutter.utils.FileUtils;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class ForcedQuests {
    private ForcedQuests() {}

    private static final int BATCH = 512;

    private static List<Integer> allMainQuests;

    private static Map<Integer, Integer> mainQuestBySubQuest;

    public static synchronized List<Integer> allMainQuests() {
        if (allMainQuests != null) return allMainQuests;

        var ids = new ArrayList<Integer>();
        try {
            var raw = FileUtils.readResource("/quests/main_quest_ids.txt");
            for (var line : new String(raw, StandardCharsets.UTF_8).split("\\R")) {
                line = line.trim();
                if (line.isEmpty()) continue;
                try {
                    ids.add(Integer.parseInt(line));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (Exception e) {
            Grasscutter.getLogger().error("Could not read the bundled main quest id list.", e);
        }
        allMainQuests = ids;
        return ids;
    }

    public static void notify(Player player, Collection<Integer> questIds) {
        var batch = new ArrayList<Integer>(BATCH);
        for (var id : questIds) {
            batch.add(id);
            if (batch.size() == BATCH) {
                send(player, batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) send(player, batch);
    }

    public static int apply(Player player, Collection<Integer> questIds) {
        var forced = player.getForcedFinishedQuests();
        int before = forced.size();
        forced.addAll(questIds);

        var finishActions = finishActionsOf(questIds);
        unlockPoints(player, finishActions);
        applySceneTags(player, finishActions);

        player.save();
        notify(player, questIds);
        return forced.size() - before;
    }

    private record FinishAction(int mainQuestId, QuestExec type, String[] param) {}

    private record SceneTag(int sceneId, int tagId) {}

    private static List<FinishAction> finishActionsOf(Collection<Integer> mainQuestIds) {
        return mainQuestIds.stream()
                .sorted()
                .map(mainQuestId -> GameData.getMainQuestDataMap().get((int) mainQuestId))
                .filter(Objects::nonNull)
                .flatMap(
                        mainQuest ->
                                Arrays.stream(mainQuest.getSubQuests())
                                        .sorted(Comparator.comparingInt(MainQuestData.SubQuestData::getOrder))
                                        .map(MainQuestData.SubQuestData::getFinishExec)
                                        .filter(Objects::nonNull)
                                        .flatMap(List::stream)
                                        .filter(exec -> exec != null && exec.getType() != null && exec.getParam() != null)
                                        .map(exec -> new FinishAction(mainQuest.getId(), exec.getType(), exec.getParam())))
                .toList();
    }

    private static void unlockPoints(Player player, List<FinishAction> finishActions) {
        finishActions.stream()
                .filter(action -> action.type() == QuestExec.QUEST_EXEC_UNLOCK_POINT && action.param().length >= 2)
                .forEach(action -> ExecUnlockPoint.unlock(player, action.mainQuestId(), action.param()));
    }

    private static void applySceneTags(Player player, List<FinishAction> finishActions) {
        var finalStates = new LinkedHashMap<SceneTag, Boolean>();
        for (var action : finishActions) {
            boolean added = action.type() == QuestExec.QUEST_EXEC_ADD_SCENE_TAG;
            if (!added && action.type() != QuestExec.QUEST_EXEC_DEL_SCENE_TAG) continue;

            var param = Arrays.stream(action.param()).filter(value -> !value.isBlank()).mapToInt(Integer::parseInt).toArray();
            if (param.length < 2) continue;
            finalStates.put(new SceneTag(param[0], param[1]), added);
        }

        var progress = player.getProgressManager();
        finalStates.forEach(
                (sceneTag, added) -> {
                    var present =
                            player.getSceneTags().getOrDefault(sceneTag.sceneId(), Set.of()).contains(sceneTag.tagId());
                    if (added && !present) {
                        progress.addSceneTag(sceneTag.sceneId(), sceneTag.tagId());
                    } else if (!added && present) {
                        progress.delSceneTag(sceneTag.sceneId(), sceneTag.tagId());
                    }
                });
    }

    public static boolean isForceFinished(Player player, int subQuestId) {
        var forced = player.getForcedFinishedQuests();
        if (forced == null || forced.isEmpty()) return false;

        var mainQuestId = mainQuestOf(subQuestId);
        return mainQuestId != null && forced.contains(mainQuestId);
    }

    private static synchronized Integer mainQuestOf(int subQuestId) {
        if (mainQuestBySubQuest == null) {
            var mainQuests = new HashMap<Integer, Integer>();
            GameData.getMainQuestDataMap()
                    .values()
                    .forEach(
                            mainQuest ->
                                    Arrays.stream(mainQuest.getSubQuests())
                                            .forEach(subQuest -> mainQuests.put(subQuest.getSubId(), mainQuest.getId())));
            mainQuestBySubQuest = mainQuests;
        }
        return mainQuestBySubQuest.get(subQuestId);
    }

    private static void send(Player player, List<Integer> ids) {
        var arr = new int[ids.size()];
        for (int i = 0; i < ids.size(); i++) arr[i] = ids.get(i);
        player.sendPacket(new PacketFinishedParentQuestUpdateNotify(arr));
    }
}
