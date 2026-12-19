package emu.grasscutter.game.home;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.HomeworldDefaultSaveData;
import emu.grasscutter.data.excels.HomeWorldLevelData;
import emu.grasscutter.game.player.Player;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class HomeMapUnlocksTest {
    private static final Gson GSON = new Gson();
    private final Map<Integer, HomeWorldLevelData> previousLevels = new HashMap<>();
    private final Map<Integer, HomeworldDefaultSaveData> previousLayouts = new HashMap<>();
    private Player player;
    private GameHome home;

    @BeforeEach
    void setUp() {
        previousLevels.putAll(GameData.getHomeWorldLevelDataMap());
        previousLayouts.putAll(GameData.getHomeworldDefaultSaveData());
        GameData.getHomeWorldLevelDataMap().clear();
        GameData.getHomeworldDefaultSaveData().clear();
        for (var json :
                List.of(
                        "{level:1,outdoorUnlockBlockCount:1}",
                        "{level:9,outdoorUnlockBlockCount:4}",
                        "{level:10,outdoorUnlockBlockCount:4}")) {
            var level = GSON.fromJson(json, HomeWorldLevelData.class);
            GameData.getHomeWorldLevelDataMap().put(level.getLevel(), level);
        }
        player = new Player();
        player.setRealmList(Set.of(1, 4));
        player.setCurrentRealmId(4);
        home = GameHome.create(991805);
    }

    @AfterEach
    void restore() {
        GameData.getHomeWorldLevelDataMap().clear();
        GameData.getHomeWorldLevelDataMap().putAll(previousLevels);
        GameData.getHomeworldDefaultSaveData().clear();
        GameData.getHomeworldDefaultSaveData().putAll(previousLayouts);
    }

    @Test
    void unlocksOwnedRealmBlocksAndTheRequiredTrustLevelWithoutChangingArrangements() {
        var first = layout(2001);
        var current = layout(2004);
        var unowned = layout(2002);
        var furniture =
                new ArrayList<>(List.of(GSON.fromJson("{guid:17}", HomeFurnitureItem.class)));
        first.getBlockItems().get(1).setDeployFurnitureList(furniture);
        player.getHomeRewardedLevels().add(1);

        assertTrue(HomeMapUnlocks.apply(player, home));
        assertEquals(9, home.getLevel());
        assertTrue(first.getBlockItems().values().stream().allMatch(HomeBlockItem::isUnlocked));
        assertTrue(current.getBlockItems().values().stream().allMatch(HomeBlockItem::isUnlocked));
        assertTrue(unowned.getBlockItems().values().stream().noneMatch(HomeBlockItem::isUnlocked));
        assertSame(furniture, first.getBlockItems().get(1).getDeployFurnitureList());
        assertEquals(1, furniture.size());
        assertEquals(Set.of(1, 4), player.getRealmList());
        assertEquals(Set.of(1), player.getHomeRewardedLevels());
        assertEquals(4, player.getCurrentRealmId());
        assertTrue(current.getBlockItems().get(1).toProto().getIsUnlocked());
    }

    @Test
    void doesNotDowngradeAHigherTrustLevelOrResetItsExperience() {
        layout(2004);
        home.setLevel(10);
        home.setExp(123);
        assertTrue(HomeMapUnlocks.apply(player, home));
        assertEquals(10, home.getLevel());
        assertEquals(123, home.getExp());
    }

    @Test
    void missingTrustResourcesDoNotChangeLevelOrUnlockBlocks() {
        var current = layout(2004);
        GameData.getHomeWorldLevelDataMap().clear();
        assertFalse(HomeMapUnlocks.apply(player, home));
        assertEquals(1, home.getLevel());
        assertFalse(current.getBlockItems().get(1).isUnlocked());
    }

    @Test
    void missingLayoutResourcesDoNotFabricateAnotherRealmsMap() {
        assertFalse(HomeMapUnlocks.apply(player, home));
        assertTrue(home.getSceneMap().isEmpty());
        assertEquals(1, home.getLevel());
    }

    @Test
    void anExistingSelectedRealmRepairsAMissingRealmList() {
        layout(2004);
        player.setRealmList(null);
        assertTrue(HomeMapUnlocks.apply(player, home));
        assertEquals(Set.of(4), player.getRealmList());
    }

    @Test
    void theSelectedRealmRemainsAvailableIfAnOlderSaveOmittedItFromTheList() {
        layout(2004);
        player.setRealmList(Set.of(1));
        assertTrue(HomeMapUnlocks.apply(player, home));
        assertEquals(Set.of(1, 4), player.getRealmList());
    }

    @Test
    void buildsMissingOwnedLayoutsFromTheirOwnDefaultResources() {
        GameData.getHomeworldDefaultSaveData()
                .put(
                        2004,
                        GSON.fromJson(
                                """
                                {homeBlockLists:[{blockId:1,furnitures:[]},{blockId:2},{blockId:3},{blockId:4}],
                                 bornPos:{x:10,y:20,z:30}}
                                """,
                                HomeworldDefaultSaveData.class));
        assertTrue(HomeMapUnlocks.apply(player, home));
        var created = home.getSceneMap().get(2004);
        assertEquals(Set.of(1, 2, 3, 4), created.getBlockItems().keySet());
        assertTrue(created.getBlockItems().values().stream().allMatch(HomeBlockItem::isUnlocked));
        assertEquals(10f, created.getBornPos().getX());
        assertFalse(home.getSceneMap().containsKey(2001));
    }

    @Test
    void aPlayerWithoutAHomeDoesNotTriggerHomeCreationOrSaving() {
        assertFalse(HomeMapUnlocks.unlock(new Player()));
    }

    private HomeSceneItem layout(int id) {
        var blocks = new HashMap<Integer, HomeBlockItem>();
        for (int block = 1; block <= 4; block++) {
            var item = HomeBlockItem.of().blockId(block).unlocked(false).build();
            item.reassignIfNull();
            blocks.put(block, item);
        }
        var layout = HomeSceneItem.of().sceneId(id).blockItems(blocks).build();
        home.getSceneMap().put(id, layout);
        return layout;
    }
}
