package emu.grasscutter.data.excels.achievement;

import emu.grasscutter.data.*;
import emu.grasscutter.data.excels.BattlePassMissionData;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import lombok.Getter;

@Getter
@ResourceType(name = "AchievementExcelConfigData.json")
public class AchievementData extends GameResource {
    private static final AtomicBoolean isDivided = new AtomicBoolean();
    private int goalId;
    private int preStageAchievementId;
    private Set<Integer> groupAchievementIdList = new HashSet<>();
    private boolean isParent;
    private long titleTextMapHash;
    private long descTextMapHash;
    private int finishRewardId;
    private boolean isDeleteWatcherAfterFinish;
    private int id;
    private BattlePassMissionData.TriggerConfig triggerConfig;
    private int progress;
    private boolean isDisuse;

    public static void divideIntoGroups() {
        if (isDivided.compareAndSet(false, true)) {
            linkStages(GameData.getAchievementDataMap().values());
        }
    }

    static void linkStages(Collection<AchievementData> rows) {
        var stages = new HashMap<Integer, AchievementData>();
        var children = new HashMap<Integer, List<Integer>>();
        for (var row : rows) {
            if (!row.isUsed()) continue;
            stages.put(row.getId(), row);
            row.groupAchievementIdList.clear();
        }
        for (var row : stages.values()) {
            if (stages.containsKey(row.preStageAchievementId)) {
                children.computeIfAbsent(row.preStageAchievementId, id -> new ArrayList<>())
                        .add(row.getId());
            }
        }

        // IDs do not have to be adjacent. Follow the authored predecessor and all its successors.
        var visited = new HashSet<Integer>();
        for (int start : stages.keySet()) {
            if (visited.contains(start)) continue;
            var pending = new ArrayDeque<Integer>();
            var group = new HashSet<Integer>();
            pending.add(start);
            while (!pending.isEmpty()) {
                int id = pending.removeFirst();
                if (!visited.add(id)) continue;
                group.add(id);
                var stage = stages.get(id);
                var successors = children.getOrDefault(id, List.of());
                stage.isParent = successors.isEmpty();
                pending.addAll(successors);
                if (stages.containsKey(stage.preStageAchievementId))
                    pending.add(stage.preStageAchievementId);
            }
            if (group.size() > 1) {
                for (int id : group) stages.get(id).groupAchievementIdList.addAll(group);
            }
        }
    }

    public boolean hasPreStageAchievement() {
        return this.preStageAchievementId != 0;
    }

    public boolean hasGroupAchievements() {
        return !this.groupAchievementIdList.isEmpty();
    }

    public boolean isUsed() {
        return !this.isDisuse;
    }

    public Set<Integer> getGroupAchievementIdList() {
        return this.groupAchievementIdList.stream().collect(Collectors.toUnmodifiableSet());
    }

    public Set<Integer> getExcludedGroupAchievementIdList() {
        return this.groupAchievementIdList.stream()
                .filter(integer -> integer != this.getId())
                .collect(Collectors.toUnmodifiableSet());
    }
}
