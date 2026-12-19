package emu.grasscutter.game.beyond;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonParser;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.ResourceLoader;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.binout.config.ConfigGlobalCombat;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.scene.BeyondHallData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BeyondEnterDefaultHallReqOuterClass.BeyondEnterDefaultHallReq;
import emu.grasscutter.net.proto.BeyondEnterRandomPublicHallRspOuterClass.BeyondEnterRandomPublicHallRsp;
import emu.grasscutter.net.proto.BeyondLeaveHallRspOuterClass.BeyondLeaveHallRsp;
import emu.grasscutter.net.proto.EnterTypeOuterClass.EnterType;
import emu.grasscutter.net.proto.GJKNOMIPCDNOuterClass.GJKNOMIPCDN;
import emu.grasscutter.net.proto.KMJMKPNLACPOuterClass.KMJMKPNLACP;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerBeyondEnterDefaultHallReq;
import emu.grasscutter.server.packet.recv.HandlerBeyondLeaveHallReq;
import emu.grasscutter.server.packet.send.PacketBeyondHallSceneInfoNotify;
import emu.grasscutter.server.packet.send.PacketBeyondHallTemplatesNotify;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.utils.JsonUtils;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class BeyondHallSystemTest {
    private Map<Integer, BeyondHallData> halls;
    private Map<Integer, SceneData> scenes;
    private Map<Integer, ScenePointEntry> points;
    private ConfigGlobalCombat combat;
    private Player player;
    private TestWorld world;

    @BeforeEach
    void setup() {
        halls = new HashMap<>(GameData.getBeyondHallDataMap());
        scenes = new HashMap<>(GameData.getSceneDataMap());
        points = new HashMap<>(GameData.getScenePointEntryMap());
        combat = GameData.getConfigGlobalCombat();
        GameData.getBeyondHallDataMap().clear();
        GameData.getSceneDataMap().clear();
        GameData.getScenePointEntryMap().clear();
        addHall(1, 2401, "BEYOND_HALL_PRIVATE");
        addHall(1011, 2811, "BEYOND_HALL_PUBLIC");
        addPoint(2811, 1, "{unlocked:true,tranPos:{x:456,y:537,z:652},tranRot:{y:150}}");
        player =
                new Player() {
                    @Override
                    public void save() {}
                };
        player.setUid(992811);
        world = TestWorld.create(player);
        world.transferResult = true;
        player.setScene(new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD));
        player.setSceneId(3);
        player.setSceneLoadState(SceneLoadState.LOADED);
    }

    @AfterEach
    void restore() {
        GameData.getBeyondHallDataMap().clear();
        GameData.getBeyondHallDataMap().putAll(halls);
        GameData.getSceneDataMap().clear();
        GameData.getSceneDataMap().putAll(scenes);
        GameData.getScenePointEntryMap().clear();
        GameData.getScenePointEntryMap().putAll(points);
        GameData.setConfigGlobalCombat(combat);
    }

    @Test
    void capturedEmptyRequestTransfersToPublicSpawnAndAcknowledgesItsSequence() throws Exception {
        assertEquals(
                4639, HandlerBeyondEnterDefaultHallReq.class.getAnnotation(Opcodes.class).value());
        assertEquals(0, BeyondEnterDefaultHallReq.getDescriptor().getFields().size());
        assertEquals(20436, PacketOpcodes.BeyondEnterRandomPublicHallRsp);
        assertEquals(2, BeyondEnterRandomPublicHallRsp.RETCODE_FIELD_NUMBER);
        assertEquals(0, handleClick());
        var transfer = world.transfers.getFirst();
        assertEquals(2811, transfer.getSceneId());
        assertEquals(EnterType.EnterType_ENTER_HALL, transfer.getEnterType());
        assertEquals(456, transfer.getTeleportTo().getX());
        assertEquals(537, transfer.getTeleportTo().getY());
        assertEquals(652, transfer.getTeleportTo().getZ());
        assertEquals(150, transfer.getTeleportRot().getY());
        transfer.getTeleportTo().setX(-1000);
        assertEquals(
                456, GameData.getScenePointEntryById(2811, 1).getPointData().getTranPos().getX());
    }

    @Test
    void unavailablePublicHallNeverEntersAPrivateHallOrUsesTheOldScenePosition() throws Exception {
        GameData.getScenePointEntryMap().clear();
        addPoint(2401, 1, "{unlocked:true,tranPos:{x:1,y:2,z:3}}");
        addPoint(2811, 1, "{unlocked:true}");
        assertEquals(Retcode.RET_HALL_SCENE_EMPTY.getNumber(), handleClick());
        assertTrue(world.transfers.isEmpty());
        addHall(1012, 2812, "BEYOND_HALL_PUBLIC");
        addPoint(2812, 1, "{unlocked:true,tranPos:{x:5,y:6,z:7}}");
        assertEquals(0, handleClick());
        assertEquals(2812, world.transfers.getFirst().getSceneId());
    }

    @Test
    void refusedTransferReturnsFailureAndLoadingOrDuplicateClicksDoNotStartAnotherTransfer()
            throws Exception {
        world.transferResult = false;
        assertEquals(Retcode.RET_HALL_JOIN_SCENE_FAIL.getNumber(), handleClick());
        assertEquals(3, player.getSceneId());
        player.setSceneLoadState(SceneLoadState.LOADING);
        assertEquals(Retcode.RET_PLAYER_IS_ENTER_SCENE.getNumber(), handleClick());
        player.setSceneLoadState(SceneLoadState.LOADED);
        player.setSceneId(2811);
        assertEquals(Retcode.RET_HALL_CANT_ENTER_CURRENT_SCENE_AGAIN.getNumber(), handleClick());
        assertEquals(1, world.transfers.size());
    }

    @Test
    void returningToTeyvatUsesACopyOfTheSavedEntryPointAndAcknowledgesTheCapturedRequest()
            throws Exception {
        GameData.getSceneDataMap().put(3, TestWorld.sceneData(3, SceneType.SCENE_WORLD));
        player.getPosition().set(new emu.grasscutter.game.world.Position(10, 200, -30));
        player.getRotation().setY(23);
        assertEquals(Retcode.RET_SUCC, BeyondHallSystem.enterPublicHall(player));
        player.setSceneId(2811);
        player.getPosition().set(new emu.grasscutter.game.world.Position(456, 537, 652));
        var packets = new ArrayList<BasePacket>();
        var session =
                new GameSession(null) {
                    @Override
                    public void send(BasePacket packet) {
                        packets.add(packet);
                    }
                };
        session.setPlayer(player);
        new HandlerBeyondLeaveHallReq()
                .handle(
                        session,
                        PacketHead.newBuilder().setClientSequenceId(26403).build().toByteArray(),
                        new byte[0]);
        assertEquals(26408, packets.getFirst().getOpcode());
        assertEquals(
                26403, PacketHead.parseFrom(packets.getFirst().getHeader()).getClientSequenceId());
        assertEquals(0, BeyondLeaveHallRsp.parseFrom(packets.getFirst().getData()).getRetcode());
        var destination = world.transfers.getLast();
        assertEquals(3, destination.getSceneId());
        assertEquals(10, destination.getTeleportTo().getX());
        assertEquals(200, destination.getTeleportTo().getY());
        assertEquals(-30, destination.getTeleportTo().getZ());
        assertEquals(23, destination.getTeleportRot().getY());
        assertNull(player.getPrevPosForBeyond());
    }

    @Test
    void aRefusedExitPreservesTheOriginAndDoesNotAcknowledgeSuccess() {
        GameData.getSceneDataMap().put(3, TestWorld.sceneData(3, SceneType.SCENE_WORLD));
        player.setSceneId(2811);
        var origin = new emu.grasscutter.game.world.Position(10, 200, -30);
        player.setPrevSceneForBeyond(3);
        player.setPrevPosForBeyond(origin);
        world.transferResult = false;
        assertEquals(Retcode.RET_HALL_JOIN_SCENE_FAIL, BeyondHallSystem.leaveHall(player));
        assertSame(origin, player.getPrevPosForBeyond());
        assertEquals(3, player.getPrevSceneForBeyond());
    }

    @Test
    void templateAndCurrentHallMessagesUseActualResourceIdsWithoutCreatingAPersonalArchive()
            throws Exception {
        var packet = new PacketBeyondHallTemplatesNotify();
        assertEquals(23964, packet.getOpcode());
        var templates = GJKNOMIPCDN.parseFrom(packet.getData());
        assertEquals(1, templates.getPICPMGKEJDCCount());
        assertEquals(1, templates.getPICPMGKEJDC(0).getCKOMAKMKPCH());
        assertEquals(0, templates.getBHDHMMDGPDKCount());
        var hallPacket =
                new PacketBeyondHallSceneInfoNotify(GameData.getBeyondHallDataMap().get(1011));
        assertEquals(28329, hallPacket.getOpcode());
        var hall = KMJMKPNLACP.parseFrom(hallPacket.getData());
        assertEquals(2811, hall.getSceneId());
        assertEquals(1011, hall.getHDKPAGFBNGK().getBasicInfo().getCKOMAKMKPCH());
    }

    @Test
    void actualResourcesRegisterThePublicHallSceneTypeAndSpawn() throws Exception {
        var hallPath = FileUtils.getExcelPath("BeyondHallExcelConfigData.json");
        var scenePath = FileUtils.getExcelPath("SceneExcelConfigData.json");
        var pointPath = FileUtils.getResourcePath("BinOutput/Scene/Point/scene2811_point.json");
        assumeTrue(
                Files.isRegularFile(hallPath)
                        && Files.isRegularFile(scenePath)
                        && Files.isRegularFile(pointPath),
                "requires extracted hall resources");
        assertTrue(ResourceLoader.getResourceDefClasses().contains(BeyondHallData.class));
        assertSame(
                GameData.getBeyondHallDataMap(),
                GameData.getMapByResourceDef(BeyondHallData.class));
        GameData.getBeyondHallDataMap().clear();
        GameData.getSceneDataMap().clear();
        GameData.getScenePointEntryMap().clear();
        for (var row : JsonUtils.loadToList(hallPath, BeyondHallData.class))
            GameData.getBeyondHallDataMap().put(row.getId(), row);
        for (var row : JsonUtils.loadToList(scenePath, SceneData.class))
            if (row.getId() == 2811) GameData.getSceneDataMap().put(row.getId(), row);
        try (var reader = Files.newBufferedReader(pointPath)) {
            var point =
                    JsonParser.parseReader(reader)
                            .getAsJsonObject()
                            .getAsJsonObject("points")
                            .getAsJsonObject("1");
            addPoint(2811, 1, point.toString());
        }
        assertFalse(GameData.getBeyondHallDataMap().get(1).isPublic());
        assertTrue(GameData.getBeyondHallDataMap().get(1011).isPublic());
        assertEquals(SceneType.SCENE_ROOM, GameData.getSceneDataMap().get(2811).getSceneType());
        assertEquals(0, handleClick());
        assertEquals(2811, world.transfers.getFirst().getSceneId());
        assertEquals(537, world.transfers.getFirst().getTeleportTo().getY());
    }

    private int handleClick() throws Exception {
        var packets = new ArrayList<BasePacket>();
        var session =
                new GameSession(null) {
                    @Override
                    public void send(BasePacket packet) {
                        packets.add(packet);
                    }
                };
        session.setPlayer(player);
        new HandlerBeyondEnterDefaultHallReq()
                .handle(
                        session,
                        PacketHead.newBuilder().setClientSequenceId(4639).build().toByteArray(),
                        new byte[0]);
        assertEquals(1, packets.size());
        var reply = packets.getFirst();
        assertEquals(20436, reply.getOpcode());
        assertEquals(4639, PacketHead.parseFrom(reply.getHeader()).getClientSequenceId());
        return BeyondEnterRandomPublicHallRsp.parseFrom(reply.getData()).getRetcode();
    }

    private static void addHall(int id, int scene, String type) {
        var row =
                JsonUtils.decode(
                        "{OANKFNDIFGE:"
                                + id
                                + ",mainSceneId:"
                                + scene
                                + ",DFIKEPIFLPG:'"
                                + type
                                + "'}",
                        BeyondHallData.class);
        GameData.getBeyondHallDataMap().put(id, row);
        GameData.getSceneDataMap()
                .put(
                        scene,
                        JsonUtils.decode(
                                "{id:" + scene + ",type:'SCENE_HALL_WORLD'}", SceneData.class));
    }

    private static void addPoint(int scene, int id, String json) {
        var data = JsonUtils.decode(json, PointData.class);
        data.setId(id);
        GameData.getScenePointEntryMap().put((scene << 16) + id, new ScenePointEntry(scene, data));
    }
}
