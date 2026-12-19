package emu.grasscutter.command.commands;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.player.Player;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class GiveAllCatalogTest {
    private Map<Integer, ItemData> previous;

    @BeforeEach
    void isolate() {
        previous = new HashMap<>(GameData.getItemDataMap());
        GameData.getItemDataMap().clear();
    }

    @AfterEach
    void restore() {
        GameData.getItemDataMap().clear();
        GameData.getItemDataMap().putAll(previous);
    }

    @Test
    void allIncludesLowIdsBlacklistedDefinitionsArtifactsFurnitureAndTpsWeapons() {
        item(999, "ITEM_MATERIAL", false);
        item(100086, "ITEM_MATERIAL", false); // Former ILLEGAL_ITEMS exclusion.
        item(17001, "ITEM_WEAPON", false); // Outside the old 11100..16000 interval.
        item(11506, "ITEM_WEAPON", false); // Former ILLEGAL_WEAPONS exclusion.
        item(20001, "ITEM_RELIQUARY", false); // Never included before.
        item(360001, "ITEM_FURNITURE", false);
        item(224001, "ITEM_TPS_WEAPON", false);
        var result = plan(new Player(), 9999, 100, false, Set.of());
        var grouped = result.stream().collect(Collectors.groupingBy(GameItem::getItemId));
        assertEquals(Set.of(999, 100086, 17001, 11506, 20001, 360001, 224001), grouped.keySet());
        assertEquals(9999, grouped.get(999).getFirst().getCount());
        assertEquals(9999, grouped.get(360001).getFirst().getCount());
        assertEquals(5, grouped.get(20001).size());
        assertEquals(1, grouped.get(20001).getFirst().getLevel());
        assertEquals(100, grouped.get(17001).getFirst().getLevel());
        assertEquals(1, grouped.get(224001).size());
        assertEquals(1, grouped.get(224001).getFirst().getCount());
    }

    @Test
    void directUseItemsApplyOnceAndBeyondMaterialsAreNotGrantedTwice() {
        item(210001, "ITEM_MATERIAL", true);
        item(233, "ITEM_VIRTUAL", false);
        item(250001, "ITEM_MATERIAL", false);
        item(202, "ITEM_VIRTUAL", false);
        item(888001, "ITEM_DISPLAY", false);
        var result = plan(new Player(), 9999, 100, false, Set.of(233, 250001));
        assertEquals(List.of(202, 210001), result.stream().map(GameItem::getItemId).toList());
        assertEquals(9999, result.getFirst().getCount());
        assertEquals(1, result.getLast().getCount());
    }

    @Test
    void explicitArtifactLevelIsBoundedToItsOwnLevelRange() {
        item(20001, "ITEM_RELIQUARY", false);
        var result = plan(new Player(), 1, 100, true, Set.of());
        assertEquals(21, result.getFirst().getLevel());
        assertEquals(1, result.size());
    }

    @Test
    void ownedTpsWeaponIsNotGrantedAgain() {
        var data = item(224001, "ITEM_TPS_WEAPON", false);
        var player = new Player();
        player.getInventory().getItems().put(1L, new GameItem(data));
        assertTrue(plan(player, 9999, 100, false, Set.of()).isEmpty());
    }

    @Test
    void lowRarityArtifactsRespectTheirNativeMaximumLevel() {
        var data = new Gson().fromJson(
                "{id:20001,itemType:'ITEM_RELIQUARY',maxLevel:5}", ItemData.class);
        GameData.getItemDataMap().put(20001, data);
        assertEquals(5, plan(new Player(), 1, 100, true, Set.of()).getFirst().getLevel());
    }

    @Test
    void avatarCardsDoNotReapplyCharactersAlreadyHandledByGiveAllAvatars() {
        var data = new Gson().fromJson(
                "{id:1002,itemType:'ITEM_MATERIAL',materialType:'MATERIAL_AVATAR',"
                        + "useOnGain:true,itemUse:[{useOp:'ITEM_USE_GAIN_AVATAR',useParam:['10000002']}]}",
                ItemData.class);
        data.onLoad();
        GameData.getItemDataMap().put(1002, data);
        var player = new Player();
        player.getAvatars().getAvatars().put(10000002, null);
        assertTrue(plan(player, 9999, 100, false, Set.of()).isEmpty());
    }

    private List<GameItem> plan(Player player, int amount, int level, boolean levelGiven, Set<Integer> separate) {
        return GiveCommand.allInventoryItems(player, amount, level, levelGiven, 1, separate);
    }

    private ItemData item(int id, String type, boolean directUse) {
        var data = new Gson().fromJson(
                "{id:" + id + ",itemType:'" + type
                        + "',materialType:'MATERIAL_NONE',stackLimit:9999,useOnGain:" + directUse + "}",
                ItemData.class);
        GameData.getItemDataMap().put(id, data);
        return data;
    }
}
