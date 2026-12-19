package emu.grasscutter.game.player;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.AllWidgetDataNotifyOuterClass.AllWidgetDataNotify;
import emu.grasscutter.net.proto.CardProductRewardNotifyOuterClass.CardProductRewardNotify;
import emu.grasscutter.net.proto.LunchBoxDataOuterClass.LunchBoxData;
import emu.grasscutter.net.proto.ResinChangeNotifyOuterClass.ResinChangeNotify;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SetUpLunchBoxWidgetReqOuterClass.SetUpLunchBoxWidgetReq;
import emu.grasscutter.net.proto.SetUpLunchBoxWidgetRspOuterClass.SetUpLunchBoxWidgetRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerSetUpLunchBoxWidgetReq;
import emu.grasscutter.server.packet.send.PacketAllWidgetDataNotify;
import emu.grasscutter.utils.Utils;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class PersistentBenefitsTest {
    private static final int FOOD = 986901;

    @Test
    void moonCardPayoutRetriesUntilDeliveredAndNeverExtendsTheTerm() throws Exception {
        var player = new TestPlayer();
        LocalDate start = LocalDate.of(2026, 10, 1);
        player.setMoonCard(true);
        player.setMoonCardStartTime(onDate(start));
        player.setMoonCardDuration(30);
        player.bag.accept = false;
        var nextDay = onDate(start.plusDays(1));

        player.getTodayMoonCard(nextDay);
        assertTrue(player.getMoonCardGetTimes().isEmpty());
        assertEquals(0, player.saves);
        player.bag.accept = true;
        player.getTodayMoonCard(nextDay);
        player.getTodayMoonCard(nextDay);
        assertEquals(90, player.bag.primogems);
        assertEquals(
                29,
                CardProductRewardNotify.parseFrom(player.packets.getFirst().getData())
                        .getRemainDays());
        assertEquals(30, player.getMoonCardDuration());
        assertEquals(1, player.saves);

        player.getTodayMoonCard(onDate(start.plusDays(30)));
        assertFalse(player.inMoonCard());
        assertEquals(90, player.bag.primogems);
    }

    @Test
    void moonCardRenewalUsesRemainingDaysAndHonorsThePurchaseGrant() {
        var player = new TestPlayer();
        player.setMoonCard(true);
        player.setMoonCardDuration(180);
        player.setMoonCardStartTime(onDate(LocalDate.now().minusDays(151)));
        player.bag.accept = false;

        assertFalse(player.rechargeMoonCard());
        assertEquals(180, player.getMoonCardDuration());
        player.bag.accept = true;
        assertTrue(player.rechargeMoonCard());
        assertEquals(210, player.getMoonCardDuration());
        assertEquals(300, player.bag.crystals);
        assertEquals(90, player.bag.primogems);
    }

    @Test
    void freeResinModeDeclinesExchangeWithoutPayingPrimogems() {
        var options = GAME_OPTIONS.resinOptions;
        boolean oldEnabled = options.resinUsage;
        options.resinUsage = false;
        try {
            var player = new TestPlayer();
            var result = player.getResinManager().buy();
            assertEquals(Retcode.RET_RESIN_OPENSTATE_OFF_VALUE, result);
            assertEquals(0, player.bag.payments);
            assertEquals(0, player.getResinBuyCount());
            assertTrue(player.packets.isEmpty());
        } finally {
            options.resinUsage = oldEnabled;
        }
    }

    @Test
    void staleResinTimerClearsWithoutDiscardingTheOverCapBalance() throws Exception {
        var options = GAME_OPTIONS.resinOptions;
        boolean oldEnabled = options.resinUsage;
        int oldCap = options.cap;
        options.resinUsage = true;
        options.cap = 200;
        try {
            var player = new TestPlayer();
            player.setProperty(PlayerProperty.PROP_PLAYER_RESIN, 245, false);
            player.setNextResinRefresh(Utils.getCurrentSeconds() - 60);
            player.getResinManager().rechargeResin();

            assertEquals(245, player.getProperty(PlayerProperty.PROP_PLAYER_RESIN));
            assertEquals(0, player.getNextResinRefresh());
            var notification = ResinChangeNotify.parseFrom(player.packets.getLast().getData());
            assertEquals(245, notification.getCurValue());
            assertEquals(0, notification.getNextAddTimestamp());
        } finally {
            options.resinUsage = oldEnabled;
            options.cap = oldCap;
        }
    }

    @Test
    void lunchBoxSavesFoodSelectionsAndReportsThemOnLogin() throws Exception {
        var items = GameData.getItemDataMap();
        var foodDefinition =
                new Gson()
                        .fromJson(
                                """
                                {"id":986901,"itemType":"ITEM_MATERIAL","materialType":"MATERIAL_FOOD"}
                                """,
                                ItemData.class);
        var previous = items.put(FOOD, foodDefinition);
        try {
            var player = new TestPlayer();
            var session =
                    new GameSession(null) {
                        @Override
                        public void send(BasePacket packet) {
                            player.packets.add(packet);
                        }
                    };
            session.setPlayer(player);
            var chosen = LunchBoxData.newBuilder().putSlotMaterialMap(1, FOOD).build();
            sendLunchBox(session, chosen);
            var configured = SetUpLunchBoxWidgetRsp.parseFrom(player.packets.getLast().getData());
            assertEquals(Retcode.RET_SUCC_VALUE, configured.getRetcode());
            assertEquals(chosen, configured.getLunchBoxData());
            assertEquals(Map.of(1, FOOD), player.getLunchBoxSlots());
            assertEquals(1, player.saves);

            sendLunchBox(session, LunchBoxData.newBuilder().putSlotMaterialMap(1, 986999).build());
            var denied = SetUpLunchBoxWidgetRsp.parseFrom(player.packets.getLast().getData());
            assertEquals(Retcode.RET_ITEM_NOT_USABLE_VALUE, denied.getRetcode());
            assertEquals(1, player.saves);
            var login =
                    AllWidgetDataNotify.parseFrom(new PacketAllWidgetDataNotify(player).getData());
            assertEquals(chosen, login.getLunchBoxData());

            sendLunchBox(session, LunchBoxData.getDefaultInstance());
            assertEquals(Map.of(), player.getLunchBoxSlots());
            assertEquals(2, player.saves);
        } finally {
            if (previous == null) items.remove(FOOD);
            else items.put(FOOD, previous);
        }
    }

    private static void sendLunchBox(GameSession session, LunchBoxData data) throws Exception {
        byte[] request =
                SetUpLunchBoxWidgetReq.newBuilder().setLunchBoxData(data).build().toByteArray();
        new HandlerSetUpLunchBoxWidgetReq().handle(session, null, request);
    }

    private static Date onDate(LocalDate date) {
        return Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private static class TestPlayer extends Player {
        final TestInventory bag = new TestInventory(this);
        final List<BasePacket> packets = new ArrayList<>();
        int saves;

        @Override
        public Inventory getInventory() {
            return bag;
        }

        @Override
        public void save() {
            saves++;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }
    }

    private static class TestInventory extends Inventory {
        boolean accept;
        int primogems;
        int crystals;
        int payments;

        TestInventory(Player player) {
            super(player);
        }

        @Override
        public boolean addItem(int itemId, int count, ActionReason reason) {
            if (!accept) return false;
            if (itemId == 201) primogems += count;
            if (itemId == 203) crystals += count;
            return true;
        }

        @Override
        public boolean payItem(int itemId, int count) {
            payments++;
            return true;
        }
    }
}
