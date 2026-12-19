package emu.grasscutter.command.commands;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.command.Command;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.world.WorldAreaData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.WorldRegions;
import emu.grasscutter.net.proto.OpenStateChangeNotifyOuterClass.OpenStateChangeNotify;
import emu.grasscutter.net.proto.SceneDataNotifyOuterClass.SceneDataNotify;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

public final class BarrierCommandTest {
    @Test
    void requiresExplicitStateWithoutAnOnlinePlayerForParsing() {
        var command = new BarrierCommand();
        assertEquals(
                Command.TargetRequirement.NONE,
                BarrierCommand.class.getAnnotation(Command.class).targetRequirement());
        assertThrows(
                CommandLine.ParameterException.class,
                () -> command.createCommandLine(null, null).parseArgs());
        for (String state : new String[] {"on", "off", "1", "0", "ON", "OFF"}) {
            assertDoesNotThrow(() -> command.createCommandLine(null, null).parseArgs(state));
        }
        assertThrows(
                CommandLine.ParameterException.class,
                () -> command.createCommandLine(null, null).parseArgs("toggle"));
        assertThrows(
                CommandLine.ParameterException.class,
                () -> command.createCommandLine(null, null).parseArgs("on", "off"));
    }

    @Test
    void togglesStarterRegionRestrictionWithOpenState47() throws Exception {
        var off =
                OpenStateChangeNotify.parseFrom(BarrierCommand.barrierStatePacket(false).getData());
        var on = OpenStateChangeNotify.parseFrom(BarrierCommand.barrierStatePacket(true).getData());

        assertEquals(Map.of(47, 1), off.getOpenStateMapMap());
        assertEquals(Map.of(47, 0), on.getOpenStateMapMap());
    }

    @Test
    void retainsPermissionsAndAliases() {
        var annotation = BarrierCommand.class.getAnnotation(Command.class);
        assertEquals("player.setprop", annotation.permission());
        assertEquals("player.setprop.others", annotation.permissionTargeted());
        assertArrayEquals(new String[] {"br"}, annotation.aliases());
    }

    @Test
    void offAlsoRefreshesNonTeyvatSceneRegionsWithoutUnlockingProgress() throws Exception {
        var originalAreas = new HashMap<>(GameData.getWorldAreaDataMap());
        var cache = WorldRegions.class.getDeclaredField("areaIds");
        cache.setAccessible(true);
        var originalCache = cache.get(null);
        try {
            GameData.getWorldAreaDataMap().clear();
            var area = new com.google.gson.Gson().fromJson(
                    "{sceneID:6,areaID1:300}", WorldAreaData.class);
            GameData.getWorldAreaDataMap().put(area.getId(), area);
            cache.set(null, null);
            var player = new Player();
            player.setSceneId(6);
            var packets = BarrierCommand.barrierPackets(player, false);
            assertEquals(2, packets.size());
            var scene = SceneDataNotify.parseFrom(packets.get(1).getData());
            assertEquals(6, scene.getSceneId());
            assertTrue(scene.hasLimitedRegionInfo());
            assertEquals(java.util.List.of(300), scene.getLimitedRegionInfo().getLimitedRegionListList());
            assertTrue(player.getUnlockedScenePoints(6).isEmpty());
            assertTrue(player.getUnlockedSceneAreas(6).isEmpty());
            assertTrue(player.getOpenStates().isEmpty());
            assertEquals(1, BarrierCommand.barrierPackets(player, true).size());
        } finally {
            GameData.getWorldAreaDataMap().clear();
            GameData.getWorldAreaDataMap().putAll(originalAreas);
            cache.set(null, originalCache);
        }
    }
}
