package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.GatherData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.gadget.GadgetGatherObject;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.home.GameHome;
import emu.grasscutter.game.home.HomeWorld;
import emu.grasscutter.game.home.HomeWorldMPSystem;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.managers.mapmark.MapMark;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.GameMainQuest;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestEventRecorder;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BackMyWorldRspOuterClass.BackMyWorldRsp;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.GetDungeonEntryExploreConditionReqOuterClass.GetDungeonEntryExploreConditionReq;
import emu.grasscutter.net.proto.GetDungeonEntryExploreConditionRspOuterClass.GetDungeonEntryExploreConditionRsp;
import emu.grasscutter.net.proto.MapMarkPointOuterClass.MapMarkPoint;
import emu.grasscutter.net.proto.MarkMapReqOuterClass.MarkMapReq;
import emu.grasscutter.net.proto.MarkMapReqOuterClass.MarkMapReq.Operation;
import emu.grasscutter.net.proto.MarkMapRspOuterClass.MarkMapRsp;
import emu.grasscutter.net.proto.PersonalSceneJumpReqOuterClass.PersonalSceneJumpReq;
import emu.grasscutter.net.proto.PersonalSceneJumpRspOuterClass.PersonalSceneJumpRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SceneTransToPointReqOuterClass.SceneTransToPointReq;
import emu.grasscutter.net.proto.SceneTransToPointRspOuterClass.SceneTransToPointRsp;
import emu.grasscutter.net.proto.SelectWorktopOptionReqOuterClass.SelectWorktopOptionReq;
import emu.grasscutter.net.proto.SelectWorktopOptionRspOuterClass.SelectWorktopOptionRsp;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerBackMyWorldReq;
import emu.grasscutter.server.packet.recv.HandlerGetDungeonEntryExploreConditionReq;
import emu.grasscutter.server.packet.recv.HandlerPersonalSceneJumpReq;
import emu.grasscutter.server.packet.recv.HandlerSceneTransToPointReq;
import emu.grasscutter.server.packet.recv.HandlerSelectWorktopOptionReq;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

final class WorldInteractionRegressionTest {
    private static final int SCENE = 9871;
    private static final int DESTINATION = 9872;
    private static final int GADGET_ID = 991741;
    private static final int POINT_TYPE = 991742;
    private static final int ITEM = 991743;

    private final List<Runnable> restore = new ArrayList<>();
    private final RecordingPlayer host = new RecordingPlayer();
    private final TestWorld world = TestWorld.create(host);
    private final TestWorld.TestScene scene =
            new TestWorld.TestScene(world, SCENE, SceneType.SCENE_WORLD);

    @AfterEach
    void restoreFixtures() {
        restore.reversed().forEach(Runnable::run);
    }

    @Test
    void inventoryRefusalLeavesAnOrdinaryPlantAndItsQuestCreditAvailable() {
        var plant = plant(false);
        host.refuseHarvest = true;
        plant.onInteract(host, GadgetInteractReq.getDefaultInstance());
        assertEquals(0, host.received);
        assertTrue(host.interactedGadgets.isEmpty());
        assertEquals(0, scene.kills);

        host.refuseHarvest = false;
        plant.onInteract(host, GadgetInteractReq.getDefaultInstance());
        plant.onInteract(host, GadgetInteractReq.getDefaultInstance());
        assertEquals(1, host.received);
        assertEquals(List.of(GADGET_ID), host.interactedGadgets);
        assertEquals(1, scene.kills);
    }

    @Test
    void coOpGuestsCannotConsumeAnAuthoredHostOnlyPlant() {
        var plant = plant(true);
        var guest = new RecordingPlayer();
        guest.setWorld(world);
        guest.setScene(scene);
        plant.onInteract(guest, GadgetInteractReq.getDefaultInstance());
        assertEquals(0, guest.received);
        assertTrue(guest.interactedGadgets.isEmpty());
        assertEquals(0, scene.kills);

        plant.onInteract(host, GadgetInteractReq.getDefaultInstance());
        assertEquals(1, host.received);
        assertEquals(1, scene.kills);
    }

    @Test
    void failedPersonalPortalLeavesItsOriginIntactAndAlwaysAnswersTheRequest() throws Exception {
        var portal =
                JsonUtils.decode(
                        """
                        {id:9,$type:'PersonalSceneJumpPoint',tranSceneId:9872,tranPos:{x:10,y:20,z:30}}
                        """,
                        PointData.class);
        replace(
                GameData.getScenePointEntryMap(),
                (SCENE << 16) + 9,
                new ScenePointEntry(SCENE, portal));
        replace(
                GameData.getSceneDataMap(),
                DESTINATION,
                TestWorld.sceneData(DESTINATION, SceneType.SCENE_WORLD));
        host.setScene(scene);
        host.setSceneId(SCENE);
        scene.setPrevScene(80);
        var session = new RecordingSession(host);
        var handler = new HandlerPersonalSceneJumpReq();

        world.transferResult = false;
        assertNotEquals(0, jump(session, handler, 9).getRetcode());
        assertEquals(80, scene.getPrevScene());
        assertNotEquals(0, jump(session, handler, 999).getRetcode());
        assertEquals(1, world.transfers.size());

        var destination = new TestWorld.TestScene(world, DESTINATION, SceneType.SCENE_WORLD);
        world.transferResult = true;
        world.transferEffect = (player, transfer) -> player.setScene(destination);
        var reply = jump(session, handler, 9);
        assertEquals(0, reply.getRetcode());
        assertEquals(DESTINATION, reply.getDestSceneId());
        assertEquals(10f, reply.getDestPos().getX());
        assertEquals(SCENE, destination.getPrevScene());
    }

    @Test
    void worktopPacketForARemovedOptionDoesNotInvokeTheActionOrQuest() throws Exception {
        var gadget = gadget();
        var worktop = new GadgetWorktop(gadget);
        var invoked = new AtomicInteger();
        worktop.setOnSelectWorktopOptionEvent((context, option) -> {
            invoked.incrementAndGet();
            return false;
        });
        worktop.addWorktopOptions(new int[] {11});
        worktop.removeWorktopOption(11);
        gadget.replaceContent(worktop);
        scene.getEntities().put(gadget.getId(), gadget);
        host.setScene(scene);
        var session = new RecordingSession(host);
        var request =
                SelectWorktopOptionReq.newBuilder()
                        .setGadgetEntityId(gadget.getId())
                        .setOptionId(11)
                        .build();
        var handler = new HandlerSelectWorktopOptionReq();

        handler.handle(session, new byte[0], request.toByteArray());
        assertEquals(
                Retcode.RET_WORKTOP_OPTION_NOT_EXIST_VALUE,
                SelectWorktopOptionRsp.parseFrom(session.last.getData()).getRetcode());
        assertEquals(0, invoked.get());
        assertTrue(host.quests.types().isEmpty());

        worktop.addWorktopOptions(new int[] {11});
        handler.handle(session, new byte[0], request.toByteArray());
        assertEquals(0, SelectWorktopOptionRsp.parseFrom(session.last.getData()).getRetcode());
        assertEquals(1, invoked.get());
        assertEquals(List.of(QuestContent.QUEST_CONTENT_WORKTOP_SELECT), host.quests.types());
    }

    @Test
    void mapMarksWithTheSameCoordinatesRetainTheirSceneAndLayerAlongsideLegacyPins()
            throws Exception {
        var session = new RecordingSession(host);
        host.setSession(session);
        var legacy = mark(SCENE, 0, "surface", 40);
        var underground = mark(SCENE, 5, "cave", 40);
        var otherScene = mark(DESTINATION, 0, "island", 40);
        host.getMapMarks().put("x40z30", new MapMark(legacy));
        assertEquals(
                0, changeMark(session, Operation.Operation_ADD, underground, null).getRetcode());
        var added = changeMark(session, Operation.Operation_ADD, otherScene, null);
        assertEquals(
                Set.of(legacy, underground, otherScene), new HashSet<>(added.getMarkListList()));

        var deleted = changeMark(session, Operation.Operation_DEL, legacy, null);
        assertEquals(Set.of(underground, otherScene), new HashSet<>(deleted.getMarkListList()));
    }

    @Test
    void occupiedOrStaleMapMarkMovesPreserveBothPinsAndReportsTheConflict() throws Exception {
        var session = new RecordingSession(host);
        host.setSession(session);
        var first = mark(SCENE, 3, "first", 10);
        var second = mark(SCENE, 3, "second", 20);
        changeMark(session, Operation.Operation_ADD, first, null);
        changeMark(session, Operation.Operation_ADD, second, null);

        var conflicting =
                changeMark(
                        session,
                        Operation.Operation_MOD,
                        mark(SCENE, 3, "would overwrite second", 20),
                        first);
        assertEquals(Retcode.RET_MARK_ALREADY_EXISTS_VALUE, conflicting.getRetcode());
        assertEquals(Set.of(first, second), new HashSet<>(conflicting.getMarkListList()));

        var stale =
                changeMark(
                        session,
                        Operation.Operation_MOD,
                        mark(SCENE, 3, "unwanted new mark", 30),
                        mark(SCENE, 3, "already removed", 35));
        assertEquals(Retcode.RET_MARK_NOT_EXISTS_VALUE, stale.getRetcode());
        assertEquals(Set.of(first, second), new HashSet<>(stale.getMarkListList()));

        var moved = mark(SCENE, 3, "moved", 30);
        var accepted = changeMark(session, Operation.Operation_MOD, moved, first);
        assertEquals(0, accepted.getRetcode());
        assertEquals(Set.of(moved, second), new HashSet<>(accepted.getMarkListList()));
    }

    @Test
    void waypointTransferUsesItsPositionWhenTheSlipCheckpointHasAZeroDestination()
            throws Exception {
        var point =
                JsonUtils.decode(
                        """
                        {id:19,$type:'DungeonSlipRevivePoint',tranPos:{x:0,y:0,z:0},pos:{x:10,y:20,z:30}}
                        """,
                        PointData.class);
        replace(
                GameData.getScenePointEntryMap(),
                (SCENE << 16) + 19,
                new ScenePointEntry(SCENE, point));
        replace(
                GameData.getSceneDataMap(),
                SCENE,
                TestWorld.sceneData(SCENE, SceneType.SCENE_DUNGEON));
        host.setSceneId(SCENE);
        host.getUnlockedScenePoints(SCENE).add(19);
        world.transferResult = true;
        var session = new RecordingSession(host);
        var request = SceneTransToPointReq.newBuilder().setSceneId(SCENE).setPointId(19).build();
        new HandlerSceneTransToPointReq().handle(session, new byte[0], request.toByteArray());
        assertEquals(0, SceneTransToPointRsp.parseFrom(session.last.getData()).getRetcode());
        assertEquals(10f, world.transfers.getFirst().getTeleportTo().getX());
    }

    @Test
    void dungeonDiscoveryHonorsTheOriginalRankOrQuestConditions() throws Exception {
        int entryId = 991745;
        int pointId = 9;
        int questId = 991746;
        int parentId = 991747;
        var entry =
                JsonUtils.decode(
                        """
                        {id:%d,sceneId:%d,dungeonEntryId:%d,condComb:'LOGIC_OR',NCPHMNJMPKB:[
                          {type:'DUNGEON_ENTRY_CONDITION_LEVEL',param1:10},
                          {type:'DUNGEON_ENTRY_CONDITION_QUEST',param1:%d}]}
                        """
                                .formatted(entryId, SCENE, pointId, questId),
                        DungeonEntryData.class);
        replace(GameData.getDungeonEntryDataMap(), entryId, entry);
        replace(
                GameData.getQuestDataMap(),
                questId,
                JsonUtils.decode(
                        "{subId:%d,mainId:%d}".formatted(questId, parentId), QuestData.class));
        var completedQuest = new GameQuest();
        completedQuest.setState(QuestState.QUEST_STATE_UNFINISHED);
        host.getQuestManager()
                .getMainQuests()
                .put(
                        parentId,
                        new GameMainQuest() {
                            @Override
                            public Map<Integer, GameQuest> getChildQuests() {
                                return Map.of(questId, completedQuest);
                            }
                        });

        host.level = 9;
        var session = new RecordingSession(host);
        var handler = new HandlerGetDungeonEntryExploreConditionReq();
        var req =
                GetDungeonEntryExploreConditionReq.newBuilder()
                        .setSceneId(SCENE)
                        .setDungeonEntryConfigId(entryId)
                        .setDungeonEntryScenePointId(pointId);
        handler.handle(session, new byte[0], req.build().toByteArray());
        assertEquals(
                10,
                GetDungeonEntryExploreConditionRsp.parseFrom(session.last.getData())
                        .getDungeonEntryCond()
                        .getParam1());

        completedQuest.setState(QuestState.QUEST_STATE_FINISHED);
        handler.handle(session, new byte[0], req.build().toByteArray());
        assertEquals(PacketOpcodes.DungeonEntryToBeExploreNotify, session.last.getOpcode());

        host.level = 10;
        completedQuest.setState(QuestState.QUEST_STATE_UNFINISHED);
        handler.handle(session, new byte[0], req.build().toByteArray());
        assertEquals(PacketOpcodes.DungeonEntryToBeExploreNotify, session.last.getOpcode());

        handler.handle(
                session, new byte[0], req.setDungeonEntryScenePointId(777).build().toByteArray());
        assertNotEquals(
                0,
                GetDungeonEntryExploreConditionRsp.parseFrom(session.last.getData()).getRetcode());
    }

    @Test
    void onlyMonstersAdvanceTheDungeonKillCount() {
        var dungeon = new Scene(world, TestWorld.sceneData(DESTINATION, SceneType.SCENE_DUNGEON));
        replace(
                GameData.getGadgetDataMap(),
                GADGET_ID,
                JsonUtils.decode("{id:%d,type:'Gadget'}".formatted(GADGET_ID), GadgetData.class));
        var crate =
                new EntityGadget(dungeon, GADGET_ID, new Position()) {
                    @Override
                    public void onDeath(int killerId) {}
                };
        var data =
                JsonUtils.decode(
                        "{id:991748,hpBase:100,affix:[],propGrowCurves:[]}", MonsterData.class);
        var monster =
                new EntityMonster(dungeon, data, new Position(), new Position(), 1) {
                    @Override
                    public void onDeath(int killerId) {}
                };
        dungeon.getEntities().put(crate.getId(), crate);
        dungeon.getEntities().put(monster.getId(), monster);
        dungeon.killEntity(crate);
        assertEquals(0, dungeon.getKilledMonsterCount());
        dungeon.killEntity(monster);
        assertEquals(1, dungeon.getKilledMonsterCount());
    }

    @Test
    void repeatingAQueuedDungeonExitRunsOnlyTheNewestTransfer() throws Exception {
        replace(
                GameData.getSceneDataMap(),
                SCENE,
                TestWorld.sceneData(SCENE, SceneType.SCENE_WORLD));
        host.setSceneId(SCENE);
        world.transferResult = true;
        var superseded =
                world.queueTransferPlayerToScene(host, SCENE, new Position(10, 0, 0), 1500);
        var latest = world.queueTransferPlayerToScene(host, SCENE, new Position(20, 0, 0), 0);
        latest.get(5, TimeUnit.SECONDS);
        assertTrue(superseded.isCancelled());
        assertNull(host.getQueuedTeleport());
        assertEquals(
                List.of(20f), world.transfers.stream().map(p -> p.getTeleportTo().getX()).toList());
    }

    @Test
    void backMyWorldFromTheTeapotUsesTheHomeExitDespiteMultiplayerMode() throws Exception {
        var server = TestPlayers.server();
        var homeOwner =
                new Player() {
                    private final GameHome home = GameHome.create(991755);

                    @Override
                    public GameHome getHome() {
                        return home;
                    }
                };
        var home = new HomeWorld(server, homeOwner);
        host.setWorld(home);
        host.setPrevScene(2202);
        var returnScene = new AtomicInteger();
        var field = GameServer.class.getDeclaredField("homeWorldMPSystem");
        field.setAccessible(true);
        field.set(
                server,
                new HomeWorldMPSystem(server) {
                    @Override
                    public boolean leaveCoop(Player player, int sceneId) {
                        assertSame(host, player);
                        returnScene.set(sceneId);
                        return true;
                    }
                });
        var session =
                new RecordingSession(host) {
                    @Override
                    public GameServer getServer() {
                        return server;
                    }
                };
        new HandlerBackMyWorldReq().handle(session, new byte[0], new byte[0]);
        assertEquals(0, BackMyWorldRsp.parseFrom(session.last.getData()).getRetcode());
        assertEquals(3, returnScene.get());
    }

    private static MapMarkPoint mark(int sceneId, int layer, String name, int x) {
        return MapMarkPoint.newBuilder()
                .setSceneId(sceneId)
                .setMapLayerId(layer)
                .setName(name)
                .setPos(new Position(x, 0, 30).toProto())
                .build();
    }

    private MarkMapRsp changeMark(
            RecordingSession session, Operation operation, MapMarkPoint mark, MapMarkPoint old)
            throws Exception {
        var req = MarkMapReq.newBuilder().setOp(operation).setMark(mark);
        if (old != null) req.setOld(old);
        host.getMapMarksManager().handleMapMarkReq(req.build());
        return MarkMapRsp.parseFrom(session.last.getData());
    }

    private EntityGadget plant(boolean hostOnly) {
        replace(
                GameData.getGatherDataMap(),
                POINT_TYPE,
                JsonUtils.decode(
                        """
                        {pointType:%d,gadgetId:%d,itemId:%d,isForbidGuest:%s}
                        """
                                .formatted(POINT_TYPE, GADGET_ID, ITEM, hostOnly),
                        GatherData.class));
        replace(
                GameData.getItemDataMap(),
                ITEM,
                JsonUtils.decode(
                        "{id:%d,itemType:'ITEM_MATERIAL'}".formatted(ITEM), ItemData.class));
        var gadget = gadget();
        gadget.setPointType(POINT_TYPE);
        gadget.replaceContent(new GadgetGatherObject(gadget));
        return gadget;
    }

    private EntityGadget gadget() {
        replace(
                GameData.getGadgetDataMap(),
                GADGET_ID,
                JsonUtils.decode(
                        "{id:%d,type:'GatherObject'}".formatted(GADGET_ID), GadgetData.class));
        return new EntityGadget(scene, GADGET_ID, new Position());
    }

    private <T> void replace(Map<Integer, T> map, int id, T value) {
        var old = map.put(id, value);
        restore.add(() -> {
            if (old == null) map.remove(id);
            else map.put(id, old);
        });
    }

    private static PersonalSceneJumpRsp jump(
            RecordingSession session, HandlerPersonalSceneJumpReq handler, int pointId)
            throws Exception {
        var req = PersonalSceneJumpReq.newBuilder().setPointId(pointId).build();
        handler.handle(session, new byte[0], req.toByteArray());
        return PersonalSceneJumpRsp.parseFrom(session.last.getData());
    }

    private static final class RecordingPlayer extends TestWorld.TestPlayer {
        final QuestEventRecorder quests = new QuestEventRecorder(this);
        boolean refuseHarvest;
        int received;
        private final Inventory inventory =
                new Inventory(this) {
                    @Override
                    public boolean addItem(GameItem item, ActionReason reason) {
                        if (refuseHarvest) return false;
                        received += item.getCount();
                        return true;
                    }
                };

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public QuestManager getQuestManager() {
            return quests.manager();
        }

        @Override
        public void save() {}
    }

    private static class RecordingSession extends GameSession {
        final Player player;
        BasePacket last;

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
            last = packet;
        }
    }
}
