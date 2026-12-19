package emu.grasscutter.game.home;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.FurnitureMakeConfigData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddPolicy;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeFurnitureMakeReqOuterClass.TakeFurnitureMakeReq;
import emu.grasscutter.net.proto.TakeFurnitureMakeRspOuterClass.TakeFurnitureMakeRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerTakeFurnitureMakeReq;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class FurnitureMakeTakeTest {
    private static final int MAKE = 991664;
    private static final int FURNITURE = 991665;
    private static final int TRUST_EXP = 121;
    private static final int VIAL = 107013;
    private static final int INDEX = 1;
    private final List<BasePacket> packets = new ArrayList<>();
    private FurnitureMakeConfigData previousMake;
    private ItemData previousFurniture;
    private ItemData previousExp;
    private RecordingPlayer player;
    private GameSession session;
    private FurnitureMakeSlotItem slot;

    @BeforeEach
    void setup() {
        var gson = new Gson();
        var make =
                gson.fromJson(
                        "{configID:%d,furnitureItemID:%d,count:2,exp:30}"
                                .formatted(MAKE, FURNITURE),
                        FurnitureMakeConfigData.class);
        previousMake = GameData.getFurnitureMakeConfigDataMap().put(MAKE, make);
        previousFurniture =
                GameData.getItemDataMap()
                        .put(
                                FURNITURE,
                                gson.fromJson(
                                        "{id:%d,itemType:'ITEM_FURNITURE',stackLimit:99}"
                                                .formatted(FURNITURE),
                                        ItemData.class));
        previousExp =
                GameData.getItemDataMap()
                        .put(
                                TRUST_EXP,
                                gson.fromJson("{id:121,itemType:'ITEM_VIRTUAL'}", ItemData.class));

        player = new RecordingPlayer();
        slot = FurnitureMakeSlotItem.of().index(INDEX).makeId(MAKE).durTime(60).build();
        player.home.getFurnitureMakeSlotItemList().add(slot);
        session =
                new GameSession(null) {
                    @Override
                    public void send(BasePacket packet) {
                        packets.add(packet);
                    }
                };
        session.setPlayer(player);
    }

    @AfterEach
    void restore() {
        if (previousMake == null) GameData.getFurnitureMakeConfigDataMap().remove(MAKE);
        else GameData.getFurnitureMakeConfigDataMap().put(MAKE, previousMake);
        restoreItem(FURNITURE, previousFurniture);
        restoreItem(TRUST_EXP, previousExp);
    }

    private static void restoreItem(int id, ItemData previous) {
        if (previous == null) GameData.getItemDataMap().remove(id);
        else GameData.getItemDataMap().put(id, previous);
    }

    @Test
    void fullInventoryPreservesTheSlotVialAndTrustExpUntilRetry() throws Exception {
        player.inventory.blocked = true;
        player.inventory.vials = 1;

        assertEquals(Retcode.RET_FURNITURE_MAKE_ADD_FURNITURE_FAIL_VALUE, take().getRetcode());
        assertEquals(List.of(slot), player.home.getFurnitureMakeSlotItemList());
        assertEquals(1, player.inventory.vials);
        assertTrue(player.inventory.received.isEmpty());
        assertEquals(0, player.home.saves);

        player.inventory.blocked = false;
        var reply = take();
        assertEquals(0, reply.getRetcode());
        assertEquals(MAKE, reply.getMakeId());
        assertTrue(player.home.getFurnitureMakeSlotItemList().isEmpty());
        assertEquals(0, player.inventory.vials);
        assertEquals(Map.of(FURNITURE, 2, TRUST_EXP, 30), player.inventory.received);
        assertEquals(1, player.home.saves);

        assertEquals(Retcode.RET_FURNITURE_MAKE_NO_MAKE_DATA_VALUE, take().getRetcode());
        assertEquals(Map.of(FURNITURE, 2, TRUST_EXP, 30), player.inventory.received);
        assertEquals(1, player.home.saves);
    }

    @Test
    void missingVialLeavesTheFurnitureAndTrustExpUnclaimed() throws Exception {
        assertEquals(Retcode.RET_FURNITURE_MAKE_UNFINISH_VALUE, take().getRetcode());
        assertEquals(List.of(slot), player.home.getFurnitureMakeSlotItemList());
        assertTrue(player.inventory.received.isEmpty());
        assertEquals(0, player.home.saves);
    }

    private TakeFurnitureMakeRsp take() throws Exception {
        packets.clear();
        new HandlerTakeFurnitureMakeReq()
                .handle(
                        session,
                        new byte[0],
                        TakeFurnitureMakeReq.newBuilder()
                                .setIndex(INDEX)
                                .setMakeId(MAKE)
                                .setIsFastFinish(true)
                                .build()
                                .toByteArray());
        return TakeFurnitureMakeRsp.parseFrom(
                packets.stream()
                        .filter(packet -> packet.getOpcode() == PacketOpcodes.TakeFurnitureMakeRsp)
                        .findFirst()
                        .orElseThrow()
                        .getData());
    }

    private static final class RecordingPlayer extends Player {
        private final RecordingHome home = new RecordingHome();
        private final RecordingInventory inventory = new RecordingInventory(this);

        @Override
        public GameHome getHome() {
            return home;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class RecordingHome extends GameHome {
        private int saves;

        private RecordingHome() {
            super(
                    null,
                    0,
                    null,
                    1,
                    0,
                    0,
                    0,
                    0,
                    0,
                    new ArrayList<>(),
                    null,
                    null,
                    null,
                    0,
                    null,
                    null);
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class RecordingInventory extends Inventory {
        private final Map<Integer, Integer> received = new HashMap<>();
        private boolean blocked;
        private int vials;

        private RecordingInventory(Player player) {
            super(player);
        }

        @Override
        public synchronized boolean payItem(int id, int count) {
            assertEquals(VIAL, id);
            assertEquals(1, count);
            if (vials < count) return false;
            vials -= count;
            return true;
        }

        @Override
        public synchronized InventoryAddResult addItems(
                Collection<GameItem> rewards,
                ActionReason reason,
                InventoryAddPolicy policy,
                BooleanSupplier authorize,
                Runnable confirmed) {
            assertEquals(ActionReason.FurnitureMakeTake, reason);
            assertEquals(InventoryAddPolicy.ALL_OR_NOTHING, policy);
            if (blocked)
                return InventoryAddResult.rejected(
                        rewards, InventoryAddResult.Status.CAPACITY_FULL);
            if (!authorize.getAsBoolean()) {
                return InventoryAddResult.rejected(
                        rewards, InventoryAddResult.Status.AUTHORIZATION_FAILED);
            }
            confirmed.run();
            return new InventoryAddResult(
                    rewards.stream()
                            .map(item -> {
                                received.merge(item.getItemId(), item.getCount(), Integer::sum);
                                return new InventoryAddResult.Entry(
                                        item.getItemId(),
                                        item.getCount(),
                                        item.getCount(),
                                        InventoryAddResult.Status.ADDED);
                            })
                            .toList());
        }
    }
}
