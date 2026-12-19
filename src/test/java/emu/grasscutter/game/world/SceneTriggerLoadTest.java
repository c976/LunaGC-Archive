package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.scripts.data.SceneRegion;
import emu.grasscutter.scripts.data.SceneTrigger;
import java.util.Map;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

final class SceneTriggerLoadTest {
    @Test
    void unloadedGroupWithNullTriggersAndRegionsDoesNotThrow() {
        var player = new TestWorld.TestPlayer();
        var world = TestWorld.create(player);
        var scene = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD);

        var unloaded = SceneGroup.of(133003901);
        assertNull(unloaded.triggers);
        assertNull(unloaded.regions);

        assertDoesNotThrow(() -> scene.loadTriggerFromGroup(unloaded, "ENTER_REGION_84"));
        assertDoesNotThrow(() -> scene.loadTriggerFromGroup(null, "ENTER_REGION_84"));
        assertDoesNotThrow(() -> scene.loadTriggerFromGroup(unloaded, null));
        assertDoesNotThrow(() -> scene.loadTriggerFromGroup(unloaded, ""));
        assertEquals(0, scene.getScriptManager().getTriggerCount());
    }

    @Test
    void registersMatchingTriggersAndRegionsForEnterAndLeaveRegionTriggers() {
        var player = new TestWorld.TestPlayer();
        var world = TestWorld.create(player);
        var scene = new TestWorld.TestScene(world, 3, SceneType.SCENE_WORLD);

        var group = SceneGroup.of(133003901);
        var enterTrigger = trigger(group, "ENTER_REGION_84", 1);
        var leaveTrigger = trigger(group, "LEAVE_REGION_606", 2);
        var customTrigger = trigger(group, "SHORT", 3);
        group.triggers =
                Map.of(
                        enterTrigger.getName(), enterTrigger,
                        leaveTrigger.getName(), leaveTrigger,
                        customTrigger.getName(), customTrigger);
        group.regions =
                Map.of(
                        84, region(group, 84),
                        606, region(group, 606));

        scene.loadTriggerFromGroup(group, "ENTER_REGION_84");
        assertTrue(scene.getScriptManager().getTriggersByEvent(1).contains(enterTrigger));
        assertFalse(scene.getScriptManager().getTriggersByEvent(2).contains(leaveTrigger));

        scene.loadTriggerFromGroup(group, "LEAVE_REGION_606");
        assertTrue(scene.getScriptManager().getTriggersByEvent(2).contains(leaveTrigger));

        assertDoesNotThrow(() -> scene.loadTriggerFromGroup(group, "SHORT"));
        assertTrue(scene.getScriptManager().getTriggersByEvent(3).contains(customTrigger));
        assertDoesNotThrow(() -> scene.loadTriggerFromGroup(group, "ENTER_REGION_NOT_A_NUM"));
    }

    @Test
    void parseTriggerRegionIdHandlesKnownPrefixesAndRejectsMalformedNames() {
        assertEquals(OptionalInt.of(84), Scene.parseTriggerRegionId("ENTER_REGION_84"));
        assertEquals(OptionalInt.of(606), Scene.parseTriggerRegionId("LEAVE_REGION_606"));
        assertEquals(OptionalInt.empty(), Scene.parseTriggerRegionId("ENTER_REGION_"));
        assertEquals(OptionalInt.empty(), Scene.parseTriggerRegionId("ENTER_REGION_abc"));
        assertEquals(OptionalInt.empty(), Scene.parseTriggerRegionId("SHORT"));
        assertEquals(OptionalInt.empty(), Scene.parseTriggerRegionId(null));
    }

    private static SceneTrigger trigger(SceneGroup group, String name, int event) {
        var trigger = new SceneTrigger();
        trigger.setName(name);
        trigger.setEvent(event);
        trigger.currentGroup = group;
        return trigger;
    }

    private static SceneRegion region(SceneGroup group, int configId) {
        var region = new SceneRegion();
        region.config_id = configId;
        region.shape = 1;
        region.radius = 10;
        region.pos = new Position(0, 0, 0);
        region.group = group;
        return region;
    }
}
