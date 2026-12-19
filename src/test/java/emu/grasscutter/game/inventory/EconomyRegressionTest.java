package emu.grasscutter.game.inventory;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ExpeditionData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.avatar.AvatarCostumeData;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarFlycloakData;
import emu.grasscutter.data.server.DropTableExcelConfigData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.drop.DropSystem;
import emu.grasscutter.game.expedition.ExpeditionSystem;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.systems.InventorySystem;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.AvatarExpeditionGetRewardReqOuterClass.AvatarExpeditionGetRewardReq;
import emu.grasscutter.net.proto.AvatarExpeditionGetRewardRspOuterClass.AvatarExpeditionGetRewardRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeoffEquipReqOuterClass.TakeoffEquipReq;
import emu.grasscutter.net.proto.TakeoffEquipRspOuterClass.TakeoffEquipRsp;
import emu.grasscutter.net.proto.WearEquipReqOuterClass.WearEquipReq;
import emu.grasscutter.net.proto.WearEquipRspOuterClass.WearEquipRsp;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerAvatarExpeditionGetRewardReq;
import emu.grasscutter.server.packet.recv.HandlerTakeoffEquipReq;
import emu.grasscutter.server.packet.recv.HandlerWearEquipReq;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class EconomyRegressionTest {
    @Test
    void rewardClaimUsesTheNativeExpeditionDurationAndKeepsMissingPayoutPending() throws Exception {
        var server = TestPlayers.server();
        var expeditions = new ExpeditionSystem(server);
        expeditions.getExpeditionRewardDataList().remove(101);
        setServerSystem(server, "expeditionSystem", expeditions);
        setServerSystem(server, "dropSystem", new DropSystem(server));
        var player = new RecordingPlayer();
        var session = player.session(server);
        var spots = GameData.getExpeditionDataMap();
        var drops = GameData.getDropTableExcelConfigDataMap();
        var items = GameData.getItemDataMap();
        var originalSpot =
                spots.put(
                        101,
                        JsonUtils.decode(
                                """
                                {"ID":101,"timeRewardVec":[{"htime":4,"reward_drop_id":205010100}]}
                                """,
                                ExpeditionData.class));
        var originalDrop =
                drops.put(
                        205010100,
                        JsonUtils.decode(
                                """
                                {"id":205010100,"randomType":1,"nodeType":1,"sourceType":31,"dropVec":[
                                  {"itemId":101001,"countRange":"4;5","weight":10000},
                                  {"itemId":101002,"countRange":"2;3","weight":10000}
                                ]}
                                """,
                                DropTableExcelConfigData.class));
        var iron = items.put(101001, material(101001));
        var whiteIron = items.put(101002, material(101002));
        try {
            player.addExpeditionInfo(1, 101, 4, 0);
            player.addExpeditionInfo(2, 101, 8, 0);
            player.getExpeditionInfo(1).setState(2);
            player.getExpeditionInfo(2).setState(2);
            var request = AvatarExpeditionGetRewardReq.newBuilder().setIsClaimAll(true).build();
            new HandlerAvatarExpeditionGetRewardReq().handle(session, null, request.toByteArray());

            var result =
                    AvatarExpeditionGetRewardRsp.parseFrom(player.packets.getFirst().getData());
            assertEquals(Retcode.RET_SUCC_VALUE, result.getRetcode());
            assertEquals(1, result.getExpeditionRewardListCount());
            var rewards = result.getExpeditionRewardList(0).getItemListList();
            assertEquals(101001, rewards.get(0).getItemId());
            assertTrue(rewards.get(0).getCount() >= 4 && rewards.get(0).getCount() <= 5);
            assertEquals(101002, rewards.get(1).getItemId());
            assertTrue(rewards.get(1).getCount() >= 2 && rewards.get(1).getCount() <= 3);
            assertNull(player.getExpeditionInfo(1));
            assertEquals(2, player.getExpeditionInfo(2).getState());
        } finally {
            restore(spots, 101, originalSpot);
            restore(drops, 205010100, originalDrop);
            restore(items, 101001, iron);
            restore(items, 101002, whiteIron);
        }
    }

    @Test
    void staleEquipmentRequestsReturnTheFailedOperationToTheClient() throws Exception {
        var player = new RecordingPlayer();
        var session = player.session(null);
        var wear = WearEquipReq.newBuilder().setAvatarGuid(1).setEquipGuid(2).build();
        var takeoff = TakeoffEquipReq.newBuilder().setAvatarGuid(1).setSlot(3).build();
        new HandlerWearEquipReq().handle(session, null, wear.toByteArray());
        new HandlerTakeoffEquipReq().handle(session, null, takeoff.toByteArray());

        var worn = WearEquipRsp.parseFrom(player.packets.get(0).getData());
        assertEquals(1, worn.getAvatarGuid());
        assertEquals(2, worn.getEquipGuid());
        assertEquals(Retcode.RET_FAIL_VALUE, worn.getRetcode());
        var removed = TakeoffEquipRsp.parseFrom(player.packets.get(1).getData());
        assertEquals(1, removed.getAvatarGuid());
        assertEquals(3, removed.getSlot());
        assertEquals(Retcode.RET_FAIL_VALUE, removed.getRetcode());
    }

    @Test
    void incompatibleWeaponDoesNotReplaceTheAvatarsExistingWeapon() throws Exception {
        var player = new RecordingPlayer();
        var definition =
                JsonUtils.decode(
                        "{\"id\":10000021,\"weaponType\":\"WEAPON_BOW\"}", AvatarData.class);
        var avatar =
                new Avatar() {
                    {
                        setAvatarData(definition);
                    }
                };
        var id = Avatar.class.getDeclaredField("avatarId");
        id.setAccessible(true);
        id.setInt(avatar, 10000021);
        avatar.setOwner(player);
        var bow = weapon(10005, "WEAPON_BOW");
        var sword = weapon(10002, "WEAPON_SWORD_ONE_HAND");
        assertTrue(avatar.equipItem(bow, false));
        assertFalse(avatar.equipItem(sword, false));
        assertSame(bow, avatar.getEquipBySlot(EquipType.EQUIP_WEAPON));
        assertEquals(10000021, bow.getEquipCharacter());
        assertEquals(0, sword.getEquipCharacter());
    }

    @Test
    void cosmeticItemsSurviveUnresolvedUnlocksAndWorkAfterResourcesAreRestored() {
        int costumeId = 991221;
        int gliderId = 991222;
        var costumes = GameData.getAvatarCostumeDataMap();
        var gliders = GameData.getAvatarFlycloakDataMap();
        var originalCostume = costumes.remove(costumeId);
        var originalGlider = gliders.remove(gliderId);
        try {
            var player = new RecordingPlayer();
            var system = new InventorySystem(null);
            var costumeCard = cosmeticItem(991231, costumeId, "ITEM_USE_GAIN_COSTUME");
            var gliderCard = cosmeticItem(991232, gliderId, "ITEM_USE_GAIN_FLYCLOAK");

            player.inventory.heldItem = costumeCard;
            assertNull(system.useItem(player, 0, 4, 1, 0, false));
            assertEquals(2, costumeCard.getCount());

            player.inventory.heldItem = gliderCard;
            assertNull(system.useItem(player, 0, 4, 1, 0, false));
            assertEquals(2, gliderCard.getCount());

            costumes.put(
                    costumeId,
                    JsonUtils.decode("{\"skinId\":" + costumeId + "}", AvatarCostumeData.class));
            gliders.put(
                    gliderId,
                    JsonUtils.decode(
                            "{\"flycloakId\":" + gliderId + "}", AvatarFlycloakData.class));

            player.inventory.heldItem = costumeCard;
            assertSame(costumeCard, system.useItem(player, 0, 4, 1, 0, false));
            assertTrue(player.getCostumeList().contains(costumeId));

            player.inventory.heldItem = gliderCard;
            assertSame(gliderCard, system.useItem(player, 0, 4, 1, 0, false));
            assertTrue(player.getFlyCloakList().contains(gliderId));
            assertEquals(1, costumeCard.getCount());
            assertEquals(1, gliderCard.getCount());
        } finally {
            restore(costumes, costumeId, originalCostume);
            restore(gliders, gliderId, originalGlider);
        }
    }

    private static GameItem cosmeticItem(int itemId, int unlockId, String operation) {
        var definition =
                JsonUtils.decode(
                        """
                        {"id":%d,"itemType":"ITEM_MATERIAL","stackLimit":2,
                         "itemUse":[{"useOp":"%s","useParam":["%d"]}]}
                        """
                                .formatted(itemId, operation, unlockId),
                        ItemData.class);
        definition.onLoad();
        return new GameItem(definition, 2);
    }

    private static ItemData material(int id) {
        return JsonUtils.decode(
                """
                {"id":%d,"itemType":"ITEM_MATERIAL","stackLimit":999}
                """
                        .formatted(id),
                ItemData.class);
    }

    private static GameItem weapon(int id, String type) {
        var data =
                JsonUtils.decode(
                        """
                        {"id":%d,"itemType":"ITEM_WEAPON","weaponType":"%s"}
                        """
                                .formatted(id, type),
                        ItemData.class);
        data.onLoad();
        return new GameItem(data) {
            @Override
            public void save() {}
        };
    }

    private static void setServerSystem(GameServer server, String name, Object value)
            throws Exception {
        var field = GameServer.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(server, value);
    }

    private static <T> void restore(Map<Integer, T> map, int id, T value) {
        if (value == null) map.remove(id);
        else map.put(id, value);
    }

    private static class RecordingPlayer extends Player {
        final ArrayList<BasePacket> packets = new ArrayList<>();
        final RecordingInventory inventory = new RecordingInventory(this);
        private GameServer server;

        GameSession session(GameServer server) {
            this.server = server;
            return new GameSession(server) {
                @Override
                public Player getPlayer() {
                    return RecordingPlayer.this;
                }

                @Override
                public void send(BasePacket packet) {
                    packets.add(packet);
                }
            };
        }

        @Override
        public GameServer getServer() {
            return server;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }

        @Override
        public void save() {}
    }

    private static class RecordingInventory extends Inventory {
        GameItem heldItem;

        RecordingInventory(Player player) {
            super(player);
        }

        @Override
        public GameItem getItemByGuid(long guid) {
            return guid == 4 ? heldItem : null;
        }

        @Override
        public boolean removeItem(GameItem item, int count) {
            if (item != heldItem || count > item.getCount()) return false;
            item.setCount(item.getCount() - count);
            return true;
        }

        @Override
        public InventoryAddResult addItems(
                Collection<GameItem> items,
                ActionReason reason,
                InventoryAddPolicy policy,
                BooleanSupplier authorize,
                Runnable confirmed) {
            if (!authorize.getAsBoolean()) {
                return InventoryAddResult.rejected(
                        items, InventoryAddResult.Status.AUTHORIZATION_FAILED);
            }
            confirmed.run();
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
}
