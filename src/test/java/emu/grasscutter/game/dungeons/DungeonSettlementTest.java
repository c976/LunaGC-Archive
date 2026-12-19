package emu.grasscutter.game.dungeons;

import static emu.grasscutter.game.dungeons.dungeon_results.BaseDungeonResult.DungeonEndReason.*;
import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_FAIL_DUNGEON;
import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_FINISH_DUNGEON;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.config.ConfigGlobalCombat;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.game.dungeons.dungeon_results.BaseDungeonResult.DungeonEndReason;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.quest.QuestEventRecorder;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.scripts.SceneScriptManager;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class DungeonSettlementTest {
    private static final int DUNGEON = 991838;

    private final List<DungeonEndReason> settlements = new ArrayList<>();
    private ConfigGlobalCombat previousCombat;
    private RecordingPlayer player;
    private RecordingScripts scripts;
    private DungeonManager manager;

    @BeforeEach
    void setUp() {
        previousCombat = GameData.getConfigGlobalCombat();
        player = new RecordingPlayer();
        var scene = new SettlementScene(TestWorld.create(player));
        scene.getPlayers().add(player);
        player.setScene(scene);
        scripts = scene.scripts;
        var data =
                new Gson()
                        .fromJson(
                                "{\"id\":" + DUNGEON + ",\"type\":\"DUNGEON_NONE\"}",
                                DungeonData.class);
        manager = new DungeonManager(scene, data);
        scene.setDungeonManager(manager);
        scene.addDungeonSettleObserver((ignored, result) -> settlements.add(result));
    }

    @AfterEach
    void restoreCombatConfig() {
        GameData.setConfigGlobalCombat(previousCombat);
    }

    @Test
    void successCannotBeReplacedByFailureDuringTheSettleScript() {
        scripts.onSettle = manager::failDungeon;

        manager.finishDungeon();
        manager.failDungeon();
        manager.quitDungeon();
        manager.finishDungeon();

        assertTrue(manager.isEnded());
        assertEquals(List.of(COMPLETED), settlements);
        assertEquals(List.of(1), scripts.results);
        assertTrue(player.getPlayerProgress().getCompletedDungeons().contains(DUNGEON));
        assertEquals(List.of(QUEST_CONTENT_FINISH_DUNGEON), player.events.types());
    }

    @Test
    void quitAndFailureEachSettleOnceInTheirOwnRun() {
        scripts.onSettle = manager::failDungeon;

        manager.quitDungeon();
        manager.quitDungeon();
        manager.finishDungeon();
        assertTrue(manager.isEnded());
        assertEquals(List.of(QUIT), settlements);
        assertEquals(List.of(0), scripts.results);
        assertEquals(List.of(QUEST_CONTENT_FAIL_DUNGEON), player.events.types());

        manager.restartDungeon();
        assertFalse(manager.isEnded());
        scripts.onSettle = manager::finishDungeon;
        manager.failDungeon();
        manager.failDungeon();
        manager.quitDungeon();
        assertTrue(manager.isEnded());
        assertEquals(List.of(QUIT, FAILED), settlements);
        assertEquals(List.of(0, 0), scripts.results);
        assertEquals(
                List.of(QUEST_CONTENT_FAIL_DUNGEON, QUEST_CONTENT_FAIL_DUNGEON),
                player.events.types());
        assertFalse(player.getPlayerProgress().getCompletedDungeons().contains(DUNGEON));
    }

    private static final class RecordingPlayer extends Player {
        private final QuestEventRecorder events = new QuestEventRecorder(this);

        private RecordingPlayer() {
            setUid(991839);
            getPlayerProgress().setPlayer(this);
        }

        @Override
        public QuestManager getQuestManager() {
            return events.manager();
        }
    }

    private static final class SettlementScene extends TestWorld.TestScene {
        private final RecordingScripts scripts = new RecordingScripts(this);

        private SettlementScene(TestWorld world) {
            super(world, 991840, SceneType.SCENE_DUNGEON);
        }

        @Override
        public SceneScriptManager getScriptManager() {
            return scripts == null ? super.getScriptManager() : scripts;
        }
    }

    private static final class RecordingScripts extends SceneScriptManager {
        private final List<Integer> results = new ArrayList<>();
        private Runnable onSettle;

        private RecordingScripts(SettlementScene scene) {
            super(scene);
        }

        @Override
        public Future<?> callEvent(ScriptArgs args) {
            assertEquals(EventType.EVENT_DUNGEON_SETTLE, args.type);
            results.add(args.getParam1());
            var callback = onSettle;
            onSettle = null;
            if (callback != null) callback.run();
            return CompletableFuture.completedFuture(null);
        }
    }
}
