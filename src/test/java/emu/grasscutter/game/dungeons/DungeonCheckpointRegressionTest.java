package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.DungeonPlayerDieReqOuterClass.DungeonPlayerDieReq;
import emu.grasscutter.net.proto.DungeonPlayerDieRspOuterClass.DungeonPlayerDieRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerDungeonPlayerDieReq;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.Test;

final class DungeonCheckpointRegressionTest {
    private static final int SCENE = 9809;
    private static final int DUNGEON = 991831;

    @Test
    void repeatedClientActivationKeepsTheNewestCheckpointAndRejectsANonCheckpoint() {
        var player = new RecordingPlayer();
        var world = TestWorld.create(player);
        var dungeon =
                new DungeonManager(
                        new RecordingScene(world, SceneType.SCENE_DUNGEON), dungeonData());

        int first = 31;
        int next = 32;
        int exit = 33;
        putPoint(first, "DungeonWayPoint", 10);
        putPoint(next, "DungeonSlipRevivePoint", 20);
        putPoint(exit, "DungeonExit", 30);
        try {
            assertTrue(dungeon.activateRespawnPoint(first, "DungeonWayPoint"));
            assertTrue(dungeon.activateRespawnPoint(next, "DungeonSlipRevivePoint"));
            assertTrue(dungeon.activateRespawnPoint(first, "DungeonWayPoint"));
            assertFalse(dungeon.activateRespawnPoint(exit, "DungeonWayPoint"));
            assertFalse(dungeon.activateRespawnPoint(next, "DungeonWayPoint"));
            assertEquals(20f, dungeon.getRespawnLocation().getX());

            // An authored script can deliberately move players back to a previous checkpoint.
            assertTrue(dungeon.activateRespawnPoint(first));
            assertEquals(10f, dungeon.getRespawnLocation().getX());
        } finally {
            for (int point : new int[] {first, next, exit}) {
                GameData.getScenePointEntryMap().remove((SCENE << 16) + point);
            }
        }
    }

    @Test
    void delayedDeathRequestCannotRespawnThePlayerInADifferentDungeonOrTheOpenWorld()
            throws Exception {
        var player = new RecordingPlayer();
        var world = TestWorld.create(player);
        var openWorld = new RecordingScene(world, SceneType.SCENE_WORLD);
        var currentDungeon = new RecordingScene(world, SceneType.SCENE_DUNGEON);
        currentDungeon.setDungeonManager(new DungeonManager(currentDungeon, dungeonData()));
        player.setScene(openWorld);
        assertNotEquals(0, sendDeath(player, DUNGEON).getRetcode());
        assertEquals(0, openWorld.respawns);
        player.setScene(currentDungeon);
        assertNotEquals(0, sendDeath(player, DUNGEON + 1).getRetcode());
        assertEquals(0, currentDungeon.respawns);
        assertEquals(0, sendDeath(player, DUNGEON).getRetcode());
        assertEquals(1, currentDungeon.respawns);
    }

    private static DungeonData dungeonData() {
        return JsonUtils.decode("{id:%d,sceneId:%d}".formatted(DUNGEON, SCENE), DungeonData.class);
    }

    private static void putPoint(int id, String type, int x) {
        var point =
                JsonUtils.decode(
                        "{id:%d,$type:'%s',tranPos:{x:%d,y:11,z:12}}".formatted(id, type, x),
                        PointData.class);
        GameData.getScenePointEntryMap().put((SCENE << 16) + id, new ScenePointEntry(SCENE, point));
    }

    private static DungeonPlayerDieRsp sendDeath(RecordingPlayer player, int dungeon)
            throws Exception {
        var session =
                new GameSession(null) {
                    @Override
                    public Player getPlayer() {
                        return player;
                    }
                };
        var payload = DungeonPlayerDieReq.newBuilder().setDungeonId(dungeon).build().toByteArray();
        new HandlerDungeonPlayerDieReq().handle(session, new byte[0], payload);
        return DungeonPlayerDieRsp.parseFrom(player.lastPacket.getData());
    }

    private static final class RecordingPlayer extends Player {
        BasePacket lastPacket;

        @Override
        public void sendPacket(BasePacket packet) {
            lastPacket = packet;
        }
    }

    private static final class RecordingScene extends TestWorld.TestScene {
        int respawns;

        RecordingScene(TestWorld world, SceneType type) {
            super(world, SCENE, type);
        }

        @Override
        public boolean respawnPlayer(Player player) {
            respawns++;
            return true;
        }
    }
}
