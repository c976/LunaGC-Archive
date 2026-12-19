package emu.grasscutter.game.home;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.HomeUpdateArrangementInfoReqOuterClass.HomeUpdateArrangementInfoReq;
import emu.grasscutter.net.proto.HomeUpdateArrangementInfoRspOuterClass.HomeUpdateArrangementInfoRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerHomeUpdateArrangementInfoReq;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;

final class HomeArrangementSaveHandlerTest {
    @Test
    void acceptedSaveIsPersistedEvenWhenCompanionRefreshFails() throws Exception {
        var owner = new RecordingPlayer(991810);
        var world = new BareHomeWorld(TestPlayers.server(), owner);
        owner.setWorld(world);
        owner.setCurHomeWorld(world);
        owner.setSceneId(2008);
        owner.home.getSceneMap().put(2008, HomeArrangementPersistenceTest.emptyScene(2008));
        // This minimal world has no module manager. Its optional refresh throws after saving.
        handle(owner);
        assertEquals(1, owner.home.saves);
        assertNotNull(owner.home.getSceneMap().get(2008).getTeleportPointPos(200801000));
        assertEquals(0, response(owner).getRetcode());
    }

    @Test
    void delayedSaveAfterExitCannotCreateAnOverworldHomeLayout() throws Exception {
        var owner = new RecordingPlayer(991811);
        owner.setSceneId(3);
        handle(owner);
        assertEquals(Retcode.RET_HOME_PLAYER_NOT_IN_HOME_WORLD_VALUE, response(owner).getRetcode());
        assertEquals(0, owner.home.saves);
        assertTrue(owner.home.getSceneMap().isEmpty());
    }

    @Test
    void guestCannotSaveTheOwnersLayout() throws Exception {
        var owner = new RecordingPlayer(991812);
        var guest = new RecordingPlayer(991813);
        var world = new BareHomeWorld(TestPlayers.server(), owner);
        guest.setWorld(world);
        guest.setCurHomeWorld(world);
        guest.setSceneId(2008);
        handle(guest);
        assertEquals(
                Retcode.RET_HOME_PLAYER_NOT_IN_SELF_HOME_WORLD_VALUE, response(guest).getRetcode());
        assertEquals(0, owner.home.saves);
        assertEquals(0, guest.home.saves);
    }

    @Test
    void saveForAnotherRealmDoesNotOverwriteTheCurrentLayout() throws Exception {
        var owner = new RecordingPlayer(991814);
        var world = new BareHomeWorld(TestPlayers.server(), owner);
        owner.setWorld(world);
        owner.setCurHomeWorld(world);
        owner.setSceneId(2002);
        handle(owner);
        assertEquals(Retcode.RET_SVR_ERROR_VALUE, response(owner).getRetcode());
        assertTrue(owner.home.getSceneMap().isEmpty());
        assertEquals(0, owner.home.saves);
    }

    private static void handle(RecordingPlayer player) throws Exception {
        new HandlerHomeUpdateArrangementInfoReq()
                .handle(
                        player.session,
                        new byte[0],
                        HomeUpdateArrangementInfoReq.newBuilder()
                                .setSceneArrangementInfo(
                                        HomeArrangementPersistenceTest.nativeArrangement())
                                .build()
                                .toByteArray());
    }

    private static HomeUpdateArrangementInfoRsp response(RecordingPlayer player) throws Exception {
        return HomeUpdateArrangementInfoRsp.parseFrom(player.session.packets.getLast().getData());
    }

    private static final class RecordingPlayer extends Player {
        final SavedHome home = new SavedHome();
        final RecordingSession session = new RecordingSession(this);

        RecordingPlayer(int uid) {
            setUid(uid);
        }

        @Override
        public GameHome getHome() {
            return home;
        }

        @Override
        public GameSession getSession() {
            return session;
        }
    }

    private static final class SavedHome extends GameHome {
        int saves;

        SavedHome() {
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
                    new ConcurrentHashMap<>(),
                    new ConcurrentHashMap<>(),
                    new HashSet<>(),
                    0,
                    new HashMap<>(),
                    new HashSet<>());
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class RecordingSession extends GameSession {
        final Player player;
        final List<BasePacket> packets = new ArrayList<>();

        RecordingSession(Player player) {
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
    }

    private static final class BareHomeWorld extends HomeWorld {
        BareHomeWorld(GameServer server, Player owner) {
            super(server, owner);
        }

        @Override
        public void refreshModuleManager() {}
    }
}
