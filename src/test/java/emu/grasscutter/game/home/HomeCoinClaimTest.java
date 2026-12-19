package emu.grasscutter.game.home;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.HomeResourceNotifyOuterClass.HomeResourceNotify;
import emu.grasscutter.net.proto.HomeResourceTakeHomeCoinRspOuterClass.HomeResourceTakeHomeCoinRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerHomeResourceTakeHomeCoinReq;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class HomeCoinClaimTest {
    private static final int HOME_COIN = 204;
    private static final int AMOUNT = 40;
    private final List<BasePacket> packets = new ArrayList<>();
    private ItemData previous;
    private ItemData currency;
    private RecordingPlayer player;
    private GameSession session;

    @BeforeEach
    void setUp() {
        currency = new Gson().fromJson("{id:204,itemType:'ITEM_VIRTUAL'}", ItemData.class);
        previous = GameData.getItemDataMap().put(HOME_COIN, currency);
        player = new RecordingPlayer();
        session =
                new GameSession(null) {
                    @Override
                    public void send(BasePacket packet) {
                        packets.add(packet);
                    }
                };
        session.setPlayer(player);
        player.home.setStoredCoin(AMOUNT);
    }

    @AfterEach
    void restore() {
        if (previous == null) GameData.getItemDataMap().remove(HOME_COIN);
        else GameData.getItemDataMap().put(HOME_COIN, previous);
    }

    @Test
    void aFullWalletKeepsStoredCurrencyUntilItCanBeCredited() throws Exception {
        player.setHomeCoin(Integer.MAX_VALUE - AMOUNT + 1);
        var refusal = claim();
        assertEquals(Retcode.RET_HOME_COIN_EXCEED_LIMIT_VALUE, refusal.getRetcode());
        assertEquals(AMOUNT, refusal.getHomeCoin().getStoreValue());
        assertEquals(
                AMOUNT,
                HomeResourceNotify.parseFrom(packet(PacketOpcodes.HomeResourceNotify).getData())
                        .getHomeCoin()
                        .getStoreValue());
        assertEquals(Integer.MAX_VALUE - AMOUNT + 1, player.getHomeCoin());
        assertEquals(0, player.home.saves);

        player.setHomeCoin(Integer.MAX_VALUE - AMOUNT);
        var accepted = claim();
        assertEquals(Retcode.RET_SUCC_VALUE, accepted.getRetcode());
        assertEquals(0, accepted.getHomeCoin().getStoreValue());
        assertEquals(Integer.MAX_VALUE, player.getHomeCoin());
        assertEquals(Integer.MAX_VALUE, player.lastSavedBalance);
        assertEquals(1, player.home.saves);

        assertEquals(Retcode.RET_SUCC_VALUE, claim().getRetcode());
        assertEquals(Integer.MAX_VALUE, player.getHomeCoin());
        assertEquals(1, player.home.saves);
    }

    @Test
    void aMissingCurrencyDefinitionLeavesTheStoredBalanceClaimable() throws Exception {
        GameData.getItemDataMap().remove(HOME_COIN);
        var refusal = claim();
        assertEquals(Retcode.RET_FAIL_VALUE, refusal.getRetcode());
        assertEquals(AMOUNT, refusal.getHomeCoin().getStoreValue());
        assertEquals(0, player.getHomeCoin());
        assertEquals(0, player.home.saves);

        GameData.getItemDataMap().put(HOME_COIN, currency);
        assertEquals(Retcode.RET_SUCC_VALUE, claim().getRetcode());
        assertEquals(AMOUNT, player.getHomeCoin());
        assertEquals(0, player.home.getStoredCoin());
        assertEquals(1, player.home.saves);
    }

    private HomeResourceTakeHomeCoinRsp claim() throws Exception {
        packets.clear();
        new HandlerHomeResourceTakeHomeCoinReq().handle(session, new byte[0], new byte[0]);
        return HomeResourceTakeHomeCoinRsp.parseFrom(
                packet(PacketOpcodes.HomeResourceTakeHomeCoinRsp).getData());
    }

    private BasePacket packet(int opcode) {
        return packets.stream()
                .filter(packet -> packet.getOpcode() == opcode)
                .findFirst()
                .orElseThrow();
    }

    private static final class RecordingPlayer extends Player {
        private final RecordingHome home = new RecordingHome();
        private int lastSavedBalance;

        @Override
        public GameHome getHome() {
            return home;
        }

        @Override
        public void save() {
            lastSavedBalance = getHomeCoin();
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
}
