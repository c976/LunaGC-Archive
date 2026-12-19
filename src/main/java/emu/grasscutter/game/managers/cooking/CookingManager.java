package emu.grasscutter.game.managers.cooking;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.CookBonusData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.InventoryAddPolicy;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.net.proto.CookRecipeDataOuterClass;
import emu.grasscutter.net.proto.PlayerCookArgsReqOuterClass.PlayerCookArgsReq;
import emu.grasscutter.net.proto.PlayerCookReqOuterClass.PlayerCookReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.packet.send.*;
import io.netty.util.internal.ThreadLocalRandom;
import java.util.*;

public class CookingManager extends BasePlayerManager {
    private static final int MANUAL_PERFECT_COOK_QUALITY = 3;
    private static Set<Integer> defaultUnlockedRecipies = new HashSet<>();
    private volatile CookingStation station;

    private record CookingStation(int entityId, int enterSceneToken) {}

    public CookingManager(Player player) {
        super(player);
    }

    public void recordStationInteraction(int entityId) {
        station = new CookingStation(entityId, player.getEnterSceneToken());
    }

    public static void initialize() {
        defaultUnlockedRecipies = new HashSet<>();
        for (var recipe : GameData.getCookRecipeDataMap().values()) {
            if (recipe.isDefaultUnlocked()) {
                defaultUnlockedRecipies.add(recipe.getId());
            }
        }
    }

    public boolean isRecipeUnlocked(int id) {
        var data = GameData.getCookRecipeDataMap().get(id);
        return data != null
                && (data.isDefaultUnlocked() || this.player.getUnlockedRecipies().containsKey(id));
    }

    public synchronized boolean unlockRecipe(int id) {
        if (GameData.getCookRecipeDataMap().get(id) == null || isRecipeUnlocked(id)) {
            return false;
        }
        this.player.getUnlockedRecipies().put(id, 0);
        this.player.sendPacket(new PacketCookRecipeDataNotify(id));
        this.player.getQuestManager().queueEvent(QuestContent.QUEST_CONTENT_UNLOCKED_RECIPE, id);
        this.player
                .getQuestManager()
                .queueEvent(QuestContent.QUEST_CONTENT_NOT_UNLOCKED_RECIPE, id);
        return true;
    }

    private double getSpecialtyChance(CookBonusData bonus, int qualityIndex, ItemData cookedItem) {
        var rates = bonus.getComplexParamVec();
        if (rates != null && qualityIndex < rates.length) {
            return Math.clamp(rates[qualityIndex], 0, 100) / 100.0;
        }
        return switch (cookedItem.getRankLevel()) {
            case 1 -> 0.25;
            case 2 -> 0.2;
            case 3 -> 0.15;
            default -> 0;
        };
    }

    public synchronized void handlePlayerCookReq(PlayerCookReq req) {
        int recipeId = req.getRecipeId();
        int count = req.getCookCount();
        if (count < 1 || count > 99) {
            this.player.sendPacket(new PacketPlayerCookRsp(Retcode.RET_FAIL));
            return;
        }
        int quality = req.getQteQuality();
        if (quality < 0 || quality > 3) {
            this.player.sendPacket(new PacketPlayerCookRsp(Retcode.RET_FAIL));
            return;
        }
        int avatar = req.getAssistAvatar();
        Grasscutter.getLogger()
                .info(
                        "[Cook] uid={} recipe={} count={} quality={} avatar={}",
                        player.getUid(),
                        recipeId,
                        count,
                        quality,
                        avatar);

        var recipeData = GameData.getCookRecipeDataMap().get(recipeId);
        if (recipeData == null
                || !isRecipeUnlocked(recipeId)
                || recipeData.getInputVec() == null
                || recipeData.getInputVec().isEmpty()
                || recipeData.getQualityOutputVec() == null
                || recipeData.getQualityOutputVec().isEmpty()) {
            this.player.sendPacket(new PacketPlayerCookRsp(Retcode.RET_FAIL));
            return;
        }

        int proficiency = this.player.getUnlockedRecipies().getOrDefault(recipeId, 0);

        var outputs = recipeData.getQualityOutputVec();
        // quality 1/2/3 → index 0/1/2; quality 0 (unset) → best available (usually delicious)
        int qualityIndex;
        if (quality >= 1 && quality <= outputs.size()) {
            qualityIndex = quality - 1;
        } else {
            qualityIndex = Math.min(2, outputs.size() - 1);
        }
        ItemParamData resultParam = outputs.get(qualityIndex);
        if (resultParam == null
                || resultParam.getId() <= 0
                || resultParam.getCount() <= 0
                || (long) resultParam.getCount() * count > Integer.MAX_VALUE) {
            this.player.sendPacket(new PacketPlayerCookRsp(Retcode.RET_FAIL));
            return;
        }
        ItemData resultItemData = GameData.getItemDataMap().get(resultParam.getId());
        if (resultItemData == null) {
            this.player.sendPacket(new PacketPlayerCookRsp(Retcode.RET_FAIL));
            return;
        }

        int specialtyCount = 0;
        var bonusData = GameData.getCookBonusDataMap().get(avatar);
        ItemData specialtyItemData = null;
        if (bonusData != null
                && recipeId == bonusData.getRecipeId()
                && player.getAvatars().getAvatarById(avatar) != null) {
            if (bonusData.getParamVec() == null
                    || bonusData.getParamVec().length == 0
                    || (specialtyItemData =
                                    GameData.getItemDataMap().get(bonusData.getReplacementItemId()))
                            == null) {
                this.player.sendPacket(new PacketPlayerCookRsp(Retcode.RET_FAIL));
                return;
            }
            double specialtyChance =
                    this.getSpecialtyChance(bonusData, qualityIndex, resultItemData);
            for (int i = 0; i < count; i++) {
                if (ThreadLocalRandom.current().nextDouble() < specialtyChance) {
                    specialtyCount++;
                }
            }
        }

        List<GameItem> cookResults = new ArrayList<>();
        int normalCount = count - specialtyCount;
        if (normalCount > 0) {
            GameItem cookResultNormal =
                    new GameItem(resultItemData, resultParam.getCount() * normalCount);
            cookResults.add(cookResultNormal);
        }

        if (specialtyCount > 0) {
            cookResults.add(
                    new GameItem(specialtyItemData, resultParam.getCount() * specialtyCount));
        }

        // 先确认整批产物能收下，再在同一个背包锁内扣材料。
        var inventory = player.getInventory();
        var delivered =
                inventory.addItems(
                        cookResults,
                        ActionReason.Cook,
                        InventoryAddPolicy.ALL_OR_NOTHING,
                        () ->
                                inventory.payItems(
                                        recipeData.getInputVec(), count, ActionReason.Cook),
                        () -> {});
        if (!delivered.allAccepted()) {
            player.sendPacket(new PacketPlayerCookRsp(Retcode.RET_FAIL));
            return;
        }
        queueStationCookProgress(cookResults);

        // quality 0 is treated as perfect for proficiency; also accept explicit perfect (3)
        if (quality == 0 || quality == MANUAL_PERFECT_COOK_QUALITY) {
            proficiency =
                    (int) Math.min((long) proficiency + count, recipeData.getMaxProficiency());
            this.player.getUnlockedRecipies().put(recipeId, proficiency);
        }

        // Client expects a non-zero qte quality in the result UI
        int rspQuality = quality == 0 ? MANUAL_PERFECT_COOK_QUALITY : quality;
        var battlePass = player.getBattlePassManager();
        if (battlePass != null) {
            try {
                battlePass.triggerMission(WatcherTriggerType.TRIGGER_DO_COOK, 1, count);
            } catch (RuntimeException e) {
                Grasscutter.getLogger()
                        .warn("Couldn't record cooking mission for UID {}", player.getUid(), e);
            }
        }
        this.player.sendPacket(
                new PacketPlayerCookRsp(cookResults, rspQuality, count, recipeId, proficiency));
    }

    public void handleCookArgsReq(PlayerCookArgsReq req) {
        this.player.sendPacket(new PacketPlayerCookArgsRsp());
    }

    private void queueStationCookProgress(List<GameItem> outputs) {
        var interactedStation = station;
        var scene = player.getScene();
        if (interactedStation == null
                || scene == null
                || interactedStation.enterSceneToken() != player.getEnterSceneToken()
                || !(scene.getEntityById(interactedStation.entityId())
                        instanceof EntityGadget gadget)) {
            return;
        }
        for (var item : outputs) {
            player.getQuestManager()
                    .queueEvent(
                            QuestContent.QUEST_CONTENT_FINISH_ANY_FOOD_COOK,
                            gadget.getGroupId(),
                            gadget.getConfigId(),
                            item.getItemId());
        }
    }

    private void addDefaultUnlocked() {
        if (defaultUnlockedRecipies == null || defaultUnlockedRecipies.isEmpty()) {
            initialize();
        }
        var unlockedRecipies = this.player.getUnlockedRecipies();
        var additionalRecipies = new HashSet<>(defaultUnlockedRecipies);
        additionalRecipies.removeAll(unlockedRecipies.keySet());
        for (int id : additionalRecipies) {
            unlockedRecipies.put(id, 0);
        }
    }

    public void sendCookDataNotify() {
        this.addDefaultUnlocked();
        var unlockedRecipes = this.player.getUnlockedRecipies();
        List<CookRecipeDataOuterClass.CookRecipeData> data = new ArrayList<>();
        unlockedRecipes.forEach((recipeId, proficiency) ->
                data.add(
                        CookRecipeDataOuterClass.CookRecipeData.newBuilder()
                                .setRecipeId(recipeId)
                                .setProficiency(proficiency)
                                .build()));
        this.player.sendPacket(new PacketCookDataNotify(data));
    }
}
