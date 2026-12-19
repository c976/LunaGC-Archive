package emu.grasscutter.game.ability;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.game.managers.SotSManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.EnterTransPointRegionNotifyOuterClass.EnterTransPointRegionNotify;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerEnterTransPointRegionNotify;
import java.lang.reflect.Field;
import java.util.HexFormat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Verified 7.2 EnterTransPointRegionNotify layout and Natlan waypoint/statue phlogiston refill (#112). */
final class PhlogistonTransPointReplenishTest {
    private static final int SCENE_TEYVAT = 3;
    private static final int NATLAN_WAYPOINT = 59121;
    private static final int NATLAN_STATUE = 59122;
    private static final int MONDSTADT_WAYPOINT = 59123;

    @AfterEach
    void cleanup() {
        for (int pointId : new int[] {NATLAN_WAYPOINT, NATLAN_STATUE, MONDSTADT_WAYPOINT}) {
            GameData.getScenePointEntryMap().remove((SCENE_TEYVAT << 16) + pointId);
        }
    }

    @Test
    void enterTransPointRegionNotifyUsesVerifiedSevenTwoFields() throws Exception {
        // point_id = 42 on field 3 (18 2a), scene_id = 3 on field 4 (20 03).
        var notify = EnterTransPointRegionNotify.parseFrom(HexFormat.of().parseHex("182a2003"));
        assertEquals(42, notify.getPointId());
        assertEquals(3, notify.getSceneId());
    }

    @Test
    void unlockedNatlanWaypointRefillsPhlogistonWithoutTouchingLockedOrOutsidePoints()
            throws Exception {
        registerPoint(NATLAN_WAYPOINT, "TransPointNormal", new Position(-2300, 300, 8400));
        registerPoint(NATLAN_STATUE, "TransPointStatue", new Position(-1800, 200, 7800));
        registerPoint(MONDSTADT_WAYPOINT, "TransPointNormal", new Position(2747, 194, -1719));

        var player = new TestPlayers.TestPlayer(TestPlayers.server(), 991120);
        Field sotsField = Player.class.getDeclaredField("sotsManager");
        sotsField.setAccessible(true);
        sotsField.set(player, new SotSManager(player));
        player.setSceneId(SCENE_TEYVAT);

        var session =
                new GameSession(null) {
                    @Override
                    public Player getPlayer() {
                        return player;
                    }
                };

        // Locked Natlan waypoint does not replenish phlogiston.
        player.setPhlogistonValue(25f);
        var notifyWaypoint =
                EnterTransPointRegionNotify.newBuilder()
                        .setSceneId(SCENE_TEYVAT)
                        .setPointId(NATLAN_WAYPOINT)
                        .build();
        new HandlerEnterTransPointRegionNotify()
                .handle(session, new byte[0], notifyWaypoint.toByteArray());
        assertEquals(25f, player.getPhlogistonValue());

        // Unlocked Mondstadt waypoint (outside Natlan) does not replenish phlogiston.
        player.getUnlockedScenePoints(SCENE_TEYVAT).add(MONDSTADT_WAYPOINT);
        var notifyMondstadt =
                EnterTransPointRegionNotify.newBuilder()
                        .setSceneId(SCENE_TEYVAT)
                        .setPointId(MONDSTADT_WAYPOINT)
                        .build();
        new HandlerEnterTransPointRegionNotify()
                .handle(session, new byte[0], notifyMondstadt.toByteArray());
        assertEquals(25f, player.getPhlogistonValue());

        // Unlocked Natlan waypoint refills phlogiston to 100.
        player.getUnlockedScenePoints(SCENE_TEYVAT).add(NATLAN_WAYPOINT);
        new HandlerEnterTransPointRegionNotify()
                .handle(session, new byte[0], notifyWaypoint.toByteArray());
        assertEquals(100f, player.getPhlogistonValue());

        // Unlocked Natlan Statue of The Seven refills phlogiston to 100 as well.
        player.setPhlogistonValue(10f);
        player.getUnlockedScenePoints(SCENE_TEYVAT).add(NATLAN_STATUE);
        assertTrue(
                SotSManager.replenishNatlanPhlogistonAtPoint(
                        player, SCENE_TEYVAT, NATLAN_STATUE));
        assertEquals(100f, player.getPhlogistonValue());

        // Force-locked Natlan waypoint must not refill.
        player.setPhlogistonValue(15f);
        player.getForceLockedScenePoints(SCENE_TEYVAT).add(NATLAN_WAYPOINT);
        assertFalse(
                SotSManager.replenishNatlanPhlogistonAtPoint(
                        player, SCENE_TEYVAT, NATLAN_WAYPOINT));
        assertEquals(15f, player.getPhlogistonValue());
    }

    private static void registerPoint(int pointId, String type, Position pos) {
        String extra = "TransPointStatue".equals(type) ? ",\"maxSpringVolume\":50000" : "";
        String json =
                """
                {"$type":"%s","type":"%s","pos":{"x":%s,"y":%s,"z":%s},"tranPos":{"x":%s,"y":%s,"z":%s}%s}
                """
                        .formatted(
                                type,
                                type,
                                pos.getX(),
                                pos.getY(),
                                pos.getZ(),
                                pos.getX(),
                                pos.getY(),
                                pos.getZ(),
                                extra);
        var pd = emu.grasscutter.utils.JsonUtils.decode(json, PointData.class);
        pd.setId(pointId);
        int key = (SCENE_TEYVAT << 16) + pointId;
        var entry = new ScenePointEntry(key, pd);
        GameData.getScenePointEntryMap().put(key, entry);
    }
}
