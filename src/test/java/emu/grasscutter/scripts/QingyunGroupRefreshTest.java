package emu.grasscutter.scripts;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.SceneGroupInstance;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.scripts.data.SceneSuite;
import emu.grasscutter.scripts.data.ScriptArgs;
import java.util.List;
import org.junit.jupiter.api.Test;

final class QingyunGroupRefreshTest {
    @Test
    void onlyTheRecursiveRefreshFromTheAuthoredQingyunCreateEventIsSuppressed() {
        int group = 133103157;
        var create = new ScriptArgs(group, EventType.EVENT_GADGET_CREATE, 157001);
        assertTrue(ScriptLib.isQingyunCreationRefresh(3, group, 1, create));
        assertFalse(ScriptLib.isQingyunCreationRefresh(3, group, 0, create));
        assertFalse(ScriptLib.isQingyunCreationRefresh(3, group, 2, create));
        assertFalse(ScriptLib.isQingyunCreationRefresh(3, group + 1, 1, create));
        assertFalse(ScriptLib.isQingyunCreationRefresh(4, group, 1, create));
        assertFalse(
                ScriptLib.isQingyunCreationRefresh(
                        3, group, 1, new ScriptArgs(group, EventType.EVENT_GADGET_CREATE, 157005)));
        assertFalse(
                ScriptLib.isQingyunCreationRefresh(
                        3, group, 1, new ScriptArgs(group, EventType.EVENT_GROUP_REFRESH)));
        assertFalse(ScriptLib.isQingyunCreationRefresh(3, group, 1, null));
    }

    @Test
    void generalizedSelfCreationRefreshProtectsAllSameSuiteLoopsWithoutBlockingSuiteSwitches() {
        int groupId = 133103567; // Identical Liyue 3-gear puzzle loop pattern to 133103157.
        var luaGroup = new SceneGroup();
        luaGroup.id = groupId;
        var suite1 = new SceneSuite();
        suite1.gadgets = List.of(567001, 567002, 567003);
        var suite2 = new SceneSuite();
        suite2.gadgets = List.of(567004);
        luaGroup.suites = List.of(suite1, suite2);

        var instance = new SceneGroupInstance(luaGroup, new Player());
        instance.setActiveSuiteId(1);

        var createSelf = new ScriptArgs(groupId, EventType.EVENT_GADGET_CREATE, 567001);
        assertTrue(ScriptLib.isSelfCreationRefresh(instance, 1, createSelf));

        // Switching to a different suite, refreshing from another group, or a non-member gadget stays allowed.
        assertFalse(ScriptLib.isSelfCreationRefresh(instance, 2, createSelf));
        assertFalse(ScriptLib.isSelfCreationRefresh(instance, 0, createSelf));
        assertFalse(
                ScriptLib.isSelfCreationRefresh(
                        instance, 1, new ScriptArgs(groupId + 1, EventType.EVENT_GADGET_CREATE, 567001)));
        assertFalse(
                ScriptLib.isSelfCreationRefresh(
                        instance, 1, new ScriptArgs(groupId, EventType.EVENT_GADGET_CREATE, 567004)));
        assertFalse(
                ScriptLib.isSelfCreationRefresh(
                        instance, 1, new ScriptArgs(groupId, EventType.EVENT_GROUP_REFRESH, 567001)));
    }
}
