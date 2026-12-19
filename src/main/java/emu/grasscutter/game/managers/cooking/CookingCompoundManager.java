package emu.grasscutter.game.managers.cooking;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.CompoundData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.InventoryGrantBuilder;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.proto.CompoundQueueDataOuterClass.CompoundQueueData;
import emu.grasscutter.net.proto.GetCompoundDataReqOuterClass.GetCompoundDataReq;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.net.proto.PlayerCompoundMaterialReqOuterClass.PlayerCompoundMaterialReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeCompoundOutputReqOuterClass.TakeCompoundOutputReq;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.Utils;
import java.util.*;

public class CookingCompoundManager extends BasePlayerManager {
    private static Set<Integer> defaultUnlockedCompounds = new HashSet<>();
    private static Map<Integer, Set<Integer>> compoundGroups = new HashMap<>();
    // TODO:bind it to player
    private static Set<Integer> unlocked = new HashSet<>();

    /** Last pushed finished-count fingerprint; used to notify client when a batch completes. */
    private transient int lastNotifiedOutputFingerprint = Integer.MIN_VALUE;

    public CookingCompoundManager(Player player) {
        super(player);
    }

    public static synchronized void initialize() {
        defaultUnlockedCompounds = new HashSet<>();
        compoundGroups = new HashMap<>();
        GameData.getCompoundDataMap()
                .forEach((id, compound) -> {
                    if (compound.isDefaultUnlocked()) {
                        defaultUnlockedCompounds.add(id);
                    }
                    compoundGroups
                            .computeIfAbsent(compound.getGroupId(), gid -> new HashSet<>())
                            .add(id);
                });
        // TODO:Because we haven't implemented fishing feature,unlock all compounds
        // related to
        // fish.Besides,it should be bound to player rather than manager.
        unlocked = new HashSet<>(defaultUnlockedCompounds);
        if (compoundGroups.containsKey(3)) { // Avoid NPE from Resources error
            unlocked.addAll(compoundGroups.get(3));
        }
    }

    /** Rebuild unlock tables if GameServer ran initialize() before Excel data was loaded. */
    private static synchronized void ensureInitialized() {
        if (!unlocked.isEmpty() || GameData.getCompoundDataMap().isEmpty()) {
            return;
        }
        initialize();
    }

    private synchronized List<CompoundQueueData> getCompoundQueueData() {
        List<CompoundQueueData> compoundQueueData =
                new ArrayList<>(player.getActiveCookCompounds().size());
        int currentTime = Utils.getCurrentSeconds();
        for (var item : player.getActiveCookCompounds().values()) {
            compoundQueueData.add(toQueueData(item, currentTime));
        }
        return compoundQueueData;
    }

    /**
     * The client shows a queue as finished / (finished + waiting) and lets the player collect the
     * finished part. output_time has no known 7.2 field number, so the client ignores it.
     */
    private static CompoundQueueData toQueueData(ActiveCookCompoundData item, int currentTime) {
        return CompoundQueueData.newBuilder()
                .setCompoundId(item.getCompoundId())
                .setOutputCount(item.getOutputCount(currentTime))
                .setWaitCount(item.getWaitCount(currentTime))
                .setOutputTime(item.getOutputTime(currentTime))
                .build();
    }

    private int outputFingerprint(int currentTime) {
        int fp = 0;
        for (var item : player.getActiveCookCompounds().values()) {
            fp = fp * 31 + item.getCompoundId();
            fp = fp * 31 + item.getOutputCount(currentTime);
            fp = fp * 31 + item.getTotalCount();
        }
        fp = fp * 31 + player.getActiveCookCompounds().size();
        return fp;
    }

    private void markQueueNotified(int currentTime) {
        this.lastNotifiedOutputFingerprint = outputFingerprint(currentTime);
    }

    private void notifyQueue(boolean force) {
        ensureInitialized();
        int now = Utils.getCurrentSeconds();
        int fp = outputFingerprint(now);
        if (!force && fp == this.lastNotifiedOutputFingerprint) {
            return;
        }
        this.lastNotifiedOutputFingerprint = fp;
        player.sendPacket(new PacketCompoundDataNotify(unlocked, getCompoundQueueData()));
    }

    /**
     * Mirror forging: push queue updates when a cooking batch becomes ready while the UI is open.
     */
    public synchronized void onTick() {
        if (player.getActiveCookCompounds().isEmpty()) {
            if (this.lastNotifiedOutputFingerprint != 0) {
                this.lastNotifiedOutputFingerprint = 0;
            }
            return;
        }
        notifyQueue(false);
    }

    public synchronized void handleGetCompoundDataReq(GetCompoundDataReq req) {
        ensureInitialized();
        player.sendPacket(new PacketGetCompoundDataRsp(unlocked, getCompoundQueueData()));
        markQueueNotified(Utils.getCurrentSeconds());
    }

    public synchronized void handlePlayerCompoundMaterialReq(PlayerCompoundMaterialReq req) {
        ensureInitialized();
        int id = req.getCompoundId(), count = req.getCount();
        CompoundData compound = GameData.getCompoundDataMap().get(id);
        var activeCompounds = player.getActiveCookCompounds();

        if (compound == null
                || !unlocked.contains(id)
                || count <= 0
                || compound.getInputVec() == null
                || compound.getInputVec().isEmpty()) {
            player.sendPacket(new PacketPlayerCompoundMaterialRsp(Retcode.RET_FAIL_VALUE));
            return;
        }
        ActiveCookCompoundData queue = activeCompounds.get(id);
        int queuedCount = queue == null ? 0 : queue.getTotalCount();
        if ((long) queuedCount + count > compound.getQueueSize()) {
            player.sendPacket(
                    new PacketPlayerCompoundMaterialRsp(Retcode.RET_COMPOUND_QUEUE_FULL_VALUE));
            return;
        }
        // try to consume raw materials
        if (!player.getInventory().payItems(compound.getInputVec(), count)) {
            player.sendPacket(
                    new PacketPlayerCompoundMaterialRsp(Retcode.RET_ITEM_COUNT_NOT_ENOUGH_VALUE));
            return;
        }
        int currentTime = Utils.getCurrentSeconds();
        if (queue != null) {
            queue.addCompound(count, currentTime);
        } else {
            queue = new ActiveCookCompoundData(id, compound.getCostTime(), count, currentTime);
            activeCompounds.put(id, queue);
        }
        save();
        player.sendPacket(new PacketPlayerCompoundMaterialRsp(toQueueData(queue, currentTime)));
        markQueueNotified(currentTime);
    }

    public synchronized void handleTakeCompoundOutputReq(TakeCompoundOutputReq req) {
        ensureInitialized();
        var activeCompounds = player.getActiveCookCompounds();
        int now = Utils.getCurrentSeconds();
        Map<Integer, Integer> rewards = new LinkedHashMap<>();
        List<ActiveCookCompoundData> claimable = new ArrayList<>();

        Collection<Integer> targets;
        if (req.getCompoundId() != 0) {
            targets = List.of(req.getCompoundId());
        } else if (req.getCompoundGroupId() != 0) {
            Set<Integer> group = compoundGroups.get(req.getCompoundGroupId());
            if (group == null) {
                // Fall back to all active queues instead of hard-failing on unknown group.
                targets = new ArrayList<>(activeCompounds.keySet());
            } else {
                targets = group;
            }
        } else {
            // claim-all / empty ids: take every active queue
            targets = new ArrayList<>(activeCompounds.keySet());
        }
        Grasscutter.getLogger()
                .info(
                        "[CompoundTake] uid={} compoundId={} groupId={} claimAll={} targets={} active={}",
                        player.getUid(),
                        req.getCompoundId(),
                        req.getCompoundGroupId(),
                        req.getIsClaimAll(),
                        targets,
                        activeCompounds.keySet());

        List<GameItem> grants = new ArrayList<>();
        try {
            for (int id : targets) {
                ActiveCookCompoundData queue = activeCompounds.get(id);
                if (queue == null) continue;
                int quantity = queue.getOutputCount(now);
                if (quantity <= 0) continue;

                var compound = GameData.getCompoundDataMap().get(id);
                if (compound == null
                        || compound.getOutputVec() == null
                        || compound.getOutputVec().stream().noneMatch(item -> item.getId() > 0)) {
                    sendOutputResult(List.of(), Retcode.RET_FAIL_VALUE);
                    return;
                }
                for (var item : compound.getOutputVec()) {
                    if (item.getId() <= 0)
                        continue; // The original tables include empty padding rows.
                    if (item.getCount() <= 0) {
                        sendOutputResult(List.of(), Retcode.RET_FAIL_VALUE);
                        return;
                    }
                    rewards.merge(
                            item.getId(),
                            Math.multiplyExact(item.getCount(), quantity),
                            Math::addExact);
                }
                claimable.add(queue);
            }
            for (var entry : rewards.entrySet()) {
                grants.addAll(
                        InventoryGrantBuilder.create(
                                GameData.getItemDataMap().get(entry.getKey()),
                                entry.getValue(),
                                1));
            }
        } catch (ArithmeticException | IllegalArgumentException invalidGrant) {
            sendOutputResult(List.of(), Retcode.RET_FAIL_VALUE);
            return;
        }

        if (claimable.isEmpty()) {
            sendOutputResult(List.of(), Retcode.RET_COMPOUND_NOT_FINISH_VALUE);
            return;
        }
        if (!player.getInventory().addItems(grants, ActionReason.Compound).allAccepted()) {
            sendOutputResult(List.of(), Retcode.RET_ITEM_EXCEED_LIMIT_VALUE);
            return;
        }

        for (var queue : claimable) {
            queue.takeCompound(now);
            if (queue.getTotalCount() == 0) activeCompounds.remove(queue.getCompoundId());
        }
        save();
        sendOutputResult(
                rewards.entrySet().stream()
                        .map(item ->
                                ItemParam.newBuilder()
                                        .setItemId(item.getKey())
                                        .setCount(item.getValue())
                                        .build())
                        .toList(),
                Retcode.RET_SUCC_VALUE);
    }

    private void sendOutputResult(List<ItemParam> items, int retcode) {
        player.sendPacket(new PackageTakeCompoundOutputRsp(items, retcode));
        notifyQueue(true);
    }

    public void onPlayerLogin() {
        ensureInitialized();
        notifyQueue(true);
    }
}
