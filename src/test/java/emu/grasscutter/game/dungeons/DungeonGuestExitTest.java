package emu.grasscutter.game.dungeons;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_FAIL_DUNGEON;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.config.ConfigGlobalCombat;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.dungeons.dungeon_results.BaseDungeonResult.DungeonEndReason;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.QuestEventRecorder;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.scripts.ScriptLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class DungeonGuestExitTest {
    private static final int DUNGEON_ID = 991836;
    private static final int SCENE_ID = 991837;
    private static final int ORIGIN_SCENE_ID = 991841;
    private ConfigGlobalCombat previousCombatConfig;
    private SceneData previousOrigin;
    private RecordingPlayer host;
    private RecordingPlayer guest;
    private TestWorld world;
    private TestWorld.TestScene scene;
    private DungeonManager manager;
    private DungeonSystem dungeons;
    private final List<DungeonEndReason> settlements = new ArrayList<>();

    @BeforeAll
    static void initScripts() throws Exception {
        ScriptLoader.init();
    }

    @BeforeEach
    void setUp() {
        previousCombatConfig = GameData.getConfigGlobalCombat();
        previousOrigin =
                GameData.getSceneDataMap()
                        .put(
                                ORIGIN_SCENE_ID,
                                TestWorld.sceneData(ORIGIN_SCENE_ID, SceneType.SCENE_WORLD));
        host = new RecordingPlayer(991838);
        guest = new RecordingPlayer(991839);
        world = TestWorld.create(host);
        guest.setWorld(world);
        world.getPlayers().add(guest);
        scene = new TestWorld.TestScene(world, SCENE_ID, SceneType.SCENE_DUNGEON);
        scene.setPrevScene(ORIGIN_SCENE_ID);
        var data =
                new Gson()
                        .fromJson(
                                "{id:%d,sceneId:%d,type:'DUNGEON_PLOT'}"
                                        .formatted(DUNGEON_ID, SCENE_ID),
                                DungeonData.class);
        manager = new DungeonManager(scene, data);
        scene.setDungeonManager(manager);
        scene.addDungeonSettleObserver((run, reason) -> settlements.add(reason));
        for (var player : List.of(host, guest)) {
            scene.getPlayers().add(player);
            player.setScene(scene);
            player.setSceneId(SCENE_ID);
            player.getTeamManager().getActiveTeam().add(new EntityAvatar(scene, new Avatar()));
        }
        world.transferResult = true;
        world.transferEffect =
                (player, properties) -> {
                    scene.getPlayers().remove(player);
                    player.setScene(null);
                    player.setSceneId(properties.getSceneId());
                };
        dungeons = new DungeonSystem(null);
    }

    @AfterEach
    void restoreCombatConfig() {
        GameData.setConfigGlobalCombat(previousCombatConfig);
        if (previousOrigin == null) GameData.getSceneDataMap().remove(ORIGIN_SCENE_ID);
        else GameData.getSceneDataMap().put(ORIGIN_SCENE_ID, previousOrigin);
    }

    @Test
    void guestExitsWithoutEndingTheHostsRunAndLastPlayerCanStillQuit() throws Exception {
        leave(guest);

        assertEquals(List.of(host), scene.getPlayers());
        assertEquals(List.of(QUEST_CONTENT_FAIL_DUNGEON), guest.events.types());
        assertEquals(List.of(DUNGEON_ID), guest.events.firstParams());
        assertTrue(host.events.types().isEmpty());
        assertTrue(settlements.isEmpty());
        assertFalse(manager.isEnded());

        leave(host);
        assertEquals(List.of(DungeonEndReason.QUIT), settlements);
        assertEquals(List.of(QUEST_CONTENT_FAIL_DUNGEON), host.events.types());
        assertEquals(List.of(QUEST_CONTENT_FAIL_DUNGEON), guest.events.types());
    }

    @Test
    void hostAbortStillEndsTheSharedRun() throws Exception {
        leave(host);

        assertEquals(List.of(guest), scene.getPlayers());
        assertEquals(List.of(DungeonEndReason.QUIT), settlements);
        assertEquals(List.of(QUEST_CONTENT_FAIL_DUNGEON), host.events.types());
        assertEquals(List.of(QUEST_CONTENT_FAIL_DUNGEON), guest.events.types());
        assertTrue(manager.isEnded());
    }

    @Test
    void leavingAScriptSettledDungeonDoesNotFailTheGuestsQuest() throws Exception {
        manager.endDungeon(DungeonEndReason.COMPLETED);
        leave(guest);

        assertTrue(guest.events.types().isEmpty());
        assertTrue(host.events.types().isEmpty());
        assertEquals(List.of(DungeonEndReason.COMPLETED), settlements);
    }

    private void leave(RecordingPlayer player) throws Exception {
        world.transfers.clear();
        dungeons.exitDungeon(player);
        player.getQueuedTeleport().get(5, TimeUnit.SECONDS);
        assertEquals(1, world.transfers.size());
        assertEquals(ORIGIN_SCENE_ID, world.transfers.getFirst().getSceneId());
    }

    private static final class RecordingPlayer extends Player {
        private final QuestEventRecorder events = new QuestEventRecorder(this);
        private final TeamManager team = new TeamManager(this);

        RecordingPlayer(int uid) {
            setUid(uid);
        }

        @Override
        public QuestManager getQuestManager() {
            return events.manager();
        }

        @Override
        public TeamManager getTeamManager() {
            return team;
        }

        @Override
        public void sendPacket(BasePacket packet) {}
    }
}
