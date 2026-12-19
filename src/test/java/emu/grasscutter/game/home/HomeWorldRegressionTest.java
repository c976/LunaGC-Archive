package emu.grasscutter.game.home;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.CodedOutputStream;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.EnterReason;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.game.world.World;
import emu.grasscutter.game.world.data.TeleportProperties;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.proto.EnterScenePeerNotifyOuterClass.EnterScenePeerNotify;
import emu.grasscutter.net.proto.EnterTypeOuterClass.EnterType;
import emu.grasscutter.net.proto.HomeBasicInfoOuterClass.HomeBasicInfo;
import emu.grasscutter.net.proto.HostPlayerNotifyOuterClass.HostPlayerNotify;
import emu.grasscutter.net.proto.PlayerEnterSceneNotifyOuterClass.PlayerEnterSceneNotify;
import emu.grasscutter.net.proto.PlayerHomeCompInfoOuterClass.PlayerHomeCompInfo;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.packet.recv.HandlerHomeSceneInitFinishReq;
import emu.grasscutter.server.packet.send.PacketEnterScenePeerNotify;
import emu.grasscutter.server.packet.send.PacketHostPlayerNotify;
import emu.grasscutter.server.packet.send.PacketPlayerEnterSceneNotify;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class HomeWorldRegressionTest {
    @Test
    void enteringOwnHomeThroughTheSceneIdOverloadKeepsTheOwnerInSlotOne() {
        var server = TestPlayers.server();
        var owner = new RecordingPlayer(991801);
        World home = new TestHomeWorld(server, owner);
        home.addPlayer(owner, 2001);
        assertEquals(1, owner.getPeerId());
        assertEquals(2001, owner.getSceneId());
        assertSame(home, owner.getWorld());
        home.addPlayer(owner, 2001);
        assertEquals(1, home.getPlayerCount());
        assertEquals(1, owner.getPeerId());
    }

    @Test
    void guestsReserveSlotOneForTheAbsentOwnerAndDoNotRenumberOnOwnerArrival() {
        var server = TestPlayers.server();
        var owner = new RecordingPlayer(991801);
        var first = new RecordingPlayer(991802);
        var second = new RecordingPlayer(991803);
        var third = new RecordingPlayer(991804);
        var home = new TestHomeWorld(server, owner);
        home.addPlayer(first, 2001);
        home.addPlayer(second, 2001);
        assertEquals(2, first.getPeerId());
        assertEquals(3, second.getPeerId());
        home.addPlayer(owner, 2001);
        assertEquals(1, owner.getPeerId());
        assertEquals(2, first.getPeerId());
        assertEquals(3, second.getPeerId());
        home.removePlayer(first);
        home.addPlayer(third, 2001);
        assertEquals(2, third.getPeerId());
        assertEquals(3, second.getPeerId());
    }

    @Test
    void peerNotificationsUseTheHomeOwnerSlotRatherThanTheirOtherWorldPeerId() throws Exception {
        var owner = new RecordingPlayer(991801);
        owner.setPeerId(7);
        var guest = new RecordingPlayer(991802);
        var home = new TestHomeWorld(TestPlayers.server(), owner);
        home.addPlayer(guest, 2001);
        var enter = EnterScenePeerNotify.parseFrom(new PacketEnterScenePeerNotify(guest).getData());
        assertEquals(2, enter.getPeerId());
        assertEquals(1, enter.getHostPeerId());
        assertEquals(7, owner.getPeerId());
        var host = HostPlayerNotify.parseFrom(new PacketHostPlayerNotify(home).getData());
        assertEquals(1, host.getHostPeerId());
        assertEquals(owner.getUid(), host.getHostUid());
    }

    @Test
    void nativeHomeFieldsKeepTheRealmAndOwnerAndRewardListsSeparate() throws Exception {
        // Independent native 7.2 wire slots: realm=3, owner=13; unlocks=2, rewards=15.
        var bytes = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(bytes);
        wire.writeUInt32(3, 8);
        wire.writeUInt32(13, 1099);
        wire.flush();
        var basic = HomeBasicInfo.parseFrom(bytes.toByteArray());
        assertEquals(8, basic.getCurModuleId());
        assertEquals(1099, basic.getHomeOwnerUid());

        bytes.reset();
        wire = CodedOutputStream.newInstance(bytes);
        wire.writeUInt32(2, 1);
        wire.writeUInt32(2, 8);
        wire.writeUInt32(15, 9);
        wire.flush();
        var comp = PlayerHomeCompInfo.parseFrom(bytes.toByteArray());
        assertEquals(List.of(1, 8), comp.getUnlockedModuleIdListList());
        assertEquals(List.of(9), comp.getLevelupRewardGotLevelListList());
        var output = HomeBasicInfo.newBuilder().setCurModuleId(8).setHomeOwnerUid(1099).build();
        var reader = CodedInputStream.newInstance(output.toByteArray());
        var fields = new HashMap<Integer, Integer>();
        for (int tag; (tag = reader.readTag()) != 0; ) fields.put(tag >>> 3, reader.readUInt32());
        assertEquals(Map.of(3, 8, 13, 1099), fields);
    }

    @Test
    void returningFromTheHomeIncludesNativeMaskedPreviousSceneAndExitReason() throws Exception {
        var player = new RecordingPlayer(991801);
        player.setWorld(new TestHomeWorld(TestPlayers.server(), player));
        var destination = new Position(8773, 268, 7382);
        var packet =
                new PacketPlayerEnterSceneNotify(
                        player,
                        TeleportProperties.builder()
                                .sceneId(3)
                                .teleportTo(destination)
                                .enterType(EnterType.EnterType_ENTER_OTHER)
                                .enterReason(EnterReason.ExitHome)
                                .prevSceneId(2004)
                                .prevPos(new Position(12, 15, 18))
                                .build());
        var decoded = PlayerEnterSceneNotify.parseFrom(packet.getData());
        assertEquals(65, (decoded.getEnterReason() - 40350) ^ 43962);
        assertEquals(2004, (decoded.getPrevSceneId() + 0x9FDA) ^ 0x9A58);
        assertEquals(3, (decoded.getSceneId() ^ 11523) + 49379);
        assertEquals(12f, decoded.getPrevPos().getX());
        assertEquals(8773f, decoded.getPos().getX());
        assertEquals(EnterType.EnterType_ENTER_OTHER, decoded.getType());
        assertEquals(0, (decoded.getWorldType() ^ 0xFDD5) - 0x7546);
        assertEquals(0, (decoded.getDungeonId() + 17829) ^ 27544);
        assertEquals(0, (decoded.getTemplateLoadingId() ^ 0x8AD) + 0xDE2);
        assertEquals(player.getUid(), (decoded.getCreatePlayerUid() ^ 0x95F4) + 0xC657);
        var reader = CodedInputStream.newInstance(packet.getData());
        boolean previousSceneAtNativeTag = false;
        for (int tag; (tag = reader.readTag()) != 0; ) {
            if (tag == 40) {
                previousSceneAtNativeTag = true;
                assertEquals(2004, (reader.readUInt32() + 0x9FDA) ^ 0x9A58);
            } else reader.skipField(tag);
        }
        assertTrue(previousSceneAtNativeTag);
    }

    @Test
    void homeInitializationRequestIsRegisteredAtItsNativeOpcode() {
        assertEquals(
                28172, HandlerHomeSceneInitFinishReq.class.getAnnotation(Opcodes.class).value());
    }

    @Test
    void homeEntryCarriesItsReasonAndEncodesLogicalZeroSceneFields() throws Exception {
        var player = new RecordingPlayer(991801);
        player.setWorld(new TestHomeWorld(TestPlayers.server(), player));
        var packet =
                new PacketPlayerEnterSceneNotify(
                        player,
                        player.getUid(),
                        TeleportProperties.builder()
                                .sceneId(2002)
                                .teleportTo(new Position(1, 2, 3))
                                .enterReason(EnterReason.EnterHome)
                                .build(),
                        false);
        var decoded = PlayerEnterSceneNotify.parseFrom(packet.getData());
        assertEquals(64, (decoded.getEnterReason() - 40350) ^ 43962);
        assertEquals(0, (decoded.getWorldType() ^ 0xFDD5) - 0x7546);
        assertEquals(0, (decoded.getDungeonId() + 17829) ^ 27544);
        assertEquals(0, (decoded.getTemplateLoadingId() ^ 0x8AD) + 0xDE2);
        assertEquals(player.getUid(), (decoded.getCreatePlayerUid() ^ 0x95F4) + 0xC657);
    }

    @Test
    void eachPlayerHasAnIndependentHomeReturnPosition() {
        var first = new RecordingPlayer(991801);
        var second = new RecordingPlayer(991802);
        assertNotSame(Position.ZERO, first.getPrevPosForHome());
        assertNotSame(first.getPrevPosForHome(), second.getPrevPosForHome());
        first.getPrevPosForHome().set(10, 20, 30);
        assertEquals(0f, second.getPrevPosForHome().getX());
    }

    private static final class RecordingPlayer extends Player {
        final GameHome testHome;
        final TeamManager team = new TeamManager(this);

        RecordingPlayer(int uid) {
            setUid(uid);
            testHome = GameHome.create(uid);
        }

        @Override
        public TeamManager getTeamManager() {
            return team;
        }

        @Override
        public GameHome getHome() {
            return testHome;
        }

        @Override
        public void sendPacket(BasePacket packet) {}
    }

    private static final class TestHomeWorld extends HomeWorld {
        private final Map<Integer, HomeScene> testScenes = new HashMap<>();

        TestHomeWorld(GameServer server, Player owner) {
            super(server, owner);
        }

        @Override
        public void refreshModuleManager() {}

        @Override
        public HomeScene getSceneById(int id) {
            return testScenes.computeIfAbsent(
                    id,
                    scene ->
                            new HomeScene(
                                    this, TestWorld.sceneData(scene, SceneType.SCENE_HOME_WORLD)) {
                                @Override
                                public void addPlayer(Player player) {
                                    getPlayers().add(player);
                                    player.setSceneId(getId());
                                    player.setScene(this);
                                }

                                @Override
                                public void removePlayer(Player player) {
                                    getPlayers().remove(player);
                                    player.setScene(null);
                                }
                            });
        }

        @Override
        protected void updatePlayerInfos(Player player) {}

        @Override
        public void broadcastPacket(BasePacket packet) {}
    }
}
