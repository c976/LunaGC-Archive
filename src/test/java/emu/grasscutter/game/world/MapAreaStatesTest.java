package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.player.Player;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

final class MapAreaStatesTest {
    // MapAreaConfigData and native quests 71037/71042/71043/71045: state 0 clears these masks.
    private static final List<MapAreaStates.Area> CHASM = List.of(
            new MapAreaStates.Area(18, 6, 2, "MistOpen"),
            new MapAreaStates.Area(20, 6, 7, "MistOpen"),
            new MapAreaStates.Area(21, 6, 11, "MistOpen"),
            new MapAreaStates.Area(22, 6, 3, "MistOpen"),
            new MapAreaStates.Area(23, 6, 12, "MistOpen"),
            new MapAreaStates.Area(24, 6, 13, "MistOpen"));

    @Test
    void oldUnlockAllSaveClearsChasmMasksInFreeExplorationWithoutChangingProgress() {
        var player = exploredChasm();
        var states = MapAreaStates.forPlayer(player, CHASM, true);
        assertEquals(Set.of(18, 20, 21, 22, 23, 24), states.keySet());
        assertTrue(states.values().stream().noneMatch(Boolean::booleanValue));
        assertTrue(player.getMapAreaStates().isEmpty());
        assertEquals(Set.of(2, 7, 11, 3, 12, 13), player.getUnlockedScenePoints(6));
        assertTrue(player.getUnlockedSceneAreas(6).isEmpty());
        assertTrue(player.getPendingTransPointRewards(6).isEmpty());
    }

    @Test
    void questingPreservesInitialFogAndExplicitQuestTransitions() {
        var player = exploredChasm();
        assertTrue(MapAreaStates.forPlayer(player, CHASM, false).values().stream().allMatch(Boolean::booleanValue));
        player.getMapAreaStates().put(18, false);
        player.getMapAreaStates().put(20, true);
        assertFalse(MapAreaStates.forPlayer(player, CHASM, false).get(18));
        assertTrue(MapAreaStates.forPlayer(player, CHASM, true).get(20));
        assertEquals(Map.of(18, false, 20, true), player.getMapAreaStates());
    }

    @Test
    void unvisitedAndQuestLockedWaypointsDoNotClearMasks() {
        var player = new Player();
        player.getUnlockedScenePoints(3).addAll(Set.of(2, 7, 11, 3, 12, 13));
        assertTrue(MapAreaStates.forPlayer(player, CHASM, true).values().stream().allMatch(Boolean::booleanValue));
        player.getUnlockedScenePoints(6).add(2);
        player.getForceLockedScenePoints(6).add(2);
        assertTrue(MapAreaStates.forPlayer(player, CHASM, true).get(18));
        MapAreaStates.clearWaypointFog(player, CHASM);
        assertTrue(player.getMapAreaStates().isEmpty());
    }

    @Test
    void explicitMapUnlockPersistsClearedMasksAndCanBeRepeated() {
        var player = exploredChasm();
        player.getMapAreaStates().put(18, true);
        MapAreaStates.clearWaypointFog(player, CHASM);
        var expected = Map.of(18, false, 20, false, 21, false, 22, false, 23, false, 24, false);
        assertEquals(expected, player.getMapAreaStates());
        assertEquals(expected, MapAreaStates.forPlayer(player, CHASM, false));
        MapAreaStates.clearWaypointFog(player, CHASM);
        assertEquals(expected, player.getMapAreaStates());
    }

    @Test
    void terrainVariantsAndAreasWithoutAnExplorationWaypointArePreserved() {
        var player = exploredChasm();
        var variants = List.of(
                new MapAreaStates.Area(69, 6, 0, "MistOpen"),
                new MapAreaStates.Area(70, 6, 0, "MistOpen"),
                new MapAreaStates.Area(10, 6, 2, "Erosion"));
        player.getMapAreaStates().put(69, false);
        player.getMapAreaStates().put(999, false);
        MapAreaStates.clearWaypointFog(player, variants);
        assertEquals(Map.of(69, false, 999, false), player.getMapAreaStates());
        assertEquals(Map.of(69, false, 70, true, 10, true, 999, false), MapAreaStates.forPlayer(player, variants, true));
    }

    private Player exploredChasm() {
        var player = new Player();
        player.getUnlockedScenePoints(6).addAll(Set.of(2, 7, 11, 3, 12, 13));
        return player;
    }
}
