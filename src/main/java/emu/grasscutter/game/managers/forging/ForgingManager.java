package emu.grasscutter.game.managers.forging;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.InventoryAddPolicy;
import emu.grasscutter.game.inventory.InventoryGrantBuilder;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.*;
import emu.grasscutter.net.proto.ForgeQueueDataOuterClass.ForgeQueueData;
import emu.grasscutter.net.proto.ForgeQueueManipulateReqOuterClass.ForgeQueueManipulateReq;
import emu.grasscutter.net.proto.ForgeQueueManipulateTypeOuterClass.ForgeQueueManipulateType;
import emu.grasscutter.net.proto.ForgeStartReqOuterClass.ForgeStartReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.event.player.PlayerForgeItemEvent;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.Utils;
import java.util.*;

public final class ForgingManager extends BasePlayerManager {

    public ForgingManager(Player player) {
        super(player);
    }

    /**********
     * Blueprint unlocking.
     **********/
    public boolean unlockForgingBlueprint(int id) {
        // Tell the client that this blueprint is now unlocked and add the unlocked item to the
        // player.
        if (!this.player.getUnlockedForgingBlueprints().add(id)) {
            return false; // Already unlocked
        }
        this.player.sendPacket(new PacketForgeFormulaDataNotify(id));
        return true;
    }

    /**********
     * Communicate forging information to the client.
     **********/
    private synchronized int determineNumberOfQueues() {
        int adventureRank = player.getLevel();
        return (adventureRank >= 15) ? 4 : (adventureRank >= 10) ? 3 : (adventureRank >= 5) ? 2 : 1;
    }

    private synchronized Map<Integer, ForgeQueueData> determineCurrentForgeQueueData() {
        Map<Integer, ForgeQueueData> res = new HashMap<>();
        int currentTime = Utils.getCurrentSeconds();

        // Create queue information for all active forges.
        for (int i = 0; i < this.player.getActiveForges().size(); i++) {
            ActiveForgeData activeForge = this.player.getActiveForges().get(i);

            ForgeQueueData data =
                    ForgeQueueData.newBuilder()
                            .setQueueId(i + 1)
                            .setForgeId(activeForge.getForgeId())
                            .setFinishCount(activeForge.getFinishedCount(currentTime))
                            .setUnfinishCount(activeForge.getUnfinishedCount(currentTime))
                            .setTotalFinishTimestamp(activeForge.getTotalFinishTimestamp())
                            .setNextFinishTimestamp(activeForge.getNextFinishTimestamp(currentTime))
                            .setAvatarId(activeForge.getAvatarId())
                            .build();

            res.put(i + 1, data);
        }

        return res;
    }

    public synchronized void sendForgeDataNotify() {
        // Determine the number of queues and unlocked items.
        int numQueues = this.determineNumberOfQueues();
        var unlockedItems = this.player.getUnlockedForgingBlueprints();
        var queueData = this.determineCurrentForgeQueueData();

        // Send notification.
        this.player.sendPacket(new PacketForgeDataNotify(unlockedItems, numQueues, queueData));
    }

    public synchronized void handleForgeGetQueueDataReq() {
        // Determine the number of queues.
        int numQueues = this.determineNumberOfQueues();
        var queueData = this.determineCurrentForgeQueueData();

        // Reply.
        this.player.sendPacket(
                new PacketForgeGetQueueDataRsp(Retcode.RET_SUCC, numQueues, queueData));
    }

    /**********
     * Initiate forging process.
     **********/
    private synchronized void sendForgeQueueDataNotify() {
        var queueData = this.determineCurrentForgeQueueData();
        this.player.sendPacket(new PacketForgeQueueDataNotify(queueData, List.of()));
    }

    private synchronized void sendForgeQueueDataNotify(boolean hasRemoved) {
        var queueData = this.determineCurrentForgeQueueData();

        if (hasRemoved) {
            this.player.sendPacket(new PacketForgeQueueDataNotify(Map.of(), List.of(1, 2, 3, 4)));
        }

        this.player.sendPacket(new PacketForgeQueueDataNotify(queueData, List.of()));
    }

    public synchronized void handleForgeStartReq(ForgeStartReq req) {
        // Refuse if all queues are already full.
        if (this.player.getActiveForges().size() >= this.determineNumberOfQueues()) {
            this.player.sendPacket(new PacketForgeStartRsp(Retcode.RET_FORGE_QUEUE_FULL));
            return;
        }

        // Get the required forging information for the target item.
        if (!GameData.getForgeDataMap().containsKey(req.getForgeId())) {
            this.player.sendPacket(
                    new PacketForgeStartRsp(
                            Retcode.RET_FAIL)); // ToDo: Probably the wrong return code.
            return;
        }

        ForgeData forgeData = GameData.getForgeDataMap().get(req.getForgeId());
        if (this.player.getLevel() < forgeData.getPlayerLevel()
                || (!forgeData.isDefaultShow()
                        && !this.player
                                .getUnlockedForgingBlueprints()
                                .contains(forgeData.getId()))) {
            this.player.sendPacket(new PacketForgeStartRsp(Retcode.RET_FORGE_IS_LOCKED));
            return;
        }

        int count = req.getForgeCount();
        if (count <= 0 || count > forgeData.getQueueNum()) {
            this.player.sendPacket(new PacketForgeStartRsp(Retcode.RET_FORGE_QUEUE_CAPACITY));
            return;
        }

        // Check if the player has sufficient forge points.
        long requiredPoints = (long) forgeData.getForgePoint() * count;
        if (requiredPoints > this.player.getForgePoints()) {
            this.player.sendPacket(new PacketForgeStartRsp(Retcode.RET_FORGE_POINT_NOT_ENOUGH));
            return;
        }

        // Check if we have enough of each material and consume.
        List<ItemParamData> material = new ArrayList<>(forgeData.getMaterialItems());
        material.add(new ItemParamData(202, forgeData.getScoinCost()));

        boolean success = player.getInventory().payItems(material, count, ActionReason.ForgeCost);

        if (!success) {
            // TODO:I'm not sure this one is correct.
            this.player.sendPacket(
                    new PacketForgeStartRsp(
                            Retcode.RET_ITEM_COUNT_NOT_ENOUGH)); // ToDo: Probably the wrong return
            // code.
            return;
        }

        // Consume forge points.
        this.player.setForgePoints(this.player.getForgePoints() - (int) requiredPoints);

        // Create and add active forge.
        ActiveForgeData activeForge = new ActiveForgeData();
        activeForge.setForgeId(req.getForgeId());
        activeForge.setAvatarId(req.getAvatarId());
        activeForge.setCount(count);
        activeForge.setStartTime(Utils.getCurrentSeconds());
        activeForge.setForgeTime(forgeData.getForgeTime());

        this.player.getActiveForges().add(activeForge);

        // Done.
        this.sendForgeQueueDataNotify();
        this.player.sendPacket(new PacketForgeStartRsp(Retcode.RET_SUCC));
    }

    /**********
     * Forge queue manipulation (obtaining results and cancelling forges).
     **********/
    private synchronized void obtainItems(int queueId) {
        // Determine how many items are finished.
        int currentTime = Utils.getCurrentSeconds();
        ActiveForgeData forge = this.player.getActiveForges().get(queueId - 1);

        int finished = forge.getFinishedCount(currentTime);
        int unfinished = forge.getUnfinishedCount(currentTime);

        // Sanity check: Are any items finished?
        if (finished <= 0) {
            return;
        }

        // Give finished items to the player.
        ForgeData data = GameData.getForgeDataMap().get(forge.getForgeId());

        int resultId = data.getResultItemId() > 0 ? data.getResultItemId() : data.getShowItemId();
        ItemData resultItemData = GameData.getItemDataMap().get(resultId);
        GameItem addItem = new GameItem(resultItemData, data.getResultItemCount() * finished);

        // Call the PlayerForgeItemEvent.
        var event = new PlayerForgeItemEvent(this.player, addItem);
        if (!event.call()) return;

        addItem = event.getItemForged();
        Retcode retcode = this.addForgeOutput(addItem);
        if (retcode != Retcode.RET_SUCC) {
            this.player.sendPacket(
                    new PacketForgeQueueManipulateRsp(
                            retcode,
                            ForgeQueueManipulateType.ForgeQueueManipulateType_RECEIVE_OUTPUT,
                            List.of(),
                            List.of(),
                            List.of()));
            return;
        }

        // Replace active forge with a new one for the unfinished items, if there are any.
        if (unfinished > 0) {
            ActiveForgeData remainingForge = new ActiveForgeData();

            remainingForge.setForgeId(forge.getForgeId());
            remainingForge.setAvatarId(forge.getAvatarId());
            remainingForge.setCount(unfinished);
            remainingForge.setForgeTime(forge.getForgeTime());
            remainingForge.setStartTime(forge.getStartTime() + finished * forge.getForgeTime());

            this.player.getActiveForges().set(queueId - 1, remainingForge);
        }
        // Otherwise, completely remove it.
        else {
            this.player.getActiveForges().remove(queueId - 1);
        }

        this.player.save();
        this.sendForgeQueueDataNotify(unfinished <= 0);
        this.player
                .getBattlePassManager()
                .triggerMission(WatcherTriggerType.TRIGGER_DO_FORGE, 0, finished);

        // Send response.
        this.player.sendPacket(
                new PacketForgeQueueManipulateRsp(
                        Retcode.RET_SUCC,
                        ForgeQueueManipulateType.ForgeQueueManipulateType_RECEIVE_OUTPUT,
                        List.of(addItem),
                        List.of(),
                        List.of()));
    }

    public synchronized void handleTakeAllForgeOutputReq() {
        int currentTime = Utils.getCurrentSeconds();
        List<ActiveForgeData> activeForges = this.player.getActiveForges();
        List<ActiveForgeData> forgeSnapshot = new ArrayList<>(activeForges);
        List<GameItem> outputItems = new ArrayList<>();
        Map<Integer, ActiveForgeData> remainingForges = new HashMap<>();
        Map<Integer, Integer> claimedCounts = new LinkedHashMap<>();
        Retcode refusal = Retcode.RET_SUCC;

        for (int i = 0; i < forgeSnapshot.size(); i++) {
            ActiveForgeData forge = forgeSnapshot.get(i);
            int finished = forge.getFinishedCount(currentTime);
            if (finished <= 0) {
                continue;
            }

            ForgeData data = GameData.getForgeDataMap().get(forge.getForgeId());
            int resultId =
                    data.getResultItemId() > 0 ? data.getResultItemId() : data.getShowItemId();
            ItemData resultItemData = GameData.getItemDataMap().get(resultId);
            GameItem addItem = new GameItem(resultItemData, data.getResultItemCount() * finished);

            var event = new PlayerForgeItemEvent(this.player, addItem);
            if (!event.call()) {
                continue;
            }

            addItem = event.getItemForged();
            Retcode retcode = this.addForgeOutput(addItem);
            if (retcode != Retcode.RET_SUCC) {
                refusal = retcode;
                continue;
            }
            outputItems.add(addItem);
            claimedCounts.put(i, finished);

            int unfinished = forge.getUnfinishedCount(currentTime);
            if (unfinished > 0) {
                ActiveForgeData remainingForge = new ActiveForgeData();
                remainingForge.setForgeId(forge.getForgeId());
                remainingForge.setAvatarId(forge.getAvatarId());
                remainingForge.setCount(unfinished);
                remainingForge.setForgeTime(forge.getForgeTime());
                remainingForge.setStartTime(forge.getStartTime() + finished * forge.getForgeTime());
                remainingForges.put(i, remainingForge);
            }
        }

        for (int i = forgeSnapshot.size() - 1; i >= 0; i--) {
            if (!claimedCounts.containsKey(i)) {
                continue;
            }
            ActiveForgeData remainingForge = remainingForges.get(i);
            if (remainingForge == null) {
                activeForges.remove(i);
            } else {
                activeForges.set(i, remainingForge);
            }
        }

        if (!claimedCounts.isEmpty()) {
            this.player.save();
            this.sendForgeQueueDataNotify(true);
        }
        for (int finished : claimedCounts.values()) {
            this.player
                    .getBattlePassManager()
                    .triggerMission(WatcherTriggerType.TRIGGER_DO_FORGE, 0, finished);
        }
        Retcode retcode = outputItems.isEmpty() ? refusal : Retcode.RET_SUCC;
        this.player.sendPacket(
                new PacketTakeAllForgeOutputRsp(
                        retcode.getNumber(), outputItems, List.of(), List.of()));
    }

    private Retcode addForgeOutput(GameItem item) {
        if (item == null) return Retcode.RET_FAIL;
        var result =
                this.player
                        .getInventory()
                        .addItems(List.of(item), null, InventoryAddPolicy.BEST_EFFORT);
        if (result.allAccepted()) return Retcode.RET_SUCC;
        if (result.entries().isEmpty()) return Retcode.RET_FAIL;
        return switch (result.entries().getFirst().status()) {
            case CAPACITY_FULL -> Retcode.RET_PACK_EXCEED_MAX_WEIGHT;
            case STACK_LIMIT -> Retcode.RET_FORGE_OUTPUT_STACK_LIMIT;
            default -> Retcode.RET_FAIL;
        };
    }

    private synchronized void cancelForge(int queueId) {
        var queues = player.getActiveForges();
        var forge = queues.get(queueId - 1);
        var type = ForgeQueueManipulateType.ForgeQueueManipulateType_STOP_FORGE;

        // Finished items belong to the claim path, even if some units are still being forged.
        if (forge.getForgeTime() <= 0 || forge.getFinishedCount(Utils.getCurrentSeconds()) > 0) {
            sendQueueManipulateError(Retcode.RET_FAIL, type);
            return;
        }

        var data = GameData.getForgeDataMap().get(forge.getForgeId());
        int count = forge.getCount();
        if (data == null
                || data.getMaterialItems() == null
                || count <= 0
                || data.getScoinCost() < 0
                || data.getForgePoint() < 0) {
            sendQueueManipulateError(Retcode.RET_FAIL, type);
            return;
        }

        var refund = new ArrayList<GameItem>();
        try {
            for (var material : data.getMaterialItems()) {
                if (material == null) throw new IllegalArgumentException("Missing forge material");
                if (material.getItemCount() == 0) continue;
                refund.addAll(
                        InventoryGrantBuilder.create(
                                GameData.getItemDataMap().get(material.getItemId()),
                                Math.multiplyExact(material.getItemCount(), count),
                                1));
            }
            if (data.getScoinCost() > 0) {
                refund.addAll(
                        InventoryGrantBuilder.create(
                                GameData.getItemDataMap().get(202),
                                Math.multiplyExact(data.getScoinCost(), count),
                                1));
            }
        } catch (IllegalArgumentException | ArithmeticException invalidRecipe) {
            sendQueueManipulateError(Retcode.RET_FAIL, type);
            return;
        }

        // Admit materials and Mora together. A refused refund leaves the original order intact.
        if (!refund.isEmpty()) {
            var result = player.getInventory().addItems(refund);
            if (!result.allAccepted()) {
                var retcode =
                        result.entries().isEmpty()
                                ? Retcode.RET_FAIL
                                : switch (result.entries().getFirst().status()) {
                                    case CAPACITY_FULL -> Retcode.RET_PACK_EXCEED_MAX_WEIGHT;
                                    case STACK_LIMIT -> Retcode.RET_FORGE_OUTPUT_STACK_LIMIT;
                                    default -> Retcode.RET_FAIL;
                                };
                sendQueueManipulateError(retcode, type);
                return;
            }
        }

        long points = player.getForgePoints() + (long) data.getForgePoint() * count;
        player.setForgePoints(
                (int) Math.min(points, PlayerProperty.PROP_PLAYER_FORGE_POINT.getMax()));
        queues.remove(queueId - 1);
        player.save();
        sendForgeQueueDataNotify(true);
        player.sendPacket(
                new PacketForgeQueueManipulateRsp(
                        Retcode.RET_SUCC, type, List.of(), refund, List.of()));
    }

    private void sendQueueManipulateError(Retcode retcode, ForgeQueueManipulateType type) {
        player.sendPacket(
                new PacketForgeQueueManipulateRsp(retcode, type, List.of(), List.of(), List.of()));
    }

    public synchronized void handleForgeQueueManipulateReq(ForgeQueueManipulateReq req) {
        // Get info from the request.
        int queueId = req.getForgeQueueId();
        var manipulateType = req.getManipulateType();
        if (manipulateType == ForgeQueueManipulateType.UNRECOGNIZED) return;
        if (queueId <= 0 || queueId > player.getActiveForges().size()) {
            sendQueueManipulateError(Retcode.RET_FORGE_QUEUE_NOT_FOUND, manipulateType);
            return;
        }

        // Handle according to the manipulation type.
        switch (manipulateType) {
            case ForgeQueueManipulateType_RECEIVE_OUTPUT -> this.obtainItems(queueId);
            case ForgeQueueManipulateType_STOP_FORGE -> this.cancelForge(queueId);
            default -> {} // Should never happen.
        }
    }

    /**********
     * Periodic forging updates.
     **********/
    public synchronized void sendPlayerForgingUpdate() {
        // Compound processing has no local client timer refresh on 7.0; push when batches finish.
        try {
            this.player.getCookingCompoundManager().onTick();
        } catch (Throwable ignored) {
        }

        int currentTime = Utils.getCurrentSeconds();

        // Determine if sending an update is necessary.
        // We only send an update if there are forges in the forge queue
        // that have changed since the last notification.
        if (this.player.getActiveForges().size() <= 0) {
            return;
        }

        boolean hasChanges =
                this.player.getActiveForges().stream()
                        .anyMatch(forge -> forge.updateChanged(currentTime));

        if (!hasChanges) {
            return;
        }

        // Send notification.
        this.sendForgeQueueDataNotify();

        // Reset changed flags.
        this.player.getActiveForges().stream().forEach(forge -> forge.setChanged(false));
    }
}
