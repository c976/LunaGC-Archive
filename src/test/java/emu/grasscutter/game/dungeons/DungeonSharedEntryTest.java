package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.game.world.TestWorld.TestScene;
import emu.grasscutter.scripts.ScriptLoader;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class DungeonSharedEntryTest {
    private static final int DUNGEON = 991832;
    private static final int SCENE = 991833;

    @BeforeAll
    static void initScripts() throws Exception {
        ScriptLoader.init();
    }

    @Test
    void secondParticipantJoinsTheRunWithoutReplacingItsManagerOrObserver() {
        var dungeon =
                new Gson()
                        .fromJson(
                                "{id:" + DUNGEON + ",sceneId:" + SCENE + "}",
                                TestDungeonData.class);
        var previousDungeon = GameData.getDungeonDataMap().put(DUNGEON, dungeon);
        var previousScene =
                GameData.getSceneDataMap()
                        .put(SCENE, TestWorld.sceneData(SCENE, SceneType.SCENE_DUNGEON));
        var previousCombat = GameData.getConfigGlobalCombat();
        try {
            var host = new Player();
            host.setUid(991834);
            var guest = new Player();
            guest.setUid(991835);
            var world = TestWorld.create(host);
            guest.setWorld(world);
            world.getPlayers().add(guest);

            var origin = new TestScene(world, 3, SceneType.SCENE_WORLD);
            var destination = new TestScene(world, SCENE, SceneType.SCENE_DUNGEON);
            for (var player : List.of(host, guest)) {
                origin.getPlayers().add(player);
                player.setScene(origin);
                player.setSceneId(origin.getId());
            }
            world.transferResult = true;
            world.transferEffect =
                    (player, properties) -> {
                        origin.getPlayers().remove(player);
                        destination.getPlayers().add(player);
                        player.setScene(destination);
                        player.setSceneId(properties.getSceneId());
                    };
            var system = new DungeonSystem(null);

            assertTrue(system.enterDungeon(host, 57, DUNGEON, true));
            var manager = destination.getDungeonManager();
            assertNotNull(manager);
            assertEquals(1, destination.getDungeonSettleListeners().size());
            String claimId = manager.getClaimOperationId();

            assertTrue(system.enterDungeon(guest, 57, DUNGEON, true));
            assertEquals(List.of(host, guest), destination.getPlayers());
            assertSame(manager, destination.getDungeonManager());
            assertEquals(claimId, destination.getDungeonManager().getClaimOperationId());
            assertEquals(1, destination.getDungeonSettleListeners().size());
        } finally {
            if (previousDungeon == null) GameData.getDungeonDataMap().remove(DUNGEON);
            else GameData.getDungeonDataMap().put(DUNGEON, previousDungeon);
            if (previousScene == null) GameData.getSceneDataMap().remove(SCENE);
            else GameData.getSceneDataMap().put(SCENE, previousScene);
            GameData.setConfigGlobalCombat(previousCombat);
        }
    }

    private static final class TestDungeonData extends DungeonData {
        @Override
        public Position getStartPosition() {
            return new Position();
        }

        @Override
        public Position getStartRotation() {
            return new Position();
        }
    }
}
