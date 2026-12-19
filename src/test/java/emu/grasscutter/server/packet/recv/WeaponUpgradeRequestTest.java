package emu.grasscutter.server.packet.recv;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.reliquary.ReliquaryLevelData;
import emu.grasscutter.data.excels.weapon.WeaponLevelData;
import emu.grasscutter.data.excels.weapon.WeaponPromoteData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ItemUseAction.ItemUseAddWeaponExp;
import emu.grasscutter.game.systems.InventorySystem;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.CalcWeaponUpgradeReturnItemsReqOuterClass.CalcWeaponUpgradeReturnItemsReq;
import emu.grasscutter.net.proto.CalcWeaponUpgradeReturnItemsRspOuterClass.CalcWeaponUpgradeReturnItemsRsp;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.net.proto.ReliquaryUpgradeRspOuterClass.ReliquaryUpgradeRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.StoreItemChangeNotifyOuterClass.StoreItemChangeNotify;
import emu.grasscutter.net.proto.WeaponAwakenRspOuterClass.WeaponAwakenRsp;
import emu.grasscutter.net.proto.WeaponPromoteRspOuterClass.WeaponPromoteRsp;
import emu.grasscutter.net.proto.WeaponUpgradeReqOuterClass.WeaponUpgradeReq;
import emu.grasscutter.net.proto.WeaponUpgradeRspOuterClass.WeaponUpgradeRsp;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameServerPacketHandler;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.game.GameSession.SessionState;
import it.unimi.dsi.fastutil.ints.Int2IntArrayMap;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

@ExtendWith(ServerResourceFixture.class)
@ResourceLock("GameData")
final class WeaponUpgradeRequestTest {
    private static final int UPGRADE_OPCODE = 5955;
    private static final int PREVIEW_OPCODE = 20346;
    private static final int WEAPON_ID = 11501;
    private static final int RELIC_ID = 991501;
    private static final int RANK_FIVE_LEVEL_ONE = (5 << 8) + 1;
    private static final int SMALL_ORE = 104011;
    private static final int LARGE_ORE = 104013;
    private static final int MORA = 202;
    private static final long TARGET = 0x100000001L;
    private static final long FOOD = 0x100000002L;
    private static final long SECOND_FOOD = 0x100000003L;
    private static final Gson GSON = new Gson();

    private Int2ObjectMap<ItemData> previousItems;
    private Int2ObjectMap<WeaponLevelData> previousLevels;
    private Int2ObjectMap<WeaponPromoteData> previousPromotes;
    private ReliquaryLevelData previousRelicLevel;
    private Int2IntMap refundMaterials;
    private Int2IntMap previousRefunds;
    private RecordingPlayer player;
    private RecordingSession session;
    private RecordingInventory inventory;
    private RecordingGameItem weapon;
    private InventorySystem system;
    private GameServerPacketHandler dispatcher;

    @BeforeEach
    void prepareInventoryAndRealHandlers() throws Exception {
        previousItems = new Int2ObjectOpenHashMap<>(GameData.getItemDataMap());
        previousLevels = new Int2ObjectOpenHashMap<>(GameData.getWeaponLevelDataMap());
        previousPromotes = new Int2ObjectOpenHashMap<>(GameData.getWeaponPromoteDataMap());
        previousRelicLevel = GameData.getRelicLevelData(5, 1);
        refundMaterials =
                (Int2IntMap) field(InventorySystem.class, "weaponRefundMaterials").get(null);
        previousRefunds = new Int2IntArrayMap(refundMaterials);
        GameData.getItemDataMap().clear();
        GameData.getWeaponLevelDataMap().clear();
        GameData.getWeaponPromoteDataMap().clear();
        refundMaterials.clear();

        var weaponData =
                GSON.fromJson(
                        "{\"id\":11501,\"itemType\":\"ITEM_WEAPON\",\"rankLevel\":5,"
                                + "\"weaponPromoteId\":11501,\"weaponBaseExp\":200,"
                                + "\"skillAffix\":[1001],\"awakenCosts\":[100]}",
                        ItemData.class);
        GameData.getItemDataMap().put(WEAPON_ID, weaponData);
        addOre(SMALL_ORE, 100);
        addOre(LARGE_ORE, 1000);
        for (int level = 1; level <= 20; level++) {
            var data =
                    GSON.fromJson(
                            "{\"level\":" + level + ",\"requiredExps\":[1000,1000,1000,1000,1000]}",
                            WeaponLevelData.class);
            GameData.getWeaponLevelDataMap().put(level, data);
        }
        var promote =
                GSON.fromJson(
                        "{\"weaponPromoteId\":11501,\"promoteLevel\":0,\"unlockMaxLevel\":20}",
                        WeaponPromoteData.class);
        GameData.getWeaponPromoteDataMap().put(promote.getId(), promote);

        player = allocate(RecordingPlayer.class);
        player.packets = new ArrayList<>();
        inventory = allocate(RecordingInventory.class);
        inventory.items = new HashMap<>();
        inventory.counts = new HashMap<>(Map.of(SMALL_ORE, 10, LARGE_ORE, 10, MORA, 10000));
        player.inventory = inventory;
        weapon = item(TARGET, 1, 0, 0);

        var server = allocate(GameServer.class);
        system = new InventorySystem(server);
        field(GameServer.class, "inventorySystem").set(server, system);
        session = allocate(RecordingSession.class);
        session.player = player;
        session.server = server;
        session.setState(SessionState.ACTIVE);
        dispatcher = allocate(GameServerPacketHandler.class);
        field(GameServerPacketHandler.class, "handlers")
                .set(dispatcher, new Int2ObjectOpenHashMap<PacketHandler>());
        dispatcher.registerPacketHandler(HandlerWeaponUpgradeReq.class);
        dispatcher.registerPacketHandler(HandlerCalcWeaponUpgradeReturnItemsReq.class);
    }

    @AfterEach
    void restoreResourceTables() {
        GameData.getItemDataMap().clear();
        GameData.getItemDataMap().putAll(previousItems);
        GameData.getWeaponLevelDataMap().clear();
        GameData.getWeaponLevelDataMap().putAll(previousLevels);
        GameData.getWeaponPromoteDataMap().clear();
        GameData.getWeaponPromoteDataMap().putAll(previousPromotes);
        if (previousRelicLevel == null) relicLevels().remove(RANK_FIVE_LEVEL_ONE);
        else relicLevels().put(RANK_FIVE_LEVEL_ONE, previousRelicLevel);
        refundMaterials.clear();
        refundMaterials.putAll(previousRefunds);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void nativeWireFieldsDecodeTargetPackedFoodAndOreCount(boolean preview) throws Exception {
        var payload = request(preview, List.of(FOOD, SECOND_FOOD), SMALL_ORE, 3);
        assertEquals(UPGRADE_OPCODE, PacketOpcodes.WeaponUpgradeReq);
        assertEquals(PREVIEW_OPCODE, PacketOpcodes.CalcWeaponUpgradeReturnItemsReq);
        if (preview) {
            var req = CalcWeaponUpgradeReturnItemsReq.parseFrom(payload);
            assertEquals(TARGET, req.getTargetWeaponGuid());
            assertEquals(List.of(FOOD, SECOND_FOOD), req.getFoodWeaponGuidListList());
            assertEquals(List.of(param(SMALL_ORE, 3)), req.getItemParamListList());
            assertTrue(req.getUnknownFields().asMap().isEmpty());
        } else {
            var req = WeaponUpgradeReq.parseFrom(payload);
            assertEquals(TARGET, req.getTargetWeaponGuid());
            assertEquals(List.of(FOOD, SECOND_FOOD), req.getFoodWeaponGuidListList());
            assertEquals(List.of(param(SMALL_ORE, 3)), req.getItemParamListList());
            assertTrue(req.getUnknownFields().asMap().isEmpty());
        }
    }

    @Test
    void cappedWeaponDoesNotConsumeMaterialsOrMora() throws Exception {
        weapon.setLevel(20);
        var counts = Map.copyOf(inventory.counts);
        route(false, List.of(), LARGE_ORE, 1);
        var result = WeaponUpgradeRsp.parseFrom(player.packets.getLast().getData());
        assertEquals(Retcode.RET_WEAPON_LEVEL_INVALID_VALUE, result.getRetcode());
        assertEquals(counts, inventory.counts);
        assertEquals(0, weapon.saves);
    }

    @Test
    void previewAndUpgradeRejectTheSameStaleOrProtectedFodder() throws Exception {
        var food = item(FOOD, 2, 0, 500);
        food.setLocked(true);
        var counts = Map.copyOf(inventory.counts);
        for (var guids : List.of(List.of(FOOD), List.of(SECOND_FOOD), List.of(TARGET))) {
            route(true, guids, SMALL_ORE, 1);
            var preview =
                    CalcWeaponUpgradeReturnItemsRsp.parseFrom(player.packets.getLast().getData());
            assertNotEquals(0, preview.getRetcode());
            route(false, guids, SMALL_ORE, 1);
            var upgrade = WeaponUpgradeRsp.parseFrom(player.packets.getLast().getData());
            assertEquals(Retcode.RET_ITEM_NOT_USABLE_VALUE, upgrade.getRetcode());
        }
        assertEquals(0, weapon.saves);
        assertEquals(counts, inventory.counts);
        assertSame(food, inventory.items.get(FOOD));
    }

    @Test
    void cappedRelicKeepsTheEntireEnhancementOrder() throws Exception {
        var relic = relic(TARGET, 21);
        var food = relic(FOOD, 1);
        var counts = Map.copyOf(inventory.counts);
        system.upgradeRelic(player, TARGET, List.of(FOOD), List.of());
        var result = ReliquaryUpgradeRsp.parseFrom(player.packets.getLast().getData());
        assertEquals(Retcode.RET_ITEM_NOT_USABLE_VALUE, result.getRetcode());
        assertEquals(21, relic.getLevel());
        assertEquals(0, relic.saves);
        assertSame(food, inventory.items.get(FOOD));
        assertEquals(counts, inventory.counts);
    }

    @Test
    void relicRejectsRepeatedFodderAndItemsWithoutARelicExpAction() throws Exception {
        var relic = relic(TARGET, 1);
        var food = relic(FOOD, 1);
        var counts = Map.copyOf(inventory.counts);
        system.upgradeRelic(player, TARGET, List.of(FOOD, FOOD), List.of());
        var result = ReliquaryUpgradeRsp.parseFrom(player.packets.getLast().getData());
        assertEquals(Retcode.RET_ITEM_INVALID_TARGET_VALUE, result.getRetcode());
        system.upgradeRelic(player, TARGET, List.of(FOOD), List.of(param(SMALL_ORE, 1)));
        result = ReliquaryUpgradeRsp.parseFrom(player.packets.getLast().getData());
        assertEquals(Retcode.RET_ITEM_NOT_USABLE_VALUE, result.getRetcode());
        assertEquals(0, relic.saves);
        assertSame(food, inventory.items.get(FOOD));
        assertEquals(counts, inventory.counts);

        system.upgradeRelic(player, TARGET, List.of(FOOD), List.of());
        assertNull(inventory.items.get(FOOD));
        assertTrue(relic.getTotalExp() >= 100);
        assertEquals(1, relic.saves);
        assertEquals(9900, player.getMora());
    }

    @Test
    void refinementCannotConsumeItsTargetOrChargeWhenTheFeedDisappears() throws Exception {
        var food = item(FOOD, 1, 0, 0);
        system.refineWeapon(player, TARGET, TARGET);
        var result = WeaponAwakenRsp.parseFrom(player.packets.getLast().getData());
        assertEquals(Retcode.RET_ITEM_INVALID_TARGET_VALUE, result.getRetcode());
        assertSame(weapon, inventory.items.get(TARGET));
        inventory.refuseRemoval = true;
        system.refineWeapon(player, TARGET, FOOD);
        assertEquals(10000, player.getMora());
        assertEquals(0, weapon.getRefinement());
        assertSame(food, inventory.items.get(FOOD));

        inventory.refuseRemoval = false;
        system.refineWeapon(player, TARGET, FOOD);
        assertEquals(9900, player.getMora());
        assertEquals(1, weapon.getRefinement());
        assertNull(inventory.items.get(FOOD));
    }

    @Test
    void weaponAscensionUsesTheNextStageAdventureRank() throws Exception {
        weapon.setLevel(20);
        var next =
                GSON.fromJson(
                        """
                        {"weaponPromoteId":11501,"promoteLevel":1,"unlockMaxLevel":40,
                        "requiredPlayerLevel":15,"coinCost":100,"costItems":[]}
                        """,
                        WeaponPromoteData.class);
        GameData.getWeaponPromoteDataMap().put(next.getId(), next);
        player.rank = 14;
        system.promoteWeapon(player, TARGET);
        var result = WeaponPromoteRsp.parseFrom(player.packets.getLast().getData());
        assertEquals(Retcode.RET_ITEM_NEED_PLAYER_LEVEL_VALUE, result.getRetcode());
        assertEquals(0, weapon.getPromoteLevel());
        assertEquals(10000, player.getMora());

        player.rank = 15;
        system.promoteWeapon(player, TARGET);
        assertEquals(1, weapon.getPromoteLevel());
        assertEquals(9900, player.getMora());
    }

    @SuppressWarnings("unchecked")
    private static Int2ObjectMap<ReliquaryLevelData> relicLevels() {
        return (Int2ObjectMap<ReliquaryLevelData>)
                GameData.getMapByResourceDef(ReliquaryLevelData.class);
    }

    private RecordingGameItem relic(long guid, int level) throws Exception {
        var definition =
                GSON.fromJson(
                        """
                        {"id":991501,"itemType":"ITEM_RELIQUARY","maxLevel":21,"rankLevel":5,"baseConvExp":100}
                        """,
                        ItemData.class);
        GameData.getItemDataMap().put(RELIC_ID, definition);
        relicLevels()
                .put(
                        RANK_FIVE_LEVEL_ONE,
                        GSON.fromJson(
                                "{\"rank\":5,\"level\":1,\"exp\":1000}", ReliquaryLevelData.class));
        var relic = new RecordingGameItem(definition);
        field(GameItem.class, "guid").set(relic, guid);
        relic.setLevel(level);
        inventory.items.put(guid, relic);
        return relic;
    }

    @Test
    void nativePreviewRoutesAndReturnsLeftoversWithoutChangingInventory() throws Exception {
        weapon.setLevel(19);
        weapon.setExp(500);
        weapon.setTotalExp(18500);
        var food = item(FOOD, 2, 0, 500);
        var counts = Map.copyOf(inventory.counts);

        route(true, List.of(FOOD), SMALL_ORE, 3);

        assertEquals(1, player.packets.size());
        var packet = player.packets.get(0);
        assertEquals(104, packet.getOpcode());
        assertEquals(PacketOpcodes.CalcWeaponUpgradeReturnItemsRsp, packet.getOpcode());
        var rsp = CalcWeaponUpgradeReturnItemsRsp.parseFrom(packet.getData());
        assertEquals(TARGET, rsp.getTargetWeaponGuid());
        assertEquals(0, rsp.getRetcode());
        assertEquals(List.of(param(SMALL_ORE, 4)), rsp.getItemParamListList());
        var wire = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(List.of(TARGET), wire.getField(5).getVarintList());
        assertEquals(1, wire.getField(2).getLengthDelimitedList().size());
        assertEquals(
                param(SMALL_ORE, 4),
                ItemParam.parseFrom(wire.getField(2).getLengthDelimitedList().get(0)));
        assertFalse(wire.hasField(14));
        assertEquals(19, weapon.getLevel());
        assertEquals(500, weapon.getExp());
        assertEquals(18500, weapon.getTotalExp());
        assertEquals(0, weapon.saves);
        assertEquals(counts, inventory.counts);
        assertSame(food, inventory.items.get(FOOD));
        assertEquals(1, food.getCount());
    }

    @Test
    void nativeUpgradeRoutesOrePaymentPartialExperienceAndItemNotification() throws Exception {
        weapon.setExp(400);
        weapon.setTotalExp(400);

        route(false, List.of(), SMALL_ORE, 3);

        assertEquals(1, weapon.getLevel());
        assertEquals(700, weapon.getExp());
        assertEquals(700, weapon.getTotalExp());
        assertEquals(7, inventory.counts.get(SMALL_ORE));
        assertEquals(9970, inventory.counts.get(MORA));
        assertEquals(1, weapon.saves);
        assertUpgradePackets(1, 1, List.of());
    }

    @Test
    void foodAndOresUpgradeMultipleLevelsWithoutChargingForInheritedExperience() throws Exception {
        var food = item(FOOD, 2, 0, 1000);

        route(false, List.of(FOOD), LARGE_ORE, 3);

        assertEquals(5, weapon.getLevel());
        assertEquals(0, weapon.getExp());
        assertEquals(4000, weapon.getTotalExp());
        assertEquals(7, inventory.counts.get(LARGE_ORE));
        assertEquals(9680, inventory.counts.get(MORA));
        assertFalse(inventory.items.containsKey(FOOD));
        assertEquals(0, food.getCount());
        assertEquals(1, weapon.saves);
        assertUpgradePackets(1, 5, List.of());
    }

    @Test
    void levelCapRefundMatchesThePreviewAndStopsAtTheAscensionLimit() throws Exception {
        weapon.setLevel(19);
        weapon.setExp(500);
        weapon.setTotalExp(18500);
        route(true, List.of(), LARGE_ORE, 2);
        var preview = CalcWeaponUpgradeReturnItemsRsp.parseFrom(player.packets.get(0).getData());
        var leftovers = List.of(param(LARGE_ORE, 1), param(SMALL_ORE, 5));
        assertEquals(leftovers, preview.getItemParamListList());
        player.packets.clear();

        route(false, List.of(), LARGE_ORE, 2);

        assertEquals(20, weapon.getLevel());
        assertEquals(0, weapon.getExp());
        assertEquals(19000, weapon.getTotalExp());
        assertEquals(9, inventory.counts.get(LARGE_ORE));
        assertEquals(15, inventory.counts.get(SMALL_ORE));
        assertEquals(9800, inventory.counts.get(MORA));
        assertEquals(1, weapon.saves);
        assertUpgradePackets(19, 20, leftovers);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void insufficientOresOrMoraLeaveTheWeaponAndFoodUntouched(boolean insufficientMora)
            throws Exception {
        var food = item(FOOD, 2, 0, 1000);
        inventory.counts.put(insufficientMora ? MORA : LARGE_ORE, insufficientMora ? 100 : 2);
        var counts = Map.copyOf(inventory.counts);

        route(false, List.of(FOOD), LARGE_ORE, 3);

        assertEquals(1, weapon.getLevel());
        assertEquals(0, weapon.getExp());
        assertEquals(0, weapon.getTotalExp());
        assertEquals(0, weapon.saves);
        assertEquals(counts, inventory.counts);
        assertSame(food, inventory.items.get(FOOD));
        assertEquals(1, food.getCount());
        assertTrue(player.packets.isEmpty());
    }

    private void addOre(int itemId, int exp) throws Exception {
        var data =
                GSON.fromJson(
                        "{\"id\":"
                                + itemId
                                + ",\"itemType\":\"ITEM_MATERIAL\","
                                + "\"materialType\":\"MATERIAL_WEAPON_EXP_STONE\",\"stackLimit\":9999}",
                        ItemData.class);
        field(ItemData.class, "itemUseActions")
                .set(data, List.of(new ItemUseAddWeaponExp(new String[] {Integer.toString(exp)})));
        GameData.getItemDataMap().put(itemId, data);
    }

    private RecordingGameItem item(long guid, int level, int exp, int totalExp) throws Exception {
        var item = new RecordingGameItem(GameData.getItemDataMap().get(WEAPON_ID));
        field(GameItem.class, "guid").set(item, guid);
        item.setLevel(level);
        item.setExp(exp);
        item.setTotalExp(totalExp);
        inventory.items.put(guid, item);
        return item;
    }

    private void route(boolean preview, List<Long> foods, int oreId, int count) throws Exception {
        dispatcher.handle(
                session,
                preview ? PREVIEW_OPCODE : UPGRADE_OPCODE,
                new byte[0],
                request(preview, foods, oreId, count));
    }

    private void assertUpgradePackets(int oldLevel, int newLevel, List<ItemParam> leftovers)
            throws Exception {
        assertEquals(
                List.of(PacketOpcodes.StoreItemChangeNotify, PacketOpcodes.WeaponUpgradeRsp),
                player.packets.stream().map(BasePacket::getOpcode).toList());
        var changed = StoreItemChangeNotify.parseFrom(player.packets.get(0).getData());
        assertEquals(1, changed.getItemListCount());
        assertEquals(TARGET, changed.getItemList(0).getGuid());
        assertEquals(newLevel, changed.getItemList(0).getEquip().getWeapon().getLevel());
        assertEquals(weapon.getExp(), changed.getItemList(0).getEquip().getWeapon().getExp());
        var packet = player.packets.get(1);
        assertEquals(26830, packet.getOpcode());
        var response = WeaponUpgradeRsp.parseFrom(packet.getData());
        assertEquals(0, response.getRetcode());
        assertEquals(TARGET, response.getTargetWeaponGuid());
        assertEquals(oldLevel, response.getOldLevel());
        assertEquals(newLevel, response.getCurLevel());
        assertEquals(leftovers, response.getItemParamListList());
        var wire = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(List.of(TARGET), wire.getField(7).getVarintList());
        assertEquals(List.of((long) oldLevel), wire.getField(4).getVarintList());
        assertEquals(List.of((long) newLevel), wire.getField(5).getVarintList());
        assertEquals(leftovers.size(), wire.getField(8).getLengthDelimitedList().size());
        for (int index = 0; index < leftovers.size(); index++) {
            assertEquals(
                    leftovers.get(index),
                    ItemParam.parseFrom(wire.getField(8).getLengthDelimitedList().get(index)));
        }
        assertFalse(wire.hasField(15));
    }

    // Independent of generated builders so a stale schema cannot make the request test pass.
    private static byte[] request(boolean preview, List<Long> foods, int oreId, int count)
            throws Exception {
        var bytes = new ByteArrayOutputStream();
        var out = CodedOutputStream.newInstance(bytes);
        out.writeUInt64(preview ? 4 : 15, TARGET);
        if (!foods.isEmpty()) {
            var packed = new ByteArrayOutputStream();
            var foodOut = CodedOutputStream.newInstance(packed);
            for (long guid : foods) foodOut.writeUInt64NoTag(guid);
            foodOut.flush();
            out.writeByteArray(2, packed.toByteArray());
        }
        var ore = new ByteArrayOutputStream();
        var oreOut = CodedOutputStream.newInstance(ore);
        oreOut.writeUInt32(1, oreId);
        oreOut.writeUInt32(2, count);
        oreOut.flush();
        out.writeByteArray(preview ? 6 : 11, ore.toByteArray());
        out.flush();
        return bytes.toByteArray();
    }

    private static ItemParam param(int itemId, int count) {
        return ItemParam.newBuilder().setItemId(itemId).setCount(count).build();
    }

    private static Field field(Class<?> type, String name) throws Exception {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        return type.cast(unsafe.allocateInstance(type));
    }

    private static final class RecordingGameItem extends GameItem {
        private int saves;

        private RecordingGameItem(ItemData data) {
            super(data);
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class RecordingInventory extends Inventory {
        private Map<Long, GameItem> items;
        private Map<Integer, Integer> counts;
        private boolean refuseRemoval;

        private RecordingInventory() {
            super(null);
        }

        @Override
        public GameItem getItemByGuid(long guid) {
            return items.get(guid);
        }

        @Override
        public boolean payItems(ItemParamData[] costs) {
            return payItems(List.of(costs));
        }

        @Override
        public boolean payItems(Iterable<ItemParamData> costs) {
            var totals = new HashMap<Integer, Integer>();
            costs.forEach(cost -> totals.merge(cost.getId(), cost.getCount(), Integer::sum));
            if (totals.entrySet().stream()
                    .anyMatch(cost -> counts.getOrDefault(cost.getKey(), 0) < cost.getValue())) {
                return false;
            }
            totals.forEach((id, amount) -> counts.merge(id, -amount, Integer::sum));
            return true;
        }

        @Override
        public void removeItems(List<GameItem> foods) {
            foods.forEach(food -> {
                items.remove(food.getGuid());
                food.setCount(0);
            });
        }

        @Override
        public synchronized boolean removeItem(GameItem food, int count) {
            if (refuseRemoval || items.remove(food.getGuid()) == null) return false;
            food.setCount(0);
            return true;
        }

        @Override
        public void addItemParams(Collection<ItemParam> refunds) {
            refunds.forEach(
                    refund -> counts.merge(refund.getItemId(), refund.getCount(), Integer::sum));
        }
    }

    private static final class RecordingPlayer extends Player {
        private RecordingInventory inventory;
        private List<BasePacket> packets;
        private int rank;

        @Override
        public int getLevel() {
            return rank;
        }

        @Override
        public int getMora() {
            return inventory.counts.get(MORA);
        }

        @Override
        public boolean setMora(int amount) {
            inventory.counts.put(MORA, amount);
            return true;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public int getUid() {
            return 900001;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }
    }

    private static final class RecordingSession extends GameSession {
        private RecordingPlayer player;
        private GameServer server;

        private RecordingSession() {
            super(null);
        }

        @Override
        public Player getPlayer() {
            return player;
        }

        @Override
        public GameServer getServer() {
            return server;
        }

        @Override
        public void send(BasePacket packet) {
            player.packets.add(packet);
        }
    }
}
