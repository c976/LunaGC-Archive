package emu.grasscutter.data;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

final class ScenePointResourcesTest {
    private static final int POINT_KEY = (3 << 16) + 2391;

    @Test
    void missingNativeWaypointGetsItsRealObjectAndTeleportPositionsAndAllIndexes() {
        var entries = new HashMap<Integer, ScenePointEntry>();
        var scenes = new HashMap<Integer, List<Integer>>();
        var all = new ArrayList<Integer>();
        ScenePointResources.supplement(entries, scenes, all);
        var entry = entries.get(POINT_KEY);
        assertNotNull(entry);
        assertEquals(3, entry.getSceneId());
        var point = entry.getPointData();
        assertEquals(2391, point.getId());
        assertEquals(61, point.getAreaId());
        assertEquals("SceneTransPoint", point.getType());
        assertEquals("OnUnlocked", point.getMapVisibility());
        assertEquals(9617.924f, point.getPos().getX());
        assertEquals(71.4f, point.getPos().getY());
        assertEquals(2941.834f, point.getPos().getZ());
        assertEquals(9611f, point.getTeleportDestination().getX());
        assertEquals(71.6f, point.getTeleportDestination().getY());
        assertEquals(2941f, point.getTeleportDestination().getZ());
        assertEquals(List.of(2391), scenes.get(3));
        assertEquals(List.of(2391), all);
        assertFalse(point.isUnlocked());

        ScenePointResources.supplement(entries, scenes, all);
        assertSame(entry, entries.get(POINT_KEY));
        assertEquals(List.of(2391), scenes.get(3));
        assertEquals(List.of(2391), all);
    }

    @Test
    void resourcePackDefinitionAndOtherScenesArePreserved() {
        var point = new Gson().fromJson("{id:2391,$type:'SceneTransPoint',areaId:99}", PointData.class);
        var existing = new ScenePointEntry(3, point);
        var entries = new HashMap<Integer, ScenePointEntry>();
        entries.put(POINT_KEY, existing);
        var scenes = new HashMap<Integer, List<Integer>>();
        scenes.put(3, List.of(2391));
        scenes.put(100, List.of(11));
        var all = new ArrayList<>(List.of(2391, 11));
        ScenePointResources.supplement(entries, scenes, all);
        assertSame(existing, entries.get(POINT_KEY));
        assertEquals(99, entries.get(POINT_KEY).getPointData().getAreaId());
        assertEquals(List.of(11), scenes.get(100));
        assertEquals(List.of(2391, 11), all);
    }
}
