package emu.grasscutter.server.packet.send;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.GetScenePointRspOuterClass.GetScenePointRsp;
import emu.grasscutter.net.proto.ScenePointUnlockNotifyOuterClass.ScenePointUnlockNotify;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

final class HiddenWaypointVisibilityTest {
    private final Map<Integer, ScenePointEntry> previousPoints = new HashMap<>();
    private final Map<Integer, List<Integer>> previousScenes = new HashMap<>();

    @AfterEach
    void restoreResources() {
        previousPoints.forEach((key, value) -> {
            if (value == null) GameData.getScenePointEntryMap().remove(key);
            else GameData.getScenePointEntryMap().put(key, value);
        });
        previousScenes.forEach((key, value) -> {
            if (value == null) GameData.getScenePointsPerScene().remove(key);
            else GameData.getScenePointsPerScene().put(key, value);
        });
    }

    // Native OnUnlocked waypoints in northern underground areas and Simulanka.
    @ParameterizedTest
    @CsvSource({"3,2034", "3,2210", "3,2319", "100,11", "100,17"})
    void savedActivationAlsoRevealsTheWaypointAfterRelogin(int scene, int point) throws Exception {
        point(scene, point, "SceneTransPoint", "OnUnlocked");
        var player = new Player();
        player.setUid(42);
        player.getUnlockedScenePoints(scene).add(point);

        var response = snapshot(player, scene);

        assertEquals(List.of(point), response.getUnlockedPointListList());
        assertEquals(List.of(point), response.getUnhidePointListList());
        assertTrue(response.getHidePointListList().isEmpty());
        assertEquals(scene, response.getSceneId());
        assertEquals(42, response.getBelongUid());
        assertEquals(Set.of(point), player.getUnlockedScenePoints(scene));
        assertTrue(player.getScenePointVisibility(scene).isEmpty());
        assertTrue(player.getPendingTransPointRewards(scene).isEmpty());
    }

    // Mt. Laixin and Dunan Hollow use model hiding without an OnUnlocked map setting.
    @ParameterizedTest
    @CsvSource({"3,959", "3,960", "3,966", "3,1770", "3,1771", "3,1772"})
    void savedActivationRevealsModelHiddenWaypoints(int scene, int point) throws Exception {
        point(scene, point, "SceneTransPoint", null);
        var player = new Player();
        player.getUnlockedScenePoints(scene).add(point);
        var response = snapshot(player, scene);
        assertEquals(List.of(point), response.getUnlockedPointListList());
        assertEquals(List.of(point), response.getUnhidePointListList());
        assertTrue(player.getScenePointVisibility(scene).isEmpty());
    }

    @Test
    void unvisitedWaypointRemainsHiddenAndUnactivated() throws Exception {
        point(100, 11, "SceneTransPoint", "OnUnlocked");
        var player = new Player();
        var response = snapshot(player, 100);
        assertTrue(response.getUnlockedPointListList().isEmpty());
        assertTrue(response.getUnhidePointListList().isEmpty());
        assertTrue(player.getUnlockedScenePoints(100).isEmpty());
    }

    @Test
    void questHideAndLockOverrideSavedActivation() throws Exception {
        point(3, 2034, "SceneTransPoint", "OnUnlocked");
        var player = new Player();
        player.getUnlockedScenePoints(3).add(2034);
        player.getScenePointVisibility(3).put(2034, false);
        var hidden = snapshot(player, 3);
        assertEquals(List.of(2034), hidden.getHidePointListList());
        assertTrue(hidden.getUnhidePointListList().isEmpty());

        player.getScenePointVisibility(3).clear();
        player.getForceLockedScenePoints(3).add(2034);
        var locked = snapshot(player, 3);
        assertEquals(List.of(2034), locked.getLockedPointListList());
        assertTrue(locked.getUnlockedPointListList().isEmpty());
        assertTrue(locked.getUnhidePointListList().isEmpty());
        assertEquals(Set.of(2034), player.getUnlockedScenePoints(3));
    }

    @Test
    void explicitUnhideIsNotDuplicatedAndNeverVisiblePointsKeepTheirPolicy() throws Exception {
        point(100, 11, "SceneTransPoint", "OnUnlocked");
        var player = new Player();
        player.getUnlockedScenePoints(100).add(11);
        player.getScenePointVisibility(100).put(11, true);
        assertEquals(List.of(11), snapshot(player, 100).getUnhidePointListList());

        point(3, 314, "SceneTransPoint", "Never");
        player.getUnlockedScenePoints(3).add(314);
        assertTrue(snapshot(player, 3).getUnhidePointListList().isEmpty());
    }

    @Test
    void identicalPointIdsInDifferentScenesDoNotShareVisibility() throws Exception {
        point(3, 11, "SceneTransPoint", "OnUnlocked");
        point(100, 11, "SceneTransPoint", "OnUnlocked");
        var player = new Player();
        player.getUnlockedScenePoints(3).add(11);
        assertEquals(List.of(11), snapshot(player, 3).getUnhidePointListList());
        assertTrue(snapshot(player, 100).getUnhidePointListList().isEmpty());
    }

    @Test
    void activationNotifiesBothUnlockAndUnhideImmediately() throws Exception {
        point(3, 2034, "SceneTransPoint", "OnUnlocked");
        var player = new Player();
        player.getUnlockedScenePoints(3).add(2034);
        var notify = ScenePointUnlockNotify.parseFrom(
                new PacketScenePointUnlockNotify(player, 3, 2034).getData());
        assertEquals(3, notify.getSceneId());
        assertEquals(List.of(2034), notify.getPointListList());
        assertEquals(List.of(2034), notify.getUnhidePointListList());

        player.getScenePointVisibility(3).put(2034, false);
        var hidden = ScenePointUnlockNotify.parseFrom(
                new PacketScenePointUnlockNotify(player, 3, List.of(2034)).getData());
        assertTrue(hidden.getUnhidePointListList().isEmpty());
        assertEquals(Map.of(2034, false), player.getScenePointVisibility(3));
    }

    private GetScenePointRsp snapshot(Player player, int scene) throws Exception {
        return GetScenePointRsp.parseFrom(new PacketGetScenePointRsp(player, scene).getData());
    }

    private void point(int scene, int id, String type, String visibility) {
        int key = (scene << 16) + id;
        if (!previousPoints.containsKey(key)) {
            previousPoints.put(key, GameData.getScenePointEntryMap().get(key));
        }
        if (!previousScenes.containsKey(scene)) {
            previousScenes.put(scene, GameData.getScenePointsPerScene().get(scene));
        }
        var data = new Gson().fromJson(
                "{id:" + id + ",$type:'" + type + "'"
                        + (visibility == null
                                ? ",isModelHidden:true"
                                : ",mapVisibility:'" + visibility + "'")
                        + "}", PointData.class);
        GameData.getScenePointEntryMap().put(key, new ScenePointEntry(scene, data));
        GameData.getScenePointsPerScene().put(scene, List.of(id));
    }
}
