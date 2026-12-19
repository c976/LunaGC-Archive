package emu.grasscutter.game.managers;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.avatar.AvatarStorage;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.game.systems.InventorySystem;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarPropNotifyOuterClass.AvatarPropNotify;
import emu.grasscutter.net.proto.AvatarSatiationDataNotifyOuterClass.AvatarSatiationDataNotify;
import emu.grasscutter.net.proto.DestroyMaterialRspOuterClass.DestroyMaterialRsp;
import emu.grasscutter.net.proto.MaterilaInfoOuterClass.MaterilaInfo;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class ConsumableRecoveryTest {
    private static final Gson GSON = new Gson();
    private static final int REFUND_ORE = 991811;

    @Test
    void disabledResinModeLeavesFragileResinInTheBag() {
        var player = new TestPlayer();
        var definition =
                GSON.fromJson(
                        """
                        {"id":107009,"itemType":"ITEM_MATERIAL","materialType":"MATERIAL_CONSUME_BATCH_USE",
                        "useTarget":"ITEM_USE_TARGET_NONE",
                        "itemUse":[{"useOp":"ITEM_USE_ADD_ITEM","useParam":["106","60"]}]}
                        """,
                        ItemData.class);
        definition.onLoad();
        var resin = new GameItem(definition, 2);
        player.inventory.items.put(1L, resin);
        var system = new InventorySystem(null);

        var resinOptions = GAME_OPTIONS.resinOptions;
        boolean original = resinOptions.resinUsage;
        try {
            resinOptions.resinUsage = false;
            assertNull(system.useItem(player, 0, 1, 1, 0, false));
            assertEquals(2, resin.getCount());
            assertEquals(0, player.inventory.restoredResin);

            resinOptions.resinUsage = true;
            assertSame(resin, system.useItem(player, 0, 1, 1, 0, false));
            assertEquals(1, resin.getCount());
            assertEquals(60, player.inventory.restoredResin);
        } finally {
            resinOptions.resinUsage = original;
        }
    }

    @Test
    void foodReportsTotalFullnessAndStartsPenaltyOnlyWhenReallyOverfull() throws Exception {
        var player = new TestPlayer();
        var manager = player.getSatiationManager();
        player.avatar.setSatiation(6000);

        assertTrue(manager.addSatiation(player.avatar, 15f, 1));
        assertEquals(7500, player.avatar.getSatiation());
        assertEquals(0, player.avatar.getSatiationPenalty());
        var props =
                AvatarPropNotify.parseFrom(player.last(PacketOpcodes.AvatarPropNotify).getData());
        assertEquals(7500L, props.getPropMapOrThrow(PlayerProperty.PROP_SATIATION_VAL.getId()));

        assertTrue(manager.addSatiation(player.avatar, 30f, 1));
        assertEquals(10500, player.avatar.getSatiation());
        assertEquals(3000, player.avatar.getSatiationPenalty());
        var notify =
                AvatarSatiationDataNotify.parseFrom(
                                player.last(PacketOpcodes.AvatarSatiationDataNotify).getData())
                        .getSatiationDataList(0);
        assertEquals(130.5f, notify.getPenaltyFinishTime(), 0.01f);
        assertEquals(480.5f, notify.getFinishTime(), 0.01f);
        assertFalse(manager.addSatiation(player.avatar, 30f, 1));

        manager.reduceSatiation();
        assertEquals(10500, player.avatar.getSatiation());
        assertEquals(2900, player.avatar.getSatiationPenalty());
        player.avatar.setSatiationPenalty(0);
        manager.reduceSatiation();
        props = AvatarPropNotify.parseFrom(player.last(PacketOpcodes.AvatarPropNotify).getData());
        assertEquals(10470L, props.getPropMapOrThrow(PlayerProperty.PROP_SATIATION_VAL.getId()));
    }

    @Test
    void salvageKeepsEquipmentWhenItsConfiguredReturnsCannotFit() throws Exception {
        var data = GameData.getItemDataMap();
        var previous =
                data.put(
                        REFUND_ORE,
                        GSON.fromJson(
                                """
                                {"id":991811,"itemType":"ITEM_MATERIAL","materialType":"MATERIAL_WEAPON_EXP_STONE"}
                                """,
                                ItemData.class));
        try {
            var player = new TestPlayer();
            var weapon =
                    GSON.fromJson(
                            """
                            {"id":11301,"itemType":"ITEM_WEAPON","destroyReturnMaterial":[991811],
                            "destroyReturnMaterialCount":[3]}
                            """,
                            ItemData.class);
            var selected = new GameItem(weapon);
            var protectedWeapon = new GameItem(weapon);
            protectedWeapon.setLocked(true);
            player.inventory.items.put(1L, selected);
            player.inventory.items.put(2L, protectedWeapon);
            var requests = List.of(selection(1), selection(1), selection(2));
            var system = new InventorySystem(null);
            player.inventory.refuseRefund = true;

            system.destroyMaterial(player, requests);
            var denied =
                    DestroyMaterialRsp.parseFrom(
                            player.last(PacketOpcodes.DestroyMaterialRsp).getData());
            assertEquals(Retcode.RET_ITEM_EXCEED_LIMIT_VALUE, denied.getRetcode());
            assertSame(selected, player.inventory.items.get(1L));
            assertEquals(0, player.inventory.refundedOres);

            player.inventory.refuseRefund = false;
            system.destroyMaterial(player, requests);
            var accepted =
                    DestroyMaterialRsp.parseFrom(
                            player.last(PacketOpcodes.DestroyMaterialRsp).getData());
            assertEquals(Retcode.RET_SUCC_VALUE, accepted.getRetcode());
            assertEquals(List.of(REFUND_ORE), accepted.getItemIdListList());
            assertEquals(List.of(3), accepted.getItemCountListList());
            assertEquals(3, player.inventory.refundedOres);
            assertNull(player.inventory.items.get(1L));
            assertSame(protectedWeapon, player.inventory.items.get(2L));
        } finally {
            if (previous == null) data.remove(REFUND_ORE);
            else data.put(REFUND_ORE, previous);
        }
    }

    private static MaterilaInfo selection(long guid) {
        return MaterilaInfo.newBuilder().setGuid(guid).setCount(1).build();
    }

    private static class TestPlayer extends Player {
        final TestInventory inventory = new TestInventory(this);
        final List<BasePacket> packets = new ArrayList<>();
        final Avatar avatar =
                new Avatar() {
                    @Override
                    public void save() {}
                };
        final AvatarStorage roster =
                new AvatarStorage(this) {
                    @Override
                    public Iterator<Avatar> iterator() {
                        return List.of(avatar).iterator();
                    }
                };

        TestPlayer() {
            var session =
                    new GameSession(null) {
                        @Override
                        public void send(BasePacket packet) {
                            packets.add(packet);
                        }
                    };
            session.setPlayer(this);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public AvatarStorage getAvatars() {
            return roster;
        }

        @Override
        public int getClientTime() {
            return 100500;
        }

        BasePacket last(int opcode) {
            return packets.reversed().stream()
                    .filter(packet -> packet.getOpcode() == opcode)
                    .findFirst()
                    .orElseThrow();
        }
    }

    private static class TestInventory extends Inventory {
        final Map<Long, GameItem> items = new HashMap<>();
        boolean refuseRefund;
        int refundedOres;
        int restoredResin;

        TestInventory(Player player) {
            super(player);
        }

        @Override
        public GameItem getItemByGuid(long guid) {
            return items.get(guid);
        }

        @Override
        public synchronized boolean removeItem(GameItem item, int count) {
            item.setCount(item.getCount() - count);
            if (item.getCount() == 0) items.values().remove(item);
            return true;
        }

        @Override
        public boolean addItem(int itemId, int count, ActionReason reason) {
            assertEquals(106, itemId);
            restoredResin += count;
            return true;
        }

        @Override
        public synchronized InventoryAddResult addItems(
                Collection<GameItem> items,
                ActionReason reason,
                InventoryAddPolicy policy,
                BooleanSupplier authorize,
                Runnable confirmed) {
            assertEquals(InventoryAddPolicy.ALL_OR_NOTHING, policy);
            assertEquals(ActionReason.DestroyMaterial, reason);
            if (refuseRefund) {
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
            }
            assertTrue(authorize.getAsBoolean());
            confirmed.run();
            refundedOres += items.stream().mapToInt(GameItem::getCount).sum();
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
