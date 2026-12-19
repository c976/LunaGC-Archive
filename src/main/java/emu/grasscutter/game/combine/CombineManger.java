package emu.grasscutter.game.combine;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.*;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.CombineData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.InventoryAddPolicy;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.quest.LiyuePerfumeQuestSupport;
import emu.grasscutter.game.systems.ReliquarySystem;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.*;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.*;
import java.util.*;
import java.util.stream.Collectors;

public class CombineManger extends BaseGameSystem {
    // Shared by the 7.2 ReliquaryDecomposeExcel recipes.
    private static final int RELIQUARIES_PER_EXCHANGE = 3;
    private static final int RELIQUARY_EXCHANGE_RANK = 5;
    private static final int MAX_RELIQUARY_EXCHANGE_INPUTS = 39;
    private static final Int2ObjectMap<List<Integer>> reliquaryDecomposeData =
            new Int2ObjectOpenHashMap<>();

    public CombineManger(GameServer server) {
        super(server);
    }

    public static void initialize() {
        try {
            DataLoader.loadList("ReliquaryDecompose.json", ReliquaryDecomposeEntry.class)
                    .forEach(entry -> {
                        reliquaryDecomposeData.put(entry.getConfigId(), entry.getItems());
                    });
            Grasscutter.getLogger()
                    .debug("Loaded {} reliquary decompose entries.", reliquaryDecomposeData.size());
        } catch (Exception ex) {
            Grasscutter.getLogger().error("Unable to load reliquary decompose data.", ex);
        }
    }

    /** Unlock all combine recipes for private server convenience. */
    public void onPlayerLogin(Player player) {
        for (CombineData data : GameData.getCombineDataMap().values()) {
            player.getUnlockedCombines().add(data.getCombineId());
        }
        Grasscutter.getLogger()
                .debug(
                        "Unlocked {} combine recipes for player {}.",
                        player.getUnlockedCombines().size(),
                        player.getUid());
        LiyuePerfumeQuestSupport.sendFormulas(player);
    }

    public boolean unlockCombineDiagram(Player player, int combineId) {
        if (!player.getUnlockedCombines().add(combineId)) {
            return false;
        }
        player.sendPacket(new PacketCombineFormulaDataNotify(combineId));
        return true;
    }

    public CombineResult combineItem(Player player, int cid, int count) {
        Grasscutter.getLogger()
                .debug(
                        "Combine request from uid {}: combineId={}, count={}",
                        player.getUid(),
                        cid,
                        count);

        if (count <= 0) {
            player.sendPacket(new PacketCombineRsp(Retcode.RET_COMBINE_COUNT_TOO_LARGE_VALUE));
            return null;
        }

        CombineData combineData = GameData.getCombineDataMap().get(cid);
        if (combineData == null) {
            Grasscutter.getLogger().warn("Unknown combineId {} for uid {}", cid, player.getUid());
            player.sendPacket(new PacketCombineRsp());
            return null;
        }

        if (combineData.getPlayerLevel() > player.getLevel()) {
            player.sendPacket(new PacketCombineRsp(Retcode.RET_PLAYER_LEVEL_LESS_THAN_VALUE));
            return null;
        }

        if (!player.getUnlockedCombines().contains(cid)) {
            player.getUnlockedCombines().add(cid);
        }

        List<ItemParamData> material = buildMaterialCost(combineData);

        long total = (long) combineData.getResultItemCount() * count;
        var output = GameData.getItemDataMap().get(combineData.getResultItemId());
        if (total <= 0 || total > Integer.MAX_VALUE || output == null) {
            player.sendPacket(new PacketCombineRsp(Retcode.RET_COMBINE_COUNT_TOO_LARGE_VALUE));
            return null;
        }
        int resultCount = (int) total;
        // 产物能完整入包后才扣材料。
        var granted =
                player.getInventory()
                        .addItems(
                                List.of(new GameItem(output, resultCount)),
                                ActionReason.Combine,
                                InventoryAddPolicy.ALL_OR_NOTHING,
                                () ->
                                        player.getInventory()
                                                .payItems(material, count, ActionReason.Combine),
                                () -> {});
        if (!granted.allAccepted()) {
            var reason =
                    granted.entries().isEmpty()
                            ? Retcode.RET_SVR_ERROR
                            : switch (granted.entries().getFirst().status()) {
                                case AUTHORIZATION_FAILED -> Retcode.RET_ITEM_COUNT_NOT_ENOUGH;
                                case CAPACITY_FULL -> Retcode.RET_PACK_EXCEED_MAX_WEIGHT;
                                case STACK_LIMIT -> Retcode.RET_ITEM_EXCEED_LIMIT;
                                default -> Retcode.RET_SVR_ERROR;
                            };
            player.sendPacket(new PacketCombineRsp(reason.getNumber()));
            return null;
        }

        Grasscutter.getLogger()
                .debug(
                        "Combine success for uid {}: combineId={}, resultItem={} x{}",
                        player.getUid(),
                        cid,
                        combineData.getResultItemId(),
                        resultCount);

        CombineResult result = new CombineResult();
        result.setMaterial(scaleItems(material, count));
        result.setResult(List.of(new ItemParamData(combineData.getResultItemId(), resultCount)));
        result.setExtra(List.of());
        result.setBack(List.of());

        return result;
    }

    private static List<ItemParamData> buildMaterialCost(CombineData combineData) {
        List<ItemParamData> material = new ArrayList<>(combineData.getMaterialItems());
        if (combineData.getScoinCost() > 0) {
            material.add(new ItemParamData(202, combineData.getScoinCost()));
        }
        return material;
    }

    private static List<ItemParamData> scaleItems(List<ItemParamData> items, int count) {
        return items.stream()
                .map(item -> new ItemParamData(item.getId(), item.getCount() * count))
                .collect(Collectors.toList());
    }

    public void decomposeReliquaries(Player player, int configId, int count, List<Long> input) {
        var granted = exchangeReliquaries(player, configId, count, input);
        player.sendPacket(
                granted == null
                        ? new PacketReliquaryDecomposeRsp(
                                Retcode.RET_RELIQUARY_DECOMPOSE_PARAM_ERROR)
                        : new PacketReliquaryDecomposeRsp(granted));
    }

    private List<Long> exchangeReliquaries(
            Player player, int configId, int count, List<Long> input) {
        List<Integer> possibleDrops = reliquaryDecomposeData.get(configId);
        if (possibleDrops == null
                || possibleDrops.isEmpty()
                || count <= 0
                || input == null
                || count > MAX_RELIQUARY_EXCHANGE_INPUTS / RELIQUARIES_PER_EXCHANGE
                || input.size() != count * RELIQUARIES_PER_EXCHANGE
                || new HashSet<>(input).size() != input.size()) {
            return null;
        }

        var inventory = player.getInventory();
        synchronized (inventory) {
            var consumed = new ArrayList<GameItem>(input.size());
            for (Long guid : input) {
                if (guid == null || guid == 0L) return null;
                var item = inventory.getItemByGuid(guid);
                if (item == null
                        || item.getCount() != 1
                        || item.getItemData() == null
                        || item.getItemType() != ItemType.ITEM_RELIQUARY
                        || item.getItemData().getRankLevel() != RELIQUARY_EXCHANGE_RANK
                        || !item.isDestroyable()
                        || ReliquarySystem.pending(player, item)) {
                    return null;
                }
                consumed.add(item);
            }

            // Inputs free their own slots, so an inventory at capacity can still exchange them.
            var tab = inventory.getInventoryTab(ItemType.ITEM_RELIQUARY);
            if (tab == null
                    || (long) tab.getSize() - consumed.size() + count > tab.getMaxCapacity()) {
                return null;
            }

            var output = new ArrayList<GameItem>(count);
            for (int i = 0; i < count; i++) {
                int id = Utils.drawRandomListElement(possibleDrops);
                var data = GameData.getItemDataMap().get(id);
                if (data == null
                        || data.getItemType() != ItemType.ITEM_RELIQUARY
                        || data.getRankLevel() != RELIQUARY_EXCHANGE_RANK
                        || data.isUseOnGain()) {
                    return null;
                }
                output.add(new GameItem(data));
            }

            consumed.forEach(inventory::removeItem);
            if (!inventory.addItems(output).allAccepted()) return null;
            return output.stream().map(GameItem::getGuid).toList();
        }
    }
}
