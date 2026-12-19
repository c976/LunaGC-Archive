package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.config.ConfigGlobalCombat;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.utils.JsonUtils;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class DungeonEntryOriginTest {
    private static final int HOST_ORIGIN = 991845;
    private static final int GUEST_ORIGIN = 991846;
    private static final int CHAMBER = 991847;
    private static final int DUNGEON = 991848;
    private static final int OTHER_DUNGEON = 991849;
    private static final int HOST_POINT = 42;
    private static final int GUEST_POINT = 56;
    private static final Position GUEST_POSITION = new Position(6, 7, 8);
    private final Map<Integer, SceneData> previousScenes = new HashMap<>();
    private final Map<Integer, DungeonData> previousDungeons = new HashMap<>();
    private ConfigGlobalCombat previousCombat;
    private EntryPlayer host;
    private EntryPlayer guest;
    private Scene chamber;
    private DungeonSystem dungeons;

    @BeforeAll
    static void initScripts() throws Exception {
        ScriptLoader.init();
    }

    @BeforeEach
    void setUp() throws Exception {
        previousCombat = GameData.getConfigGlobalCombat();
        host = new EntryPlayer(991843);
        guest = new EntryPlayer(991844);
        var world = TestWorld.create(host);
        // This fixture follows real World transfer rather than the TestWorld simulated transfer.
        var scenes = World.class.getDeclaredField("scenes");
        scenes.setAccessible(true);
        scenes.set(world, Int2ObjectMaps.synchronize(new Int2ObjectOpenHashMap<Scene>()));
        world.getPlayers().add(guest);
        guest.setWorld(world);

        var hostOrigin = createScene(world, HOST_ORIGIN, SceneType.SCENE_WORLD);
        var guestOrigin = createScene(world, GUEST_ORIGIN, SceneType.SCENE_WORLD);
        chamber = createScene(world, CHAMBER, SceneType.SCENE_DUNGEON);
        hostOrigin.addPlayer(host);
        guest.getPosition().set(GUEST_POSITION);
        guestOrigin.addPlayer(guest);
        // World transfers carry forward this value before DungeonSystem sees the destination.
        guestOrigin.setPrevScenePoint(99);

        for (int id : new int[] {DUNGEON, OTHER_DUNGEON}) {
            var data =
                    JsonUtils.decode(
                            "{id:%d,sceneId:%d}".formatted(id, CHAMBER), EntryDungeonData.class);
            previousDungeons.put(id, GameData.getDungeonDataMap().put(id, data));
        }
        dungeons = new DungeonSystem(null);
    }

    @AfterEach
    void restoreResources() {
        previousScenes.forEach((id, previous) -> {
            if (previous == null) GameData.getSceneDataMap().remove(id.intValue());
            else GameData.getSceneDataMap().put(id.intValue(), previous);
        });
        previousDungeons.forEach((id, previous) -> {
            if (previous == null) GameData.getDungeonDataMap().remove(id.intValue());
            else GameData.getDungeonDataMap().put(id.intValue(), previous);
        });
        GameData.setConfigGlobalCombat(previousCombat);
    }

    @Test
    void joiningTheSameDungeonKeepsTheSharedReturnPointAndTheGuestsOwnOrigin() {
        assertTrue(dungeons.enterDungeon(host, HOST_POINT, DUNGEON, true));
        assertSame(chamber, host.getScene());
        assertEquals(HOST_ORIGIN, chamber.getPrevScene());
        assertEquals(HOST_POINT, chamber.getPrevScenePoint());

        assertTrue(dungeons.enterDungeon(guest, GUEST_POINT, DUNGEON, true));
        assertSame(chamber, guest.getScene());
        assertEquals(HOST_ORIGIN, chamber.getPrevScene());
        assertEquals(HOST_POINT, chamber.getPrevScenePoint());
        assertEquals(GUEST_ORIGIN, guest.getPrevSceneForDungeon());
        assertEquals(GUEST_POSITION.getX(), guest.getPrevPosForDungeon().getX());
        assertEquals(GUEST_POSITION.getY(), guest.getPrevPosForDungeon().getY());
        assertEquals(GUEST_POSITION.getZ(), guest.getPrevPosForDungeon().getZ());
    }

    @Test
    void anotherDungeonConfigurationCanSetItsOwnReturnPoint() {
        assertTrue(dungeons.enterDungeon(host, HOST_POINT, DUNGEON, true));
        assertTrue(dungeons.enterDungeon(guest, GUEST_POINT, OTHER_DUNGEON, true));

        assertSame(chamber, guest.getScene());
        assertEquals(OTHER_DUNGEON, chamber.getDungeonManager().getDungeonData().getId());
        assertEquals(GUEST_ORIGIN, chamber.getPrevScene());
        assertEquals(GUEST_POINT, chamber.getPrevScenePoint());
    }

    private Scene createScene(TestWorld world, int id, SceneType type) {
        var scene = new TestWorld.TestScene(world, id, type);
        previousScenes.put(id, GameData.getSceneDataMap().put(id, scene.getSceneData()));
        world.registerScene(scene);
        return scene;
    }

    private static final class EntryPlayer extends Player {
        private final TeamManager team = new TeamManager(this);

        private EntryPlayer(int uid) {
            setUid(uid);
        }

        @Override
        public TeamManager getTeamManager() {
            return team;
        }

        @Override
        public void sendPacket(BasePacket packet) {}
    }

    private static final class EntryDungeonData extends DungeonData {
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
