package emu.grasscutter.game.managers;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.home.FurnitureMakeSlotItem;
import emu.grasscutter.game.home.GameHome;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.InventoryAddPolicy;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.inventory.InventoryGrantBuilder;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.ItemUseAction.ItemUseUnlockFurnitureFormula;
import emu.grasscutter.net.proto.ItemParamOuterClass;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.Utils;
import java.util.*;

public class FurnitureManager extends BasePlayerManager {
    private static final int SPEED_UP_VIAL = 107013;
    private static final int TRUST_EXP = 121;

    public FurnitureManager(Player player) {
        super(player);
    }

    public void onLogin() {
        notifyUnlockFurniture();
        notifyUnlockFurnitureSuite();
    }

    public void notifyUnlockFurniture() {
        player.getSession()
                .send(new PacketUnlockedFurnitureFormulaDataNotify(player.getUnlockedFurniture()));
    }

    public void notifyUnlockFurnitureSuite() {
        player.getSession()
                .send(
                        new PacketUnlockedFurnitureSuiteDataNotify(
                                player.getUnlockedFurnitureSuite()));
    }

    public boolean unlockFurnitureFormula(int id) {
        if (!player.getUnlockedFurniture().add(id)) {
            return false; // Already unlocked!
        }
        notifyUnlockFurniture();
        return true;
    }

    public boolean unlockFurnitureSuite(int id) {
        if (!player.getUnlockedFurnitureSuite().add(id)) {
            return false; // Already unlocked!
        }
        notifyUnlockFurnitureSuite();
        return true;
    }

    public synchronized void startMake(int makeId, int avatarId) {
        var makeData = GameData.getFurnitureMakeConfigDataMap().get(makeId);
        if (makeData == null) {
            player.getSession()
                    .send(
                            new PacketFurnitureMakeStartRsp(
                                    Retcode.RET_FURNITURE_MAKE_CONFIG_ERROR_VALUE, null));
            return;
        }

        int furnitureId = makeData.getFurnitureItemID();
        if (!player.getUnlockedFurniture().contains(furnitureId)
                && requiresBlueprint(furnitureId)) {
            player.getSession()
                    .send(
                            new PacketFurnitureMakeStartRsp(
                                    Retcode.RET_FURNITURE_MAKE_LOCKED_VALUE, null));
            return;
        }

        var home = player.getHome();
        var levelData = home.getLevelData();
        var slots = getMakeSlots(home);
        if (levelData == null || levelData.getFurnitureMakeSlotCount() <= slots.size()) {
            player.getSession()
                    .send(
                            new PacketFurnitureMakeStartRsp(
                                    Retcode.RET_FURNITURE_MAKE_SLOT_FULL_VALUE, null));
            return;
        }

        // pay items first
        if (!player.getInventory().payItems(makeData.getMaterialItems())) {
            player.getSession()
                    .send(
                            new PacketFurnitureMakeStartRsp(
                                    Retcode.RET_HOME_FURNITURE_COUNT_NOT_ENOUGH_VALUE, null));
            return;
        }

        var usedIndices = new HashSet<Integer>();
        slots.forEach(slot -> usedIndices.add(slot.getIndex()));
        int index = 0;
        while (usedIndices.contains(index)) index++;

        var furnitureSlot =
                FurnitureMakeSlotItem.of()
                        .index(index)
                        .avatarId(avatarId)
                        .makeId(makeId)
                        .beginTime(Utils.getCurrentSeconds())
                        .durTime(makeData.getMakeTime())
                        .build();

        // add furniture make task
        slots.add(furnitureSlot);
        player.getSession()
                .send(
                        new PacketFurnitureMakeStartRsp(
                                Retcode.RET_SUCC_VALUE,
                                slots.stream().map(FurnitureMakeSlotItem::toProto).toList()));

        home.save();
    }

    private boolean requiresBlueprint(int furnitureId) {
        return GameData.getItemDataMap().values().stream()
                .map(item -> item.getItemUseActions())
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .anyMatch(action ->
                        action instanceof ItemUseUnlockFurnitureFormula unlock
                                && unlock.getI() == furnitureId);
    }

    private List<FurnitureMakeSlotItem> getMakeSlots(GameHome home) {
        var slots = home.getFurnitureMakeSlotItemList();
        if (slots == null) {
            slots = new ArrayList<>();
            home.setFurnitureMakeSlotItemList(slots);
        }

        // Old saves wrote every order with index 0. Preserve the first owner of each valid index.
        var usedIndices = new HashSet<Integer>();
        var unindexed = new ArrayList<FurnitureMakeSlotItem>();
        for (var slot : slots) {
            if (slot.getIndex() < 0 || !usedIndices.add(slot.getIndex())) {
                unindexed.add(slot);
            }
        }
        int index = 0;
        for (var slot : unindexed) {
            while (usedIndices.contains(index)) index++;
            slot.setIndex(index);
            usedIndices.add(index);
        }
        if (!unindexed.isEmpty()) home.save();
        return slots;
    }

    public synchronized void queryStatus() {
        var home = player.getHome();
        getMakeSlots(home);
        player.sendPacket(new PacketFurnitureMakeRsp(home));
    }

    public synchronized void take(int index, int makeId, boolean isFastFinish) {
        var makeData = GameData.getFurnitureMakeConfigDataMap().get(makeId);
        if (makeData == null) {
            sendTakeFailure(makeId, Retcode.RET_FURNITURE_MAKE_CONFIG_ERROR_VALUE);
            return;
        }

        var home = player.getHome();
        var slots = getMakeSlots(home);
        var slotItem =
                slots.stream()
                        .filter(x -> x.getIndex() == index && x.getMakeId() == makeId)
                        .findFirst();

        if (slotItem.isEmpty()) {
            sendTakeFailure(makeId, Retcode.RET_FURNITURE_MAKE_NO_MAKE_DATA_VALUE);
            return;
        }

        var rewards = new ArrayList<GameItem>();
        try {
            rewards.addAll(
                    InventoryGrantBuilder.create(
                            GameData.getItemDataMap().get(makeData.getFurnitureItemID()),
                            makeData.getCount(),
                            1));
            // Keep the existing per-craft trust experience rule.
            if (makeData.getExp() > 0) {
                rewards.addAll(
                        InventoryGrantBuilder.create(
                                GameData.getItemDataMap().get(TRUST_EXP), makeData.getExp(), 1));
            }
        } catch (IllegalArgumentException badRecipe) {
            sendTakeFailure(makeId, Retcode.RET_FURNITURE_MAKE_CONFIG_ERROR_VALUE);
            return;
        }

        var inventory = player.getInventory();
        var receipt =
                inventory.addItems(
                        rewards,
                        ActionReason.FurnitureMakeTake,
                        InventoryAddPolicy.ALL_OR_NOTHING,
                        () -> !isFastFinish || inventory.payItem(SPEED_UP_VIAL, 1),
                        () -> {});
        if (!receipt.allAccepted()) {
            boolean vialUnavailable =
                    receipt.entries().stream()
                            .anyMatch(entry ->
                                    entry.status()
                                            == InventoryAddResult.Status.AUTHORIZATION_FAILED);
            sendTakeFailure(
                    makeId,
                    vialUnavailable
                            ? Retcode.RET_FURNITURE_MAKE_UNFINISH_VALUE
                            : Retcode.RET_FURNITURE_MAKE_ADD_FURNITURE_FAIL_VALUE);
            return;
        }

        slots.remove(slotItem.get());
        home.save();
        player.getSession()
                .send(
                        new PacketTakeFurnitureMakeRsp(
                                Retcode.RET_SUCC_VALUE,
                                makeId,
                                List.of(
                                        ItemParamOuterClass.ItemParam.newBuilder()
                                                .setItemId(makeData.getFurnitureItemID())
                                                .setCount(makeData.getCount())
                                                .build()),
                                slots.stream().map(FurnitureMakeSlotItem::toProto).toList()));
    }

    private void sendTakeFailure(int makeId, int retcode) {
        player.getSession().send(new PacketTakeFurnitureMakeRsp(retcode, makeId, null, null));
    }
}
