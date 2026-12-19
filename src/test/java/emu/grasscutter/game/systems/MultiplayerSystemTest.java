package emu.grasscutter.game.systems;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static emu.grasscutter.game.systems.TestPlayers.server;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.CoopRequest;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers.TestPlayer;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.proto.PlayerApplyEnterMpResultNotifyOuterClass.PlayerApplyEnterMpResultNotify;
import emu.grasscutter.net.proto.PlayerApplyEnterMpResultReqOuterClass.PlayerApplyEnterMpResultReq;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameServerPacketHandler;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
public final class MultiplayerSystemTest {
    private GameServer server;
    private MultiplayerSystem system;
    private TestPlayer host, guest, outsider;
    private World party;
    private int oldCapacity;

    @BeforeEach
    void setup() {
        oldCapacity = GAME_OPTIONS.avatarLimits.multiplayerTeam;
        server = server();
        system = server.getMultiplayerSystem();
        host = new TestPlayer(server, 100);
        guest = new TestPlayer(server, 101);
        outsider = new TestPlayer(server, 200);
        party = world(true, host, guest);
        world(false, outsider);
    }

    @AfterEach
    void restore() {
        GAME_OPTIONS.avatarLimits.multiplayerTeam = oldCapacity;
    }

    @Test
    void onlyTheHostKicksAndOnlyFromTheirOwnWorld() {
        var otherHost = new TestPlayer(server, 300);
        var otherWorld = world(true, otherHost, new TestPlayer(server, 301));

        assertFalse(system.kickPlayer(host, otherHost.getUid()));
        assertFalse(system.kickPlayer(host, outsider.getUid()));
        assertFalse(system.kickPlayer(guest, host.getUid()));
        assertSame(otherWorld, otherHost.getWorld());
        assertSame(party, host.getWorld());
        assertEquals(2, otherWorld.getPlayerCount());
    }

    @Test
    void hostKicksOwnGuest() throws Exception {
        var field = MultiplayerSystem.class.getDeclaredField("guestHostUids");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        var guestHostUids = (Map<Integer, Integer>) field.get(system);
        guestHostUids.put(guest.getUid(), host.getUid());
        int sceneId = guest.getSceneId();
        var sceneData = JsonUtils.decode("{\"id\": " + sceneId + "}", SceneData.class);
        GameData.getSceneDataMap().put(sceneId, sceneData);
        guest.setScene(new Scene(party, sceneData));

        try {
            assertTrue(system.kickPlayer(host, guest.getUid()));
        } finally {
            GameData.getSceneDataMap().remove(sceneId);
        }

        assertTrue(guestHostUids.isEmpty());
        assertNotSame(party, guest.getWorld());
    }

    @Test
    void applicationsToSelfOwnWorldOrFullWorldAreRefused() {
        system.applyEnterMp(outsider, outsider.getUid());
        assertTrue(outsider.getCoopRequests().isEmpty());

        system.applyEnterMp(guest, host.getUid());
        assertTrue(host.getCoopRequests().isEmpty());

        GAME_OPTIONS.avatarLimits.multiplayerTeam = 2;
        system.applyEnterMp(outsider, host.getUid());
        assertTrue(host.getCoopRequests().isEmpty());
        assertEquals(2, outsider.sent.size());
    }

    @Test
    void applicationToAGuestIsRefusedUpFront() {
        system.applyEnterMp(outsider, guest.getUid());

        assertTrue(guest.getCoopRequests().isEmpty());
        assertEquals(1, outsider.sent.size());
    }

    @Test
    void refusedReplyConsumesTheRequest() {
        GAME_OPTIONS.avatarLimits.multiplayerTeam = 2;
        host.getCoopRequests().put(outsider.getUid(), new CoopRequest(outsider));

        system.applyEnterMpReply(host, outsider.getUid(), true);

        assertTrue(host.getCoopRequests().isEmpty());
        assertFalse(outsider.getWorld().isMultiplayer());
        assertEquals(1, outsider.sent.size());
        assertEquals(2, party.getPlayerCount());
    }

    @Test
    void hostCannotAdmitARequestFromAPreviousConnection() {
        host.getCoopRequests().put(outsider.getUid(), new CoopRequest(outsider));
        var reconnected = new TestPlayer(server, outsider.getUid());
        var reconnectedWorld = world(false, reconnected);
        outsider.setWorld(null);

        assertDoesNotThrow(() -> system.applyEnterMpReply(host, outsider.getUid(), true));
        assertTrue(host.getCoopRequests().isEmpty());
        assertEquals(2, party.getPlayerCount());
        assertSame(reconnectedWorld, reconnected.getWorld());
        assertTrue(reconnected.sent.isEmpty());
        assertTrue(outsider.sent.isEmpty());
    }

    @Test
    void loadedGuestCanLeaveWhileAnotherMemberIsLoading() {
        host.setSceneLoadState(SceneLoadState.LOADING);
        int sceneId = guest.getSceneId();
        var sceneData =
                JsonUtils.decode(
                        "{\"id\":%d,\"type\":\"SCENE_WORLD\"}".formatted(sceneId), SceneData.class);
        var previous = GameData.getSceneDataMap().put(sceneId, sceneData);
        var scene = new Scene(party, sceneData);
        party.registerScene(scene);
        scene.getPlayers().addAll(List.of(host, guest));
        host.setScene(scene);
        guest.setScene(scene);

        try {
            assertTrue(system.leaveCoop(guest));
            assertSame(party, host.getWorld());
            assertTrue(party.getPlayers().contains(host));
            assertFalse(party.getPlayers().contains(guest));
            assertFalse(guest.getWorld().isMultiplayer());
        } finally {
            if (previous == null) GameData.getSceneDataMap().remove(sceneId);
            else GameData.getSceneDataMap().put(sceneId, previous);
        }
    }

    @Test
    void crossSceneJoinDetachesTheApplicantFromTheirOriginalScene() {
        int originId = 9931;
        int destinationId = 9932;
        var originData = TestWorld.sceneData(originId, SceneType.SCENE_WORLD);
        var destinationData = TestWorld.sceneData(destinationId, SceneType.SCENE_WORLD);
        var previousOrigin = GameData.getSceneDataMap().put(originId, originData);
        var previousDestination = GameData.getSceneDataMap().put(destinationId, destinationData);
        try {
            var originalWorld = outsider.getWorld();
            var originalScene = new Scene(originalWorld, originData);
            var destination = new Scene(party, destinationData);
            originalWorld.registerScene(originalScene);
            party.registerScene(destination);
            originalScene.getPlayers().add(outsider);
            outsider.setScene(originalScene);
            outsider.setSceneId(originId);
            destination.getPlayers().add(host);
            host.setScene(destination);
            host.setSceneId(destinationId);
            host.getCoopRequests().put(outsider.getUid(), new CoopRequest(outsider));

            system.applyEnterMpReply(host, outsider.getUid(), true);

            assertFalse(originalScene.getPlayers().contains(outsider));
            assertTrue(destination.getPlayers().contains(outsider));
            assertSame(destination, outsider.getScene());
        } finally {
            if (previousOrigin == null) GameData.getSceneDataMap().remove(originId);
            else GameData.getSceneDataMap().put(originId, previousOrigin);
            if (previousDestination == null) GameData.getSceneDataMap().remove(destinationId);
            else GameData.getSceneDataMap().put(destinationId, previousDestination);
        }
    }

    @Test
    void nativeHostDeclineRoutesToTheApplicantsResultNotify() throws Exception {
        host.getCoopRequests().put(outsider.getUid(), new CoopRequest(outsider));
        var session =
                new GameSession(server) {
                    @Override
                    public TestPlayer getPlayer() {
                        return host;
                    }
                };
        session.setState(GameSession.SessionState.ACTIVE);
        var router = new GameServerPacketHandler(PacketHandler.class);
        var decline = HexFormat.of().parseHex("50c801");
        var accept = PlayerApplyEnterMpResultReq.parseFrom(HexFormat.of().parseHex("50c8017001"));
        assertEquals(outsider.getUid(), accept.getApplyUid());
        assertTrue(accept.getIsAgreed());

        router.handle(session, 4544, new byte[0], decline);

        assertTrue(host.getCoopRequests().isEmpty());
        assertEquals(1, outsider.sent.size());
        var packet = outsider.sent.getFirst();
        assertEquals(806, packet.getOpcode());
        var result = PlayerApplyEnterMpResultNotify.parseFrom(packet.getData());
        assertEquals(host.getUid(), result.getTargetUid());
        assertFalse(result.getIsAgreed());
        assertFalse(outsider.getWorld().isMultiplayer());
    }

    @Test
    void guestCannotAcceptRequestsIntoTheHostsWorld() {
        guest.getCoopRequests().put(outsider.getUid(), new CoopRequest(outsider));

        system.applyEnterMpReply(guest, outsider.getUid(), true);

        assertTrue(guest.getCoopRequests().isEmpty());
        assertFalse(outsider.getWorld().isMultiplayer());
        assertEquals(2, party.getPlayerCount());
    }

    private static World world(boolean multiplayer, TestPlayer host, TestPlayer... guests) {
        var world = new World(host, multiplayer);
        var members = new ArrayList<TestPlayer>(List.of(guests));
        members.add(0, host);
        for (var member : members) {
            world.getPlayers().add(member);
            member.setWorld(world);
        }
        return world;
    }
}
