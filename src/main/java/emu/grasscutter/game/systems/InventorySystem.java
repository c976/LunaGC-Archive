package emu.grasscutter.game.systems;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.avatar.*;
import emu.grasscutter.data.excels.weapon.WeaponPromoteData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.*;
import emu.grasscutter.game.props.ItemUseAction.*;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.net.proto.MaterilaInfoOuterClass.MaterilaInfo;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.event.player.*;
import emu.grasscutter.server.game.*;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.*;
import java.util.*;
import lombok.val;

public class InventorySystem extends BaseGameSystem {
    private static final Int2IntMap weaponRefundMaterials = new Int2IntArrayMap();

    {
        // Use a sorted map, use exp as key to sort by exp
        // We want to have weaponRefundMaterials as (id, exp) in descending exp order
        var temp = new Int2IntRBTreeMap(Collections.reverseOrder());
        GameData.getItemDataMap()
                .forEach((id, data) -> {
                    if (data == null) return;
                    if (data.getMaterialType() != MaterialType.MATERIAL_WEAPON_EXP_STONE) return;
                    var actions = data.getItemUseActions();
                    if (actions == null) return;
                    for (var action : actions) {
                        if (action.getItemUseOp() == ItemUseOp.ITEM_USE_ADD_WEAPON_EXP) {
                            temp.putIfAbsent(((ItemUseAddWeaponExp) action).getExp(), (int) id);
                            return;
                        }
                    }
                });
        temp.forEach((exp, id) -> weaponRefundMaterials.putIfAbsent((int) id, (int) exp));
    }

    public InventorySystem(GameServer server) {
        super(server);
    }

    /**
     * The avatar an id stands for: the avatar id itself, or the avatar a card item grants. 0 if
     * neither.
     */
    public static int getAvatarIdFromItem(int id) {
        if (GameData.getAvatarDataMap().containsKey(id)) {
            return id;
        }
        return Optional.ofNullable(GameData.getItemDataMap().get(id))
                .map(itemData -> itemData.getItemUseActions())
                .flatMap(actions ->
                        actions.stream()
                                .filter(action ->
                                        action.getItemUseOp() == ItemUseOp.ITEM_USE_GAIN_AVATAR)
                                .map(action ->
                                        ((emu.grasscutter.game.props.ItemUseAction
                                                                .ItemUseGainAvatar)
                                                        action)
                                                .getI())
                                .findFirst())
                .orElse(0);
    }

    public static synchronized int checkPlayerAvatarConstellationLevel(Player player, int id) {
        // Try to accept itemId OR avatarId
        int avatarId = getAvatarIdFromItem(id);

        if (avatarId == 0) return -2; // Not an Avatar

        Avatar avatar = player.getAvatars().getAvatarById(avatarId);
        if (avatar == null) return -1; // Doesn't have

        // Constellation
        int constLevel = avatar.getCoreProudSkillLevel();
        val avatarData = avatar.getSkillDepot();
        if (avatarData == null) {
            Grasscutter.getLogger()
                    .error(
                            "Attempted to check constellation level for UID"
                                    + player.getUid()
                                    + "'s avatar "
                                    + avatarId
                                    + " but avatar has no skillDepot!");
            return 0;
        }
        int constItemId = avatarData.getTalentCostItemId();
        GameItem constItem =
                player.getInventory()
                        .getInventoryTab(ItemType.ITEM_MATERIAL)
                        .getItemById(constItemId);
        constLevel += Optional.ofNullable(constItem).map(GameItem::getCount).orElse(0);
        return constLevel;
    }

    public void lockEquip(Player player, long targetEquipGuid, boolean isLocked) {
        GameItem equip = player.getInventory().getItemByGuid(targetEquipGuid);

        if (equip == null || !equip.getItemData().isEquip()) {
            return;
        }
        if (isLocked == false) {
            equip.setFavourite(false);
        }

        equip.setLocked(isLocked);
        equip.save();

        player.sendPacket(new PacketStoreItemChangeNotify(equip));
        player.sendPacket(new PacketSetEquipLockStateRsp(equip));
    }

    private static List<GameItem> collectEnhancementFood(
            Inventory inventory, long targetGuid, List<Long> guids, ItemType type) {
        var foodItems = new ArrayList<GameItem>();
        var seen = new HashSet<Long>();
        for (long guid : guids) {
            var item = inventory.getItemByGuid(guid);
            if (guid == targetGuid
                    || !seen.add(guid)
                    || item == null
                    || item.getItemType() != type
                    || item.getCount() != 1
                    || !item.isDestroyable()) {
                return null;
            }
            foodItems.add(item);
        }
        return foodItems;
    }

    private static int enhancementMaterialExp(int itemId, ItemUseOp operation) {
        var definition = GameData.getItemDataMap().get(itemId);
        if (definition == null || definition.getItemUseActions() == null) return 0;
        return definition.getItemUseActions().stream()
                .filter(action -> action.getItemUseOp() == operation)
                .mapToInt(action ->
                        switch (action) {
                            case ItemUseAddWeaponExp ore -> ore.getExp();
                            case ItemUseAddReliquaryExp essence -> essence.getExp();
                            default -> 0;
                        })
                .sum();
    }

    public void upgradeRelic(
            Player player, long targetGuid, List<Long> foodRelicList, List<ItemParam> list) {
        var inventory = player.getInventory();
        synchronized (player) {
            synchronized (inventory) {
                upgradeRelic(player, inventory, targetGuid, foodRelicList, list);
            }
        }
    }

    private void upgradeRelic(
            Player player,
            Inventory inventory,
            long targetGuid,
            List<Long> foodRelicList,
            List<ItemParam> list) {
        GameItem relic = inventory.getItemByGuid(targetGuid);

        if (relic == null
                || relic.getItemType() != ItemType.ITEM_RELIQUARY
                || ReliquarySystem.pending(player, relic)) {
            return;
        }

        int level = relic.getLevel();
        int reqExp = GameData.getRelicExpRequired(relic.getItemData().getRankLevel(), level);
        if (level >= relic.getItemData().getMaxLevel() || reqExp <= 0) {
            player.sendPacket(
                    new PacketReliquaryUpgradeRsp(targetGuid, Retcode.RET_ITEM_NOT_USABLE));
            return;
        }

        var foodRelics =
                collectEnhancementFood(
                        inventory, targetGuid, foodRelicList, ItemType.ITEM_RELIQUARY);
        if (foodRelics == null
                || foodRelics.stream().anyMatch(food -> ReliquarySystem.pending(player, food))) {
            player.sendPacket(
                    new PacketReliquaryUpgradeRsp(targetGuid, Retcode.RET_ITEM_INVALID_TARGET));
            return;
        }

        long moraCost = 0;
        long expGain = 0;
        for (var food : foodRelics) {
            int exp = food.getItemData().getBaseConvExp();
            moraCost += exp;
            expGain += exp;
            // Feeding artifact with exp already
            if (food.getTotalExp() > 0) {
                expGain += (food.getTotalExp() * 4L) / 5;
            }
        }
        List<ItemParamData> payList = new ArrayList<ItemParamData>();
        for (ItemParam itemParam : list) {
            int amount = itemParam.getCount();
            int perItem =
                    enhancementMaterialExp(
                            itemParam.getItemId(), ItemUseOp.ITEM_USE_ADD_RELIQUARY_EXP);
            if (amount <= 0 || perItem <= 0) {
                player.sendPacket(
                        new PacketReliquaryUpgradeRsp(targetGuid, Retcode.RET_ITEM_NOT_USABLE));
                return;
            }
            long gain = (long) perItem * amount;
            expGain += gain;
            moraCost += gain;
            if (moraCost > Integer.MAX_VALUE) {
                player.sendPacket(
                        new PacketReliquaryUpgradeRsp(targetGuid, Retcode.RET_ITEM_EXCEED_LIMIT));
                return;
            }
            payList.add(new ItemParamData(itemParam.getItemId(), amount));
        }

        // Make sure exp gain is valid
        if (expGain <= 0) {
            return;
        }

        // Confirm payment of materials and mora (assume food relics are payable afterwards)
        payList.add(new ItemParamData(202, (int) moraCost));
        if (!inventory.payItems(payList)) {
            return;
        }

        // Consume food relics
        inventory.removeItems(foodRelics);

        // Implement random rate boost
        int rate = 1;
        int boost = Utils.randomRange(1, 100);
        if (boost == 100) {
            rate = 5;
        } else if (boost <= 9) {
            rate = 2;
        }
        expGain *= rate;

        // Now we upgrade
        int oldLevel = level;
        int exp = relic.getExp();
        int totalExp = relic.getTotalExp();
        int upgrades = 0;
        List<Integer> oldAppendPropIdList = new ArrayList<>(relic.getAppendPropIdList());

        while (expGain > 0 && reqExp > 0 && level < relic.getItemData().getMaxLevel()) {
            // Do calculations
            int toGain = (int) Math.min(expGain, reqExp - exp);
            exp += toGain;
            totalExp += toGain;
            expGain -= toGain;
            // Level up
            if (exp >= reqExp) {
                // Exp
                exp = 0;
                level += 1;
                // On relic levelup
                if (relic.getItemData().getAddPropLevelSet() != null
                        && relic.getItemData().getAddPropLevelSet().contains(level)) {
                    upgrades += 1;
                }
                // Set req exp
                reqExp = GameData.getRelicExpRequired(relic.getItemData().getRankLevel(), level);
            }
        }

        relic.addAppendProps(upgrades);

        // Save
        relic.setLevel(level);
        relic.setExp(exp);
        relic.setTotalExp(totalExp);
        relic.save();

        // Avatar
        if (oldLevel != level) {
            Avatar avatar =
                    relic.getEquipCharacter() > 0
                            ? player.getAvatars().getAvatarById(relic.getEquipCharacter())
                            : null;
            if (avatar != null) {
                avatar.recalcStats();
            }
        }

        // Packet
        player.sendPacket(new PacketStoreItemChangeNotify(relic));
        player.sendPacket(
                new PacketReliquaryUpgradeRsp(relic, rate, oldLevel, oldAppendPropIdList));

        try {
            emu.grasscutter.game.player.InvestigationHandbookHelper.refreshAndNotify(player);
        } catch (Throwable ignored) {
        }
    }

    public List<ItemParam> calcWeaponUpgradeReturnItems(
            Player player,
            long targetGuid,
            List<Long> foodWeaponGuidList,
            List<ItemParam> itemParamList) {
        var inventory = player.getInventory();
        var weapon = inventory.getItemByGuid(targetGuid);
        var promotion = weaponPromotion(weapon);
        if (promotion == null) return null;

        var quote =
                quoteWeaponEnhancement(inventory, targetGuid, foodWeaponGuidList, itemParamList);
        if (quote == null) return null;
        var growth =
                calculateWeaponGrowth(weapon, promotion.getUnlockMaxLevel(), quote.experience());
        return growth.appliedExperience() > 0 ? growth.refund() : List.of();
    }

    private static WeaponPromoteData weaponPromotion(GameItem weapon) {
        if (weapon == null || weapon.getItemType() != ItemType.ITEM_WEAPON) return null;
        return GameData.getWeaponPromoteData(
                weapon.getItemData().getWeaponPromoteId(), weapon.getPromoteLevel());
    }

    private record WeaponEnhancement(
            List<GameItem> food, List<ItemParamData> costs, int experience) {}

    private static WeaponEnhancement quoteWeaponEnhancement(
            Inventory inventory, long targetGuid, List<Long> foodGuids, List<ItemParam> materials) {
        var food = collectEnhancementFood(inventory, targetGuid, foodGuids, ItemType.ITEM_WEAPON);
        if (food == null) return null;
        long baseExp = 0;
        long inheritedExp = 0;
        for (var weapon : food) {
            baseExp += weapon.getItemData().getWeaponBaseExp();
            inheritedExp += Math.max(0, weapon.getTotalExp()) * 4L / 5;
        }

        var costs = new ArrayList<ItemParamData>();
        for (var material : materials) {
            int amount = material.getCount();
            int perItem =
                    enhancementMaterialExp(material.getItemId(), ItemUseOp.ITEM_USE_ADD_WEAPON_EXP);
            if (amount <= 0 || perItem <= 0) return null;
            baseExp += (long) perItem * amount;
            if (baseExp + inheritedExp > Integer.MAX_VALUE) return null;
            costs.add(new ItemParamData(material.getItemId(), amount));
        }

        long experience = baseExp + inheritedExp;
        if (baseExp < 0 || experience > Integer.MAX_VALUE) return null;
        costs.add(new ItemParamData(202, (int) (baseExp / 10)));
        return new WeaponEnhancement(food, costs, (int) experience);
    }

    private record WeaponGrowth(
            int level, int exp, int appliedExperience, List<ItemParam> refund) {}

    private WeaponGrowth calculateWeaponGrowth(GameItem weapon, int maxLevel, int expGain) {
        int rank = weapon.getItemData().getRankLevel();
        int level = weapon.getLevel();
        int exp = weapon.getExp();
        int leftover = expGain;
        while (leftover > 0 && level < maxLevel) {
            int required = GameData.getWeaponExpRequired(rank, level);
            if (required <= 0) break;
            int gain = Math.min(leftover, Math.max(0, required - exp));
            exp += gain;
            leftover -= gain;
            if (exp >= required) {
                exp = 0;
                level++;
            }
        }
        return new WeaponGrowth(level, exp, expGain - leftover, getLeftoverOres(leftover));
    }

    public void upgradeWeapon(
            Player player,
            long targetGuid,
            List<Long> foodWeaponGuidList,
            List<ItemParam> itemParamList) {
        var inventory = player.getInventory();
        synchronized (inventory) {
            upgradeWeapon(player, inventory, targetGuid, foodWeaponGuidList, itemParamList);
        }
    }

    private void upgradeWeapon(
            Player player,
            Inventory inventory,
            long targetGuid,
            List<Long> foodWeaponGuidList,
            List<ItemParam> itemParamList) {
        var weapon = inventory.getItemByGuid(targetGuid);
        var promotion = weaponPromotion(weapon);
        if (promotion == null) return;

        var quote =
                quoteWeaponEnhancement(inventory, targetGuid, foodWeaponGuidList, itemParamList);
        if (quote == null) {
            player.sendPacket(new PacketWeaponUpgradeRsp(targetGuid, Retcode.RET_ITEM_NOT_USABLE));
            return;
        }
        if (quote.experience() <= 0) return;
        var growth =
                calculateWeaponGrowth(weapon, promotion.getUnlockMaxLevel(), quote.experience());
        if (growth.appliedExperience() <= 0) {
            player.sendPacket(
                    new PacketWeaponUpgradeRsp(targetGuid, Retcode.RET_WEAPON_LEVEL_INVALID));
            return;
        }
        if (!inventory.payItems(quote.costs())) return;

        inventory.removeItems(quote.food());
        inventory.addItemParams(growth.refund());

        int oldLevel = weapon.getLevel();
        weapon.setLevel(growth.level());
        weapon.setExp(growth.exp());
        weapon.setTotalExp(weapon.getTotalExp() + growth.appliedExperience());
        weapon.save();

        if (oldLevel != growth.level() && weapon.isEquipped()) {
            var avatar = player.getAvatars().getAvatarById(weapon.getEquipCharacter());
            if (avatar != null) avatar.recalcStats();
        }

        player.sendPacket(new PacketStoreItemChangeNotify(weapon));
        player.sendPacket(new PacketWeaponUpgradeRsp(weapon, oldLevel, growth.refund()));
        new PlayerLevelItemEvent(player, oldLevel, weapon);

        try {
            emu.grasscutter.game.player.InvestigationHandbookHelper.refreshAndNotify(player);
        } catch (Throwable ignored) {
        }
    }

    private List<ItemParam> getLeftoverOres(int leftover) {
        List<ItemParam> leftoverOreList = new ArrayList<>(3);

        for (var e : weaponRefundMaterials.int2IntEntrySet()) {
            int exp = e.getIntValue();
            int ores = leftover / exp;
            leftover = leftover % exp;

            if (ores > 0)
                leftoverOreList.add(
                        ItemParam.newBuilder().setItemId(e.getIntKey()).setCount(ores).build());
        }

        return leftoverOreList;
    }

    public void refineWeapon(Player player, long targetGuid, long feedGuid) {
        var inventory = player.getInventory();
        synchronized (inventory) {
            refineWeapon(player, inventory, targetGuid, feedGuid);
        }
    }

    private void refineWeapon(Player player, Inventory inventory, long targetGuid, long feedGuid) {
        GameItem weapon = inventory.getItemByGuid(targetGuid);
        GameItem feed = inventory.getItemByGuid(feedGuid);

        // Sanity checks
        if (weapon == null
                || feed == null
                || targetGuid == feedGuid
                || feed.getCount() <= 0
                || !feed.isDestroyable()) {
            player.sendPacket(
                    new PacketWeaponAwakenRsp(targetGuid, Retcode.RET_ITEM_INVALID_TARGET));
            return;
        }

        if (weapon.getItemData().getAwakenMaterial() == 0) {
            if (weapon.getItemType() != ItemType.ITEM_WEAPON
                    || weapon.getItemId() != feed.getItemId()) {
                return;
            }
        } else {
            if (weapon.getItemType() != ItemType.ITEM_WEAPON
                    || weapon.getItemData().getAwakenMaterial() != feed.getItemId()) {
                return;
            }
        }

        if (weapon.getRefinement() >= 4
                || weapon.getAffixes() == null
                || weapon.getAffixes().size() == 0) {
            return;
        }

        // Calculate
        int oldRefineLevel = weapon.getRefinement();
        int targetRefineLevel = Math.min(oldRefineLevel + feed.getRefinement() + 1, 4);
        int moraCost = 0;

        try {
            moraCost = weapon.getItemData().getAwakenCosts()[weapon.getRefinement()];
        } catch (Exception e) {
            return;
        }

        // Mora check
        if (player.getMora() < moraCost) {
            return;
        }

        if (!inventory.removeItem(feed, 1)) {
            player.sendPacket(
                    new PacketWeaponAwakenRsp(targetGuid, Retcode.RET_ITEM_INVALID_TARGET));
            return;
        }
        player.setMora(player.getMora() - moraCost);

        // Get
        weapon.setRefinement(targetRefineLevel);
        weapon.save();

        // Avatar
        Avatar avatar =
                weapon.getEquipCharacter() > 0
                        ? player.getAvatars().getAvatarById(weapon.getEquipCharacter())
                        : null;
        if (avatar != null) {
            avatar.recalcStats();
        }

        // Packets
        player.sendPacket(new PacketStoreItemChangeNotify(weapon));
        player.sendPacket(new PacketWeaponAwakenRsp(avatar, weapon, feed, oldRefineLevel));
    }

    public void promoteWeapon(Player player, long targetGuid) {
        GameItem weapon = player.getInventory().getItemByGuid(targetGuid);

        if (weapon == null || weapon.getItemType() != ItemType.ITEM_WEAPON) {
            return;
        }

        int nextPromoteLevel = weapon.getPromoteLevel() + 1;
        WeaponPromoteData currentPromoteData =
                GameData.getWeaponPromoteData(
                        weapon.getItemData().getWeaponPromoteId(), weapon.getPromoteLevel());
        WeaponPromoteData nextPromoteData =
                GameData.getWeaponPromoteData(
                        weapon.getItemData().getWeaponPromoteId(), nextPromoteLevel);
        if (currentPromoteData == null || nextPromoteData == null) {
            return;
        }

        // Level check
        if (weapon.getLevel() != currentPromoteData.getUnlockMaxLevel()) {
            return;
        }

        if (player.getLevel() < nextPromoteData.getRequiredPlayerLevel()) {
            player.sendPacket(
                    new PacketWeaponPromoteRsp(targetGuid, Retcode.RET_ITEM_NEED_PLAYER_LEVEL));
            return;
        }

        // Pay materials and mora if possible
        ItemParamData[] costs = nextPromoteData.getCostItems(); // Can this be null?
        if (nextPromoteData.getCoinCost() > 0) {
            costs = Arrays.copyOf(costs, costs.length + 1);
            costs[costs.length - 1] = new ItemParamData(202, nextPromoteData.getCoinCost());
        }
        if (!player.getInventory().payItems(costs)) {
            return;
        }

        int oldPromoteLevel = weapon.getPromoteLevel();
        weapon.setPromoteLevel(nextPromoteLevel);
        weapon.save();

        // Avatar
        Avatar avatar =
                weapon.getEquipCharacter() > 0
                        ? player.getAvatars().getAvatarById(weapon.getEquipCharacter())
                        : null;
        if (avatar != null) {
            avatar.recalcStats();
        }

        // Packets
        player.sendPacket(new PacketStoreItemChangeNotify(weapon));
        player.sendPacket(new PacketWeaponPromoteRsp(weapon, oldPromoteLevel));
    }

    public void promoteAvatar(Player player, long guid) {
        Avatar avatar = player.getAvatars().getAvatarByGuid(guid);

        // Sanity checks
        if (avatar == null) {
            return;
        }

        int nextPromoteLevel = avatar.getPromoteLevel() + 1;
        AvatarPromoteData currentPromoteData =
                GameData.getAvatarPromoteData(
                        avatar.getAvatarData().getAvatarPromoteId(), avatar.getPromoteLevel());
        AvatarPromoteData nextPromoteData =
                GameData.getAvatarPromoteData(
                        avatar.getAvatarData().getAvatarPromoteId(), nextPromoteLevel);
        if (currentPromoteData == null || nextPromoteData == null) {
            return;
        }

        if (player.getLevel() < nextPromoteData.getRequiredPlayerLevel()) {
            player.sendPacket(new PacketAvatarPromoteRsp(guid, Retcode.RET_PLAYER_LEVEL_LESS_THAN));
            return;
        }

        // Level check
        if (avatar.getLevel() != currentPromoteData.getUnlockMaxLevel()) {
            return;
        }

        // Pay materials and mora if possible
        ItemParamData[] costs = nextPromoteData.getCostItems(); // Can this be null?
        if (nextPromoteData.getCoinCost() > 0) {
            costs = Arrays.copyOf(costs, costs.length + 1);
            costs[costs.length - 1] = new ItemParamData(202, nextPromoteData.getCoinCost());
        }
        if (!player.getInventory().payItems(costs)) {
            return;
        }

        // Update promote level
        avatar.setPromoteLevel(nextPromoteLevel);

        // Update proud skills
        Optional.ofNullable(GameData.getAvatarSkillDepotDataMap().get(avatar.getSkillDepotId()))
                .map(AvatarSkillDepotData::getInherentProudSkillOpens)
                .ifPresent(d ->
                        d.stream()
                                .filter(openData -> openData.getProudSkillGroupId() > 0)
                                .filter(openData ->
                                        openData.getNeedAvatarPromoteLevel()
                                                == avatar.getPromoteLevel())
                                .mapToInt(openData -> (openData.getProudSkillGroupId() * 100) + 1)
                                .filter(GameData.getProudSkillDataMap()::containsKey)
                                .forEach(proudSkillId -> {
                                    avatar.getProudSkillList().add(proudSkillId);
                                    player.sendPacket(new PacketProudSkillChangeNotify(avatar));
                                }));

        // Packets
        player.sendPacket(new PacketAvatarPropNotify(avatar));
        player.sendPacket(new PacketAvatarPromoteRsp(avatar));

        // TODO Send entity prop update packet to world
        avatar.recalcStats(true);
        avatar.save();

        try {
            emu.grasscutter.game.player.InvestigationHandbookHelper.refreshAndNotify(player);
        } catch (Throwable ignored) {
        }
    }

    // Old upgrade UI
    @Deprecated(forRemoval = true)
    public void upgradeAvatar(Player player, long guid, int itemId, int count) {
        Avatar avatar = player.getAvatars().getAvatarByGuid(guid);

        // Sanity checks
        if (avatar == null) {
            return;
        }

        AvatarPromoteData promoteData =
                GameData.getAvatarPromoteData(
                        avatar.getAvatarData().getAvatarPromoteId(), avatar.getPromoteLevel());
        if (promoteData == null) {
            return;
        }
        if (avatar.getLevel() >= promoteData.getUnlockMaxLevel()) {
            player.sendPacket(
                    new PacketAvatarUpgradeRsp(guid, Retcode.RET_AVATAR_LIMIT_LEVEL_ERROR));
            return;
        }

        // Calc exp
        int expGain = 0;

        var data = GameData.getItemDataMap().get(itemId);
        if (data != null) {
            var actions = data.getItemUseActions();
            if (actions != null) {
                for (var action : actions) {
                    if (action.getItemUseOp() == ItemUseOp.ITEM_USE_ADD_EXP) {
                        expGain += ((ItemUseAddExp) action).getExp() * count;
                    }
                }
            }
        }

        // Sanity check
        if (expGain <= 0) {
            return;
        }

        // Payment check
        int moraCost = expGain / 5;
        ItemParamData[] costItems =
                new ItemParamData[] {
                    new ItemParamData(itemId, count), new ItemParamData(202, moraCost)
                };
        if (!player.getInventory().payItems(costItems)) {
            return;
        }

        // Level up
        upgradeAvatar(player, avatar, promoteData, expGain);
    }

    // New Upgrade UI in 4.5
    public void upgradeAvatar(Player player, long guid, List<ItemParam> itemParamList) {
        Avatar avatar = player.getAvatars().getAvatarByGuid(guid);

        // Sanity checks
        if (avatar == null) {
            return;
        }

        AvatarPromoteData promoteData =
                GameData.getAvatarPromoteData(
                        avatar.getAvatarData().getAvatarPromoteId(), avatar.getPromoteLevel());
        if (promoteData == null) {
            return;
        }
        if (avatar.getLevel() >= promoteData.getUnlockMaxLevel()) {
            player.sendPacket(
                    new PacketAvatarUpgradeRsp(guid, Retcode.RET_AVATAR_LIMIT_LEVEL_ERROR));
            return;
        }

        // Calc exp
        List<ItemParamData> costItems = new ArrayList<>();
        int expGain = 0;

        for (ItemParam itemParam : itemParamList) {
            var data = GameData.getItemDataMap().get(itemParam.getItemId());
            if (data != null) {
                var actions = data.getItemUseActions();
                if (actions != null) {
                    for (var action : actions) {
                        if (action.getItemUseOp() == ItemUseOp.ITEM_USE_ADD_EXP) {
                            expGain += ((ItemUseAddExp) action).getExp() * itemParam.getCount();
                            costItems.add(
                                    new ItemParamData(itemParam.getItemId(), itemParam.getCount()));
                        }
                    }
                }
            }
        }

        // Sanity check
        if (expGain <= 0) {
            return;
        }

        // Payment check
        int moraCost = expGain / 5;
        costItems.add(new ItemParamData(202, moraCost));
        if (!player.getInventory().payItems(costItems)) {
            return;
        }

        // Level up
        upgradeAvatar(player, avatar, promoteData, expGain);
    }

    public void upgradeAvatar(Player player, Avatar avatar, int expGain) {
        AvatarPromoteData promoteData =
                GameData.getAvatarPromoteData(
                        avatar.getAvatarData().getAvatarPromoteId(), avatar.getPromoteLevel());
        if (promoteData == null) {
            return;
        }

        upgradeAvatar(player, avatar, promoteData, expGain);
    }

    public void upgradeAvatar(
            Player player, Avatar avatar, AvatarPromoteData promoteData, int expGain) {
        int maxLevel = promoteData.getUnlockMaxLevel();
        int level = avatar.getLevel();
        int oldLevel = level;
        int exp = avatar.getExp();
        int reqExp = GameData.getAvatarLevelExpRequired(level);

        while (expGain > 0 && reqExp > 0 && level < maxLevel) {
            // Do calculations
            int toGain = Math.min(expGain, reqExp - exp);
            exp += toGain;
            expGain -= toGain;
            // Level up
            if (exp >= reqExp) {
                // Exp
                exp = 0;
                level += 1;
                // Set req exp
                reqExp = GameData.getAvatarLevelExpRequired(level);
            }
        }

        // Old map for packet
        Map<Integer, Float> oldPropMap = avatar.getFightProperties();
        if (oldLevel != level) {
            // Deep copy if level has changed
            oldPropMap = new Int2FloatArrayMap(avatar.getFightProperties());
        }

        // Done
        avatar.setLevel(level);
        avatar.setExp(exp);
        avatar.recalcStats();
        avatar.save();

        // TODO Send entity prop update packet to world

        // Packets
        player.sendPacket(new PacketAvatarPropNotify(avatar));
        player.sendPacket(new PacketAvatarUpgradeRsp(avatar, oldLevel, oldPropMap));

        // Call PlayerLevelAvatarEvent.
        new PlayerLevelAvatarEvent(player, oldLevel, avatar).call();
    }

    public void upgradeAvatarFetterLevel(Player player, Avatar avatar, int expGain) {
        // May work. Not test.
        int maxLevel = 10; // Keep it until I think of a more "elegant" way
        int level = avatar.getFetterLevel();
        int exp = avatar.getFetterExp();
        int reqExp = GameData.getAvatarFetterLevelExpRequired(level);

        while (expGain > 0 && reqExp > 0 && level < maxLevel) {
            int toGain = Math.min(expGain, reqExp - exp);
            exp += toGain;
            expGain -= toGain;
            if (exp >= reqExp) {
                exp = 0;
                level += 1;
                reqExp = GameData.getAvatarFetterLevelExpRequired(level);
            }
        }

        avatar.setFetterLevel(level);
        avatar.setFetterExp(exp);
        avatar.save();

        player.sendPacket(new PacketAvatarPropNotify(avatar));
        player.sendPacket(new PacketAvatarFetterDataNotify(avatar));
    }

    @Deprecated(forRemoval = true)
    public void upgradeAvatarSkill(Player player, long guid, int skillId) {
        // Sanity checks
        Avatar avatar = player.getAvatars().getAvatarByGuid(guid);
        if (avatar == null) return;

        avatar.upgradeSkill(skillId);
    }

    @Deprecated(forRemoval = true)
    public void unlockAvatarConstellation(Player player, long guid) {
        // Sanity check
        Avatar avatar = player.getAvatars().getAvatarByGuid(guid);
        if (avatar == null) return;

        avatar.unlockConstellation();
    }

    public void destroyMaterial(Player player, List<MaterilaInfo> list) {
        var inventory = player.getInventory();
        synchronized (player) {
            synchronized (inventory) {
                destroyMaterial(player, inventory, list);
            }
        }
    }

    private void destroyMaterial(Player player, Inventory inventory, List<MaterilaInfo> list) {
        var selections = new LinkedHashMap<GameItem, Integer>();
        for (MaterilaInfo info : list) {
            if (info.getCount() <= 0) continue;
            GameItem item = inventory.getItemByGuid(info.getGuid());
            if (item == null || !item.isDestroyable() || ReliquarySystem.pending(player, item)) {
                continue;
            }
            int selected = selections.getOrDefault(item, 0);
            int additional = Math.min(info.getCount(), item.getCount() - selected);
            if (additional > 0) selections.put(item, selected + additional);
        }

        var returnMaterialMap = new Int2IntLinkedOpenHashMap();
        var refunds = new ArrayList<GameItem>();
        try {
            for (var selection : selections.entrySet()) {
                var data = selection.getKey().getItemData();
                int[] ids = data.getDestroyReturnMaterial();
                if (ids == null || ids.length == 0) continue;
                int[] counts = data.getDestroyReturnMaterialCount();
                if (counts == null || counts.length != ids.length) {
                    player.sendPacket(new PacketDestroyMaterialRsp(Retcode.RET_FAIL));
                    return;
                }
                for (int i = 0; i < ids.length; i++) {
                    if (ids[i] <= 0 || counts[i] <= 0) continue;
                    int amount = Math.multiplyExact(counts[i], selection.getValue());
                    returnMaterialMap.put(
                            ids[i], Math.addExact(returnMaterialMap.get(ids[i]), amount));
                }
            }
            for (var entry : returnMaterialMap.int2IntEntrySet()) {
                refunds.addAll(
                        InventoryGrantBuilder.create(
                                GameData.getItemDataMap().get(entry.getIntKey()),
                                entry.getIntValue(),
                                1));
            }
        } catch (IllegalArgumentException | ArithmeticException invalidRefund) {
            player.sendPacket(new PacketDestroyMaterialRsp(Retcode.RET_FAIL));
            return;
        }

        // The refund admission and inventory removal share the same monitor.
        Runnable discard = () -> selections.forEach(inventory::removeItem);
        if (refunds.isEmpty()) {
            discard.run();
        } else {
            var delivery =
                    inventory.addItems(
                            refunds,
                            ActionReason.DestroyMaterial,
                            InventoryAddPolicy.ALL_OR_NOTHING,
                            () -> true,
                            discard);
            if (!delivery.allAccepted()) {
                player.sendPacket(new PacketDestroyMaterialRsp(Retcode.RET_ITEM_EXCEED_LIMIT));
                return;
            }
        }
        player.sendPacket(new PacketDestroyMaterialRsp(returnMaterialMap));
    }

    // Uses an item from the player's inventory.
    public synchronized GameItem useItem(
            Player player,
            long targetGuid,
            long itemGuid,
            int count,
            int optionId,
            boolean isEnterMpDungeonTeam) {
        if (count <= 0) return null;
        Grasscutter.getLogger().debug("Attempting to use item from inventory");
        Avatar target = player.getAvatars().getAvatarByGuid(targetGuid);
        GameItem item = player.getInventory().getItemByGuid(itemGuid);
        if (item == null) return null;
        if (item.getCount() < count) return null;
        ItemData itemData = item.getItemData();
        if (itemData == null) return null;

        var params =
                new UseItemParams(
                        player,
                        itemData.getUseTarget(),
                        target,
                        count,
                        optionId,
                        isEnterMpDungeonTeam);
        params.usedItemId = item.getItemId();
        if (useItemDirect(itemData, params)) {
            if (!player.getInventory().removeItem(item, count)) return null;
            var actions = itemData.getItemUseActions();
            if (actions != null) actions.forEach(use -> use.postUseItem(params));
            player.getQuestManager()
                    .queueEvent(QuestContent.QUEST_CONTENT_USE_ITEM, item.getItemId(), count);
            Grasscutter.getLogger().debug("Item use succeeded!");
            return item;
        } else {
            Grasscutter.getLogger().debug("Item use failed!");
            return null;
        }
    }

    // Uses an item without checking the player's inventory.
    public synchronized boolean useItemDirect(ItemData itemData, UseItemParams params) {
        if (itemData == null) return false;

        // Ensure targeting conditions are satisfied
        val target = Optional.ofNullable(params.targetAvatar);
        switch (params.itemUseTarget) {
            case ITEM_USE_TARGET_NONE -> {}
            case ITEM_USE_TARGET_SPECIFY_AVATAR -> {
                if (target.isEmpty()) return false;
            }
            case ITEM_USE_TARGET_SPECIFY_ALIVE_AVATAR -> {
                if (target.map(a -> !a.getAsEntity().isAlive()).orElse(true)) return false;
            }
            case ITEM_USE_TARGET_SPECIFY_DEAD_AVATAR -> {
                if (target.map(a -> a.getAsEntity().isAlive()).orElse(true)) return false;
            }
            case ITEM_USE_TARGET_CUR_AVATAR -> {}
            case ITEM_USE_TARGET_CUR_TEAM -> {}
        }

        int[] satiationParams = itemData.getSatiationParams();
        if (satiationParams != null && satiationParams.length > 0 && target.isPresent()) {
            // Invoke and call player use food event.
            var event =
                    new PlayerUseFoodEvent(
                            params.player, itemData, params.targetAvatar.getAsEntity());
            event.call();
            if (event.isCanceled()) return false;

            float satiationIncrease =
                    satiationParams[0]
                            + ((float) satiationParams[1])
                                    / params.targetAvatar.getFightProperty(
                                            FightProperty.FIGHT_PROP_MAX_HP);
            if (!params.player
                    .getSatiationManager()
                    .addSatiation(
                            params.targetAvatar,
                            satiationIncrease,
                            itemData.getId())) { // Make sure avatar can eat
                return false;
            }
        }

        // Use
        var actions = itemData.getItemUseActions();
        Grasscutter.getLogger().trace("Using - actions - {}", actions);
        if (actions == null) return true; // Maybe returning false would be more appropriate?
        return actions.stream()
                .map(use -> use.useItem(params))
                .reduce(false, (a, b) -> a || b); // Don't short-circuit!!!
    }

    public void favouriteEquip(Player player, long itemId, boolean isFavourite) {
        GameItem equip = player.getInventory().getItemByGuid(itemId);

        if (equip == null) {
            return;
        }
        if (isFavourite == true) {
            equip.setLocked(true);
        }
        equip.setFavourite(isFavourite);
        equip.save();

        player.sendPacket(new PacketStoreItemChangeNotify(equip));
    }
}
