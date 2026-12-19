package emu.grasscutter.game.dungeons;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_ENTER_DUNGEON;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.config.ConfigGlobalCombat;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.QuestEventRecorder;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.world.TestWorld;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class DungeonPlayerReadyTest {
    private static final int DUNGEON = 991674;
    private static final int SCENE = 991675;
    private ConfigGlobalCombat previousCombat;
    private RecordingPlayer host;
    private RecordingPlayer guest;
    private TimedScene scene;
    private DungeonData data;
    private DungeonManager manager;

    @BeforeEach
    void setUp() {
        previousCombat = GameData.getConfigGlobalCombat();
        host = new RecordingPlayer(991676);
        guest = new RecordingPlayer(991677);
        var world = TestWorld.create(host);
        guest.setWorld(world);
        world.getPlayers().add(guest);
        scene = new TimedScene(world);
        data =
                new Gson()
                        .fromJson(
                                "{\"id\":" + DUNGEON + ",\"sceneId\":" + SCENE + "}",
                                DungeonData.class);
        manager = new DungeonManager(scene, data);
        scene.setDungeonManager(manager);
        attach(host, 1770);
        attach(guest, 1771);
    }

    @AfterEach
    void restoreCombatConfig() {
        GameData.setConfigGlobalCombat(previousCombat);
    }

    @Test
    void lateGuestAndDuplicateLoadKeepTheOriginalStartAndOnlyNotifyTheEntrant() {
        host.setSceneLoadState(SceneLoadState.LOADED);
        manager.onPlayerLoaded(host);
        assertEquals(0, manager.getStartSceneTime());
        assertEquals(List.of(QUEST_CONTENT_ENTER_DUNGEON), host.events.types());
        assertEquals(List.of(DUNGEON), host.events.firstParams());
        assertTrue(guest.events.types().isEmpty());

        scene.seconds = 12;
        manager.onPlayerLoaded(host);
        manager.onPlayerLoaded(guest);
        assertTrue(guest.events.types().isEmpty());

        guest.setSceneLoadState(SceneLoadState.LOADED);
        manager.onPlayerLoaded(guest);
        assertEquals(0, manager.getStartSceneTime());
        assertEquals(List.of(QUEST_CONTENT_ENTER_DUNGEON), host.events.types());
        assertEquals(List.of(QUEST_CONTENT_ENTER_DUNGEON), guest.events.types());
        assertEquals(List.of(DUNGEON), guest.events.firstParams());
    }

    @Test
    void newEntryTokenCanNotifyTheSamePlayerAndAFreshRunGetsItsOwnStart() {
        scene.seconds = 4;
        host.setSceneLoadState(SceneLoadState.LOADED);
        manager.onPlayerLoaded(host);
        assertEquals(4, manager.getStartSceneTime());

        scene.seconds = 9;
        host.setEnterSceneToken(1880);
        host.setSceneLoadState(SceneLoadState.LOADING);
        manager.onPlayerLoaded(host);
        assertEquals(List.of(DUNGEON), host.events.firstParams());

        host.setSceneLoadState(SceneLoadState.LOADED);
        manager.onPlayerLoaded(host);
        assertEquals(List.of(DUNGEON, DUNGEON), host.events.firstParams());
        assertEquals(4, manager.getStartSceneTime());

        var nextRun = new DungeonManager(scene, data);
        scene.setDungeonManager(nextRun);
        nextRun.onPlayerLoaded(host);
        assertEquals(9, nextRun.getStartSceneTime());
        assertEquals(List.of(DUNGEON, DUNGEON, DUNGEON), host.events.firstParams());
    }

    private void attach(Player player, int token) {
        player.setScene(scene);
        player.setSceneId(SCENE);
        player.setEnterSceneToken(token);
        player.setSceneLoadState(SceneLoadState.LOADING);
        scene.getPlayers().add(player);
    }

    private static final class RecordingPlayer extends Player {
        private final QuestEventRecorder events = new QuestEventRecorder(this);

        RecordingPlayer(int uid) {
            setUid(uid);
        }

        @Override
        public QuestManager getQuestManager() {
            return events.manager();
        }
    }

    private static final class TimedScene extends TestWorld.TestScene {
        int seconds;

        TimedScene(TestWorld world) {
            super(world, SCENE, SceneType.SCENE_DUNGEON);
        }

        @Override
        public int getSceneTimeSeconds() {
            return seconds;
        }
    }
}
