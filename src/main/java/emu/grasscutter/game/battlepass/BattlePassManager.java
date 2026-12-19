package emu.grasscutter.game.battlepass;

import dev.morphia.annotations.*;
import emu.grasscutter.*;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.*;
import emu.grasscutter.net.proto.BattlePassRewardTakeOptionOuterClass.BattlePassRewardTakeOption;
import emu.grasscutter.net.proto.BattlePassScheduleOuterClass.BattlePassSchedule;
import emu.grasscutter.net.proto.BattlePassUnlockStatusOuterClass.BattlePassUnlockStatus;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.packet.send.*;
import java.util.*;
import lombok.Getter;
import org.bson.types.ObjectId;

@Entity(value = "battlepass", useDiscriminator = false)
public class BattlePassManager extends BasePlayerDataManager {
    @Id @Getter private ObjectId id;

    @Indexed private int ownerUid;
    @Getter private int point;
    @Getter private int cyclePoints; // Weekly maximum cap
    @Getter private int level;

    @Getter private boolean viewed;
    private boolean paid;

    private Map<Integer, BattlePassMission> missions;
    private Map<Integer, BattlePassReward> takenRewards;

    @Deprecated // Morphia only
    public BattlePassManager() {}

    public BattlePassManager(Player player) {
        super(player);
        this.ownerUid = player.getUid();
    }

    public void setPlayer(Player player) {
        this.player = player;
        this.ownerUid = player.getUid();
    }

    public void updateViewed() {
        this.viewed = true;
    }

    public boolean setLevel(int level) {
        if (level >= 0 && level <= GameConstants.BATTLE_PASS_MAX_LEVEL) {
            this.level = level;
            this.point = 0;
            this.player.sendPacket(new PacketBattlePassCurScheduleUpdateNotify(this.player));
            return true;
        }
        return false;
    }

    public void addPoints(int points) {
        this.addPointsDirectly(points, false);

        this.player.sendPacket(new PacketBattlePassCurScheduleUpdateNotify(player));
        this.save();
    }

    public void addPointsDirectly(int points, boolean isWeekly) {
        int amount = points;

        if (isWeekly) {
            amount = Math.min(amount, GameConstants.BATTLE_PASS_POINT_PER_WEEK - this.cyclePoints);
        }

        if (amount <= 0) {
            return;
        }

        long total = this.point + (long) amount;
        if (isWeekly) this.cyclePoints += amount;

        int remainingLevels = Math.max(0, GameConstants.BATTLE_PASS_MAX_LEVEL - this.level);
        int levelups =
                (int) Math.min(total / GameConstants.BATTLE_PASS_POINT_PER_LEVEL, remainingLevels);
        this.level += levelups;
        this.point =
                levelups == remainingLevels
                        ? 0
                        : (int) (total % GameConstants.BATTLE_PASS_POINT_PER_LEVEL);
    }

    public Map<Integer, BattlePassMission> getMissions() {
        if (this.missions == null) this.missions = new HashMap<>();
        return this.missions;
    }

    // Will return a new empty mission if the mission id is not found
    public BattlePassMission loadMissionById(int id) {
        return getMissions().computeIfAbsent(id, i -> new BattlePassMission(i));
    }

    public boolean hasMission(int id) {
        return getMissions().containsKey(id);
    }

    public boolean isPaid() {
        return this.paid;
    }

    public void setPaid(boolean paid) {
        this.paid = paid;
    }

    public Map<Integer, BattlePassReward> getTakenRewards() {
        if (this.takenRewards == null) this.takenRewards = new HashMap<>();
        return this.takenRewards;
    }

    // Mission triggers
    public void triggerMission(WatcherTriggerType triggerType) {
        getPlayer().getServer().getBattlePassSystem().triggerMission(getPlayer(), triggerType);
    }

    public void triggerMission(WatcherTriggerType triggerType, int param, int progress) {
        getPlayer()
                .getServer()
                .getBattlePassSystem()
                .triggerMission(getPlayer(), triggerType, param, progress);
    }

    // Handlers
    public void takeMissionPoint(List<Integer> missionIdList) {
        // Obvious exploit check
        if (missionIdList.size() > GameData.getBattlePassMissionDataMap().size()) {
            return;
        }

        List<BattlePassMission> updatedMissions = new ArrayList<>(missionIdList.size());

        for (int id : missionIdList) {
            // Skip if we dont have this mission
            if (!this.hasMission(id)) {
                continue;
            }

            BattlePassMission mission = this.loadMissionById(id);

            var data = mission.getData();
            if (data == null) {
                this.getMissions().remove(mission.getId());
                continue;
            }
            if (!data.isValidRefreshType()) continue;

            // Take reward
            if (mission.getStatus() == BattlePassMissionStatus.MISSION_STATUS_FINISHED) {
                this.addPointsDirectly(data.getAddPoint(), data.isCycleRefresh());
                mission.setStatus(BattlePassMissionStatus.MISSION_STATUS_POINT_TAKEN);

                updatedMissions.add(mission);
            }
        }

        if (!updatedMissions.isEmpty()) {
            // Save to db
            this.save();

            // Packet
            getPlayer().sendPacket(new PacketBattlePassMissionUpdateNotify(updatedMissions));
            getPlayer().sendPacket(new PacketBattlePassCurScheduleUpdateNotify(getPlayer()));
        }
    }

    public synchronized void takeReward(List<BattlePassRewardTakeOption> takeOptions) {
        var player = getPlayer();
        var claimed = new ArrayList<BattlePassRewardTakeOption>();
        var granted = new ArrayList<GameItem>();
        int failure = Retcode.RET_SUCC_VALUE;

        for (var option : takeOptions) {
            if (option == null || !option.hasTag()) continue;
            var tag = option.getTag();
            int rewardId = tag.getRewardId();
            if (getTakenRewards().containsKey(rewardId)) continue;
            var status = BattlePassCompatHelper.rewardStatus(this, tag.getLevel(), rewardId);
            if (status == BattlePassUnlockStatus.BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_INVALID)
                continue;

            List<GameItem> items = buildRewardItems(rewardId, option.getOptionIdx());
            if (items.isEmpty()) continue;

            boolean paid =
                    status == BattlePassUnlockStatus.BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_PAID;
            var reason =
                    paid ? ActionReason.BattlePassPaidReward : ActionReason.BattlePassLevelReward;
            if (!player.getInventory().addItems(items, reason).allAccepted()) {
                failure = Retcode.RET_ITEM_EXCEED_LIMIT_VALUE;
                continue;
            }

            getTakenRewards().put(rewardId, new BattlePassReward(tag.getLevel(), rewardId, paid));
            claimed.add(option.toBuilder().setTag(tag.toBuilder().setUnlockStatus(status)).build());
            granted.addAll(items);
        }

        if (!claimed.isEmpty()) {
            save();
            player.sendPacket(new PacketBattlePassCurScheduleUpdateNotify(player));
        }
        player.sendPacket(
                new PacketTakeBattlePassRewardRsp(
                        claimed, granted, claimed.isEmpty() ? failure : Retcode.RET_SUCC_VALUE));

        if (!claimed.isEmpty()) {
            player.sendPacket(new PacketBeyondBattlePassCurScheduleUpdateNotify(player));
        }
    }

    private static List<GameItem> buildRewardItems(int rewardId, int choiceIndex) {
        var reward = GameData.getRewardDataMap().get(rewardId);
        if (reward == null || reward.getRewardItemList() == null) return List.of();

        var items = new ArrayList<GameItem>();
        try {
            for (ItemParamData entry : reward.getRewardItemList()) {
                if (entry == null || entry.getItemId() <= 0) continue;
                var definition = GameData.getItemDataMap().get(entry.getItemId());
                if (definition == null) return List.of();

                if (definition.getMaterialType() == MaterialType.MATERIAL_SELECTABLE_CHEST) {
                    var selected =
                            BattlePassSelectChestHelper.resolveItems(
                                    definition, choiceIndex, entry.getItemCount());
                    if (selected.isEmpty()) return List.of();
                    items.addAll(selected);
                } else {
                    int count =
                            BattlePassCompatHelper.scaledCount(
                                    entry.getItemId(), entry.getItemCount());
                    items.addAll(InventoryGrantBuilder.create(definition, count, 1));
                }
            }
        } catch (IllegalArgumentException | ArithmeticException e) {
            Grasscutter.getLogger().warn("Invalid battle pass reward {}", rewardId, e);
            return List.of();
        }
        return items;
    }

    /** A validated purchase quote, shared by GM and client-level purchases. */
    public record LevelPurchase(int levels, int cost) {}

    public static LevelPurchase quoteLevelPurchase(int currentLevel, int requestedLevels) {
        if (requestedLevels <= 0
                || currentLevel < 0
                || currentLevel >= GameConstants.BATTLE_PASS_MAX_LEVEL) {
            return new LevelPurchase(0, 0);
        }
        int levels = Math.min(requestedLevels, GameConstants.BATTLE_PASS_MAX_LEVEL - currentLevel);
        return new LevelPurchase(levels, levels * GameConstants.BATTLE_PASS_LEVEL_PRICE);
    }

    /**
     * Purchase levels through the same path for both the BP UI and GM command. A rejected or
     * cancelled primogem debit must not advance the BP level.
     */
    public synchronized int buyLevels(int requestedLevels) {
        LevelPurchase quote = quoteLevelPurchase(this.level, requestedLevels);
        if (quote.levels() == 0 || this.getPlayer() == null) return 0;

        Player player = this.getPlayer();
        int balance = player.getPrimogems();
        if (balance < quote.cost() || !player.setPrimogems(balance - quote.cost())) {
            return 0;
        }

        // Preserve the current fractional BP points when buying whole levels.
        this.level += quote.levels();
        player.save();
        this.save();
        player.sendPacket(new PacketBattlePassCurScheduleUpdateNotify(player));
        player.sendPacket(new PacketBeyondBattlePassCurScheduleUpdateNotify(player));
        return quote.levels();
    }

    public void resetDailyMissions() {
        var resetMissions = new ArrayList<BattlePassMission>();

        for (var mission : this.missions.values()) {
            if (mission.getData().getRefreshType() == null
                    || mission.getData().getRefreshType()
                            == BattlePassMissionRefreshType.BATTLE_PASS_MISSION_REFRESH_DAILY) {
                mission.setStatus(BattlePassMissionStatus.MISSION_STATUS_UNFINISHED);
                mission.setProgress(0);

                resetMissions.add(mission);
            }
        }

        this.getPlayer().sendPacket(new PacketBattlePassMissionUpdateNotify(resetMissions));
        this.getPlayer().sendPacket(new PacketBattlePassCurScheduleUpdateNotify(this.getPlayer()));
    }

    public void resetWeeklyMissions() {
        var resetMissions = resetWeeklyProgress();
        this.save();

        this.getPlayer().sendPacket(new PacketBattlePassMissionUpdateNotify(resetMissions));
        this.getPlayer().sendPacket(new PacketBattlePassCurScheduleUpdateNotify(this.getPlayer()));
    }

    List<BattlePassMission> resetWeeklyProgress() {
        this.cyclePoints = 0;
        var resetMissions = new ArrayList<BattlePassMission>();

        for (var mission : this.missions.values()) {
            if (mission.getData().getRefreshType()
                    == BattlePassMissionRefreshType
                            .BATTLE_PASS_MISSION_REFRESH_CYCLE_CROSS_SCHEDULE) {
                mission.setStatus(BattlePassMissionStatus.MISSION_STATUS_UNFINISHED);
                mission.setProgress(0);

                resetMissions.add(mission);
            }
        }

        return resetMissions;
    }

    //
    public BattlePassSchedule getScheduleProto() {
        // LunaGC/0be043a path: schedule 6700 + reward plans. The old inline 2700 proto had no
        // reward-plan options, so the client showed an empty track and a ~3000-day timer.
        return SafeBattlePassSchedule.build(this);
    }

    public void save() {
        DatabaseHelper.saveBattlePass(this);
    }
}
