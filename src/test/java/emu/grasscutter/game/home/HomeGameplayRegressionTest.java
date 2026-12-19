package emu.grasscutter.game.home;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.config.ConfigGlobalCombat;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.FurnitureMakeConfigData;
import emu.grasscutter.data.excels.HomeWorldLevelData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardData;
import emu.grasscutter.data.excels.avatar.AvatarFetterLevelData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.avatar.AvatarStorage;
import emu.grasscutter.game.home.suite.event.HomeAvatarRewardEvent;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.systems.InventorySystem;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.FurnitureMakeDataOuterClass.FurnitureMakeData;
import emu.grasscutter.net.proto.FurnitureMakeRspOuterClass.FurnitureMakeRsp;
import emu.grasscutter.net.proto.FurnitureMakeStartRspOuterClass.FurnitureMakeStartRsp;
import emu.grasscutter.net.proto.GetHomeLevelUpRewardReqOuterClass.GetHomeLevelUpRewardReq;
import emu.grasscutter.net.proto.GetHomeLevelUpRewardRspOuterClass.GetHomeLevelUpRewardRsp;
import emu.grasscutter.net.proto.HomeResourceTakeFetterExpRspOuterClass.HomeResourceTakeFetterExpRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerGetHomeLevelUpRewardReq;
import emu.grasscutter.server.packet.recv.HandlerHomeResourceTakeFetterExpReq;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

final class HomeGameplayRegressionTest {
    private static final Gson GSON = new Gson();
    private static final int MAKE = 991481;
    private static final int FURNITURE = 991482;
    private static final int BLUEPRINT = 991483;
    private static final int REWARD = 991484;
    private static final int PRIZE = 991485;
    private static final int LEVEL = 91;

    private final RecordingPlayer player = new RecordingPlayer();
    private final List<Runnable> restore = new ArrayList<>();

    @AfterEach
    void restoreResourceMaps() {
        restore.reversed().forEach(Runnable::run);
    }

    @Test
    void sameRecipeOrdersReceiveDistinctIndicesAndOldDuplicatesAreReassigned() throws Exception {
        registerRecipe();
        var furniture = player.getFurnitureManager();
        var oldSlots = player.home.getFurnitureMakeSlotItemList();
        oldSlots.add(FurnitureMakeSlotItem.of().index(0).makeId(MAKE).beginTime(10).build());
        oldSlots.add(FurnitureMakeSlotItem.of().index(0).makeId(MAKE).beginTime(20).build());
        furniture.queryStatus();
        var queried = FurnitureMakeRsp.parseFrom(player.session.lastData());
        assertEquals(
                List.of(0, 1),
                slotIndices(queried.getFurnitureMakeSlot().getFurnitureMakeDataListList()));
        assertEquals(
                List.of(10, 20),
                oldSlots.stream().map(FurnitureMakeSlotItem::getBeginTime).toList());

        furniture.startMake(MAKE, 0);
        var started = FurnitureMakeStartRsp.parseFrom(player.session.lastData());
        assertEquals(0, started.getRetcode());
        assertEquals(
                List.of(0, 1, 2),
                slotIndices(started.getFurnitureMakeSlot().getFurnitureMakeDataListList()));
        assertEquals(1, player.inventory.payments);
    }

    @Test
    void craftingUsesTheBlueprintOutputIdAndRejectsUnlearnedRecipesBeforePayment()
            throws Exception {
        registerRecipe();
        var blueprint =
                GSON.fromJson(
                        """
                        {"id":991483,"itemType":"ITEM_MATERIAL","itemUse":[
                          {"useOp":"ITEM_USE_UNLOCK_FURNITURE_FORMULA","useParam":["991482"]}]}
                        """,
                        ItemData.class);
        blueprint.onLoad();
        replace(GameData.getItemDataMap(), BLUEPRINT, blueprint);
        var furniture = player.getFurnitureManager();
        player.getUnlockedFurniture().add(MAKE);

        furniture.startMake(MAKE, 0);
        assertEquals(
                Retcode.RET_FURNITURE_MAKE_LOCKED_VALUE,
                FurnitureMakeStartRsp.parseFrom(player.session.lastData()).getRetcode());
        assertEquals(0, player.inventory.payments);
        assertTrue(player.home.getFurnitureMakeSlotItemList().isEmpty());

        assertTrue(furniture.unlockFurnitureFormula(FURNITURE));
        furniture.startMake(MAKE, 0);
        assertEquals(0, FurnitureMakeStartRsp.parseFrom(player.session.lastData()).getRetcode());
        assertEquals(1, player.inventory.payments);
    }

    @Test
    void staleCompanionGiftRequestAndFailedDeliveryKeepTheActiveGift() throws Exception {
        registerReward();
        var previousCombat = GameData.getConfigGlobalCombat();
        GameData.setConfigGlobalCombat(new ConfigGlobalCombat());
        restore.add(() -> GameData.setConfigGlobalCombat(previousCombat));
        var world = new HomeWorld(createServer(), player);
        var manager = world.getModuleManager();
        manager.getRewardEvents().add(new HomeAvatarRewardEvent(player, 1, REWARD, 1, 1, 1));
        manager.getRewardEvents().add(new HomeAvatarRewardEvent(player, 1, REWARD, 1, 1, 2));
        manager.getRewardEvents().add(new HomeAvatarRewardEvent(player, 2, REWARD, 2, 2, 2));

        assertTrue(manager.claimAvatarRewards(2).right().isPresent());
        player.inventory.refuse = true;
        assertTrue(manager.claimAvatarRewards(1).right().isPresent());
        assertEquals(1, manager.toRewardEventProto().getRewardEvent().getEventId());
        assertFalse(player.home.isRewardEventFinished(1));

        player.inventory.refuse = false;
        assertEquals(2, manager.claimAvatarRewards(1).left().orElseThrow().getFirst().getCount());
        assertTrue(player.home.isRewardEventFinished(1));
        assertTrue(manager.claimAvatarRewards(1).right().isPresent());
        assertEquals(2, manager.toRewardEventProto().getRewardEvent().getEventId());
        assertEquals(1, player.inventory.grants);
    }

    @Test
    void trustRankRewardsRequireTheRankAndRemainClaimableAfterInventoryRefusal() throws Exception {
        registerLevel(LEVEL);
        registerLevel(LEVEL + 1);
        registerReward();

        assertNotEquals(0, claimLevel(LEVEL + 1).getRetcode());
        assertNotEquals(0, claimLevel(LEVEL - 1).getRetcode());
        assertEquals(0, player.inventory.grants);
        player.inventory.refuse = true;
        assertNotEquals(0, claimLevel(LEVEL).getRetcode());
        assertTrue(player.getHomeRewardedLevels().isEmpty());

        player.inventory.refuse = false;
        assertEquals(0, claimLevel(LEVEL).getRetcode());
        assertEquals(Set.of(LEVEL), player.getHomeRewardedLevels());
        assertEquals(0, claimLevel(LEVEL).getRetcode());
        assertEquals(1, player.inventory.grants);
        assertEquals(1, player.saves);
    }

    @Test
    void realmBountyKeepsUnusableExperienceAndPaysEachEligibleCompanionOnce() throws Exception {
        player.home.setStoredFetterExp(35);
        player.setCurrentRealmId(5);
        assertEquals(35, claimBounty().getFetterExp().getStoreValue());

        replace(
                GameData.getAvatarFetterLevelDataMap(),
                1,
                GSON.fromJson(
                        "{\"fetter_level\":1,\"need_exp\":100}", AvatarFetterLevelData.class));
        player.getAvatars().getAvatars().put(1, new Avatar());
        var maxed = new Avatar();
        maxed.setFetterLevel(10);
        player.getAvatars().getAvatars().put(2, maxed);
        player.home.getSceneMap().put(2005, arranged(1, 2));
        player.home.getMainHouseMap().put(2005, arranged(1, 3));
        player.getAvatars().getAvatars().remove(1);
        assertEquals(Retcode.RET_HOME_AVATAR_NOT_SHOW_VALUE, claimBounty().getRetcode());
        assertEquals(35, player.home.getStoredFetterExp());

        var companion = new Avatar();
        player.getAvatars().getAvatars().put(1, companion);
        var server = createServer();
        player.server = server;
        setServerField(
                server,
                "inventorySystem",
                new InventorySystem(server) {
                    @Override
                    public void upgradeAvatarFetterLevel(Player owner, Avatar avatar, int amount) {
                        assertSame(companion, avatar);
                        avatar.setFetterExp(avatar.getFetterExp() + amount);
                    }
                });
        var result = claimBounty();
        assertEquals(0, result.getRetcode());
        assertEquals(0, result.getFetterExp().getStoreValue());
        assertEquals(35, companion.getFetterExp());
        assertEquals(0, claimBounty().getRetcode());
        assertEquals(35, companion.getFetterExp());
    }

    private void registerRecipe() {
        registerLevel(LEVEL);
        replace(
                GameData.getFurnitureMakeConfigDataMap(),
                MAKE,
                GSON.fromJson(
                        """
                        {"configID":991481,"furnitureItemID":991482,"count":1,"makeTime":30,
                         "materialItems":[{"id":101308,"count":2}]}
                        """,
                        FurnitureMakeConfigData.class));
    }

    private void registerLevel(int level) {
        replace(
                GameData.getHomeWorldLevelDataMap(),
                level,
                GSON.fromJson(
                        "{\"level\":"
                                + level
                                + ",\"rewardId\":991484,\"furnitureMakeSlotCount\":4}",
                        HomeWorldLevelData.class));
    }

    private void registerReward() {
        replace(
                GameData.getItemDataMap(),
                PRIZE,
                GSON.fromJson(
                        "{\"id\":991485,\"itemType\":\"ITEM_MATERIAL\",\"stackLimit\":100}",
                        ItemData.class));
        var reward = new RewardData();
        reward.rewardId = REWARD;
        reward.rewardItemList = List.of(new ItemParamData(PRIZE, 2));
        replace(GameData.getRewardDataMap(), REWARD, reward);
    }

    private <T> void replace(Map<Integer, T> map, int id, T value) {
        var old = map.put(id, value);
        restore.add(() -> {
            if (old == null) map.remove(id);
            else map.put(id, old);
        });
    }

    private GetHomeLevelUpRewardRsp claimLevel(int level) throws Exception {
        new HandlerGetHomeLevelUpRewardReq()
                .handle(
                        player.session,
                        new byte[0],
                        GetHomeLevelUpRewardReq.newBuilder().setLevel(level).build().toByteArray());
        return GetHomeLevelUpRewardRsp.parseFrom(player.session.lastData());
    }

    private HomeResourceTakeFetterExpRsp claimBounty() throws Exception {
        new HandlerHomeResourceTakeFetterExpReq().handle(player.session, new byte[0], new byte[0]);
        return HomeResourceTakeFetterExpRsp.parseFrom(player.session.lastData());
    }

    private static List<Integer> slotIndices(List<FurnitureMakeData> slots) {
        return slots.stream().map(FurnitureMakeData::getIndex).toList();
    }

    private static HomeSceneItem arranged(int... avatarIds) {
        var npcs =
                Arrays.stream(avatarIds)
                        .mapToObj(id -> HomeNPCItem.of().avatarId(id).build())
                        .toList();
        return HomeSceneItem.of()
                .blockItems(Map.of(1, HomeBlockItem.of().deployNPCList(npcs).build()))
                .build();
    }

    private static GameServer createServer() throws ReflectiveOperationException {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var server = (GameServer) ((Unsafe) field.get(null)).allocateInstance(GameServer.class);
        setServerField(server, "worlds", new HashSet<>());
        return server;
    }

    private static void setServerField(GameServer server, String name, Object value)
            throws ReflectiveOperationException {
        var field = GameServer.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(server, value);
    }

    private static final class RecordingPlayer extends Player {
        final GameHome home = new TransientHome();
        final AvatarStorage avatars = new AvatarStorage(this);
        final RecordingInventory inventory = new RecordingInventory(this);
        final RecordingSession session = new RecordingSession(this);
        GameServer server;
        int saves;

        @Override
        public GameHome getHome() {
            return home;
        }

        @Override
        public AvatarStorage getAvatars() {
            return avatars;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public GameSession getSession() {
            return session;
        }

        @Override
        public GameServer getServer() {
            return server;
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class TransientHome extends GameHome {
        private TransientHome() {
            super(
                    null,
                    0,
                    null,
                    LEVEL,
                    0,
                    0,
                    0,
                    0,
                    0,
                    new ArrayList<>(),
                    new ConcurrentHashMap<>(),
                    new ConcurrentHashMap<>(),
                    new HashSet<>(),
                    0,
                    new HashMap<>(),
                    new HashSet<>());
        }

        @Override
        public void save() {}
    }

    private static final class RecordingInventory extends Inventory {
        boolean refuse;
        int grants;
        int payments;

        private RecordingInventory(Player player) {
            super(player);
        }

        @Override
        public boolean payItems(Iterable<ItemParamData> items) {
            payments++;
            return true;
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
            if (refuse)
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
            grants++;
            return new InventoryAddResult(
                    items.stream()
                            .map(item ->
                                    new InventoryAddResult.Entry(
                                            item.getItemId(),
                                            item.getCount(),
                                            item.getCount(),
                                            InventoryAddResult.Status.ADDED))
                            .toList());
        }
    }

    private static final class RecordingSession extends GameSession {
        final Player player;
        final List<BasePacket> packets = new ArrayList<>();

        private RecordingSession(Player player) {
            super(null);
            this.player = player;
        }

        @Override
        public Player getPlayer() {
            return player;
        }

        @Override
        public void send(BasePacket packet) {
            packets.add(packet);
        }

        byte[] lastData() {
            return packets.getLast().getData();
        }
    }
}
