package emu.grasscutter.game.activity;

import dev.morphia.annotations.*;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.activity.ActivityWatcherData;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.InventoryGrantBuilder;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.proto.ActivityWatcherInfoOuterClass;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.packet.send.PacketActivityUpdateWatcherNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

@Entity("activities")
@Data
@FieldDefaults(level = AccessLevel.PRIVATE)
@Builder(builderMethodName = "of")
@NoArgsConstructor(access = AccessLevel.PRIVATE)
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public class PlayerActivityData {
    @Id String id;
    int uid;
    int activityId;
    Map<Integer, WatcherInfo> watcherInfoMap;

    /** the detail data of each type of activity (Json format) */
    String detail;

    @Transient Player player;
    @Transient ActivityHandler activityHandler;

    public static PlayerActivityData getByPlayer(Player player, int activityId) {
        return DatabaseHelper.getPlayerActivityData(player.getUid(), activityId);
    }

    public void save() {
        DatabaseHelper.savePlayerActivityData(this);
    }

    public synchronized void addWatcherProgress(int watcherId) {
        addWatcherProgress(watcherId, 1);
    }

    public synchronized void addWatcherProgress(int watcherId, int delta) {
        var watcherInfo = watcherInfoMap.get(watcherId);
        if (watcherInfo == null) {
            return;
        }

        if (watcherInfo.curProgress >= watcherInfo.totalProgress) {
            return;
        }

        watcherInfo.curProgress =
                Math.min(watcherInfo.curProgress + Math.max(delta, 1), watcherInfo.totalProgress);
        getPlayer().sendPacket(new PacketActivityUpdateWatcherNotify(activityId, watcherInfo));
    }

    public List<ActivityWatcherInfoOuterClass.ActivityWatcherInfo> getAllWatcherInfoList() {
        return watcherInfoMap.values().stream().map(WatcherInfo::toProto).toList();
    }

    public void setDetail(Object detail) {
        this.detail = JsonUtils.encode(detail);
    }

    public Retcode takeWatcherReward(int watcherId) {
        WatcherInfo watcher;
        int rewardId;
        synchronized (this) {
            watcher = watcherInfoMap == null ? null : watcherInfoMap.get(watcherId);
            if (watcher == null) return Retcode.RET_ACTIVITY_ITEM_ERROR;
            if (watcher.isTakenReward()) return Retcode.RET_ACTIVITY_WATCHER_REWARD_TAKEN;
            if (watcher.rewardClaimInProgress) return Retcode.RET_FAIL;
            var metadata = watcher.getMetadata();
            if (metadata == null || metadata.getRewardID() <= 0) {
                return Retcode.RET_ACTIVITY_ITEM_ERROR;
            }
            // Keep the target recorded with the player's progress. Older records without a target
            // still have to meet the configured requirement.
            int required =
                    watcher.totalProgress > 0 ? watcher.totalProgress : metadata.getProgress();
            if (watcher.curProgress < required) {
                return Retcode.RET_ACTIVITY_WATCHER_REWARD_NOT_FINISHED;
            }
            rewardId = metadata.getRewardID();
            watcher.rewardClaimInProgress = true;
        }

        try {
            var reward = GameData.getRewardDataMap().get(rewardId);
            if (reward == null) return Retcode.RET_ACTIVITY_ITEM_ERROR;
            List<GameItem> rewards = new ArrayList<>();
            try {
                for (var item : reward.getAllRewardItems()) {
                    rewards.addAll(
                            InventoryGrantBuilder.create(
                                    GameData.getItemDataMap().get(item.getId()),
                                    item.getCount(),
                                    1));
                }
            } catch (IllegalArgumentException invalidReward) {
                return Retcode.RET_ACTIVITY_ITEM_ERROR;
            }
            if (rewards.isEmpty()) return Retcode.RET_ACTIVITY_ITEM_ERROR;

            // Inventory insertion can trigger watchers. Do not hold the activity monitor here.
            var receipt = player.getInventory().addItems(rewards, ActionReason.ActivityWatcher);
            if (!receipt.allAccepted()) {
                if (receipt.entries().isEmpty()) return Retcode.RET_FAIL;
                return switch (receipt.entries().getFirst().status()) {
                    case CAPACITY_FULL -> Retcode.RET_PACK_EXCEED_MAX_WEIGHT;
                    case STACK_LIMIT -> Retcode.RET_ITEM_EXCEED_LIMIT;
                    default -> Retcode.RET_FAIL;
                };
            }

            synchronized (this) {
                watcher.setTakenReward(true);
            }
            save();
            player.sendPacket(new PacketActivityUpdateWatcherNotify(activityId, watcher));
            return Retcode.RET_SUCC;
        } finally {
            synchronized (this) {
                watcher.rewardClaimInProgress = false;
            }
        }
    }

    @Entity
    @Data
    @FieldDefaults(level = AccessLevel.PRIVATE)
    @Builder(builderMethodName = "of")
    @NoArgsConstructor(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PACKAGE)
    public static class WatcherInfo {
        int watcherId;
        int totalProgress;
        int curProgress;
        boolean isTakenReward;
        @Transient transient boolean rewardClaimInProgress;

        /**
         * @return True when the progress of this watcher has reached the total progress.
         */
        public boolean isFinished() {
            return this.curProgress >= this.totalProgress;
        }

        public static WatcherInfo init(ActivityWatcher watcher) {
            var watcherData = watcher.getActivityWatcherData();
            var progress = watcherData != null ? watcherData.getProgress() : 0;

            return WatcherInfo.of()
                    .watcherId(watcher.getWatcherId())
                    .totalProgress(progress)
                    .isTakenReward(false)
                    .build();
        }

        public ActivityWatcherData getMetadata() {
            return GameData.getActivityWatcherDataMap().get(watcherId);
        }

        public ActivityWatcherInfoOuterClass.ActivityWatcherInfo toProto() {
            return ActivityWatcherInfoOuterClass.ActivityWatcherInfo.newBuilder()
                    .setWatcherId(watcherId)
                    .setCurProgress(curProgress)
                    .setTotalProgress(totalProgress)
                    .setIsTakenReward(isTakenReward)
                    .build();
        }
    }
}
