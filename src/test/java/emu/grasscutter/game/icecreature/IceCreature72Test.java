package emu.grasscutter.game.icecreature;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import emu.grasscutter.config.ConfigContainer.GameOptions.IceCreatureOptions;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.config.ConfigEntityGadget;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.proto.IceCreatureSetTypeGadgetReqOuterClass.IceCreatureSetTypeGadgetReq;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class IceCreature72Test {
    @Test
    void bothSupplementedGadgetsCanCreateLiveEntities() {
        var gadgets = new HashMap<Integer, GadgetData>();
        var configs = new HashMap<String, ConfigEntityGadget>();
        IceCreatureResources.supplementGadgets(gadgets, configs);
        var previousGadgets = new HashMap<Integer, GadgetData>();
        var previousConfigs = new HashMap<String, ConfigEntityGadget>();
        gadgets.forEach((id, data) ->
                previousGadgets.put(id, GameData.getGadgetDataMap().put((int) id, data)));
        configs.forEach((name, data) ->
                previousConfigs.put(name, GameData.getGadgetConfigData().put(name, data)));
        var previousCombat = GameData.getConfigGlobalCombat();
        try {
            var player = new TestWorld.TestPlayer();
            var scene = new TestWorld.TestScene(TestWorld.create(player), 3, SceneType.SCENE_WORLD);
            for (int id : List.of(73154002, 73151004)) {
                var entity =
                        new EntityGadget(
                                scene, id, new Position(), new Position(), null, 5001, 0, false);
                assertEquals(id, entity.getGadgetId());
                assertNotNull(entity.getConfigGadget());
                assertTrue(entity.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) > 0);
                assertEquals(
                        Float.POSITIVE_INFINITY,
                        entity.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            }
        } finally {
            previousGadgets.forEach((id, data) -> {
                if (data == null) GameData.getGadgetDataMap().remove((int) id);
                else GameData.getGadgetDataMap().put((int) id, data);
            });
            previousConfigs.forEach((name, data) -> {
                if (data == null) GameData.getGadgetConfigData().remove(name);
                else GameData.getGadgetConfigData().put(name, data);
            });
            GameData.setConfigGlobalCombat(previousCombat);
        }
    }

    @Test
    void full72TablesReadCostsAreaLimitsAndSkinTypes() {
        var config = new IceCreatureConfig();
        config.parseTypes(
                JsonParser.parseString(
                        """
                        [{"id":6,"order":12,"INIAMHDFIDE":25,"gadgetIdList":[73154002]},
                        {"id":7,"order":13,"INIAMHDFIDE":25,"gadgetIdList":[73151004]}]
                        """));
        config.parseAreas(
                JsonParser.parseString(
                        """
                        [{"areaId":55,"JLLJNEOBNGP":6,"maxNum":3},
                        {"areaId":60,"JLLJNEOBNGP":6,"maxNum":5},
                        {"areaId":60,"JLLJNEOBNGP":7,"maxNum":3}]
                        """));
        config.parseSkins(JsonParser.parseString("[{\"gadgetId\":73174007,\"JLLJNEOBNGP\":20}]"));
        config.parseMisc(JsonParser.parseString("[{\"sceneIdList\":[3,51327,20382]}]"));
        assertEquals(6, config.typeOf(73154002));
        assertEquals(7, config.typeOf(73151004));
        assertEquals(25, config.costOf(6));
        assertEquals(25, config.costOf(7));
        assertEquals(20, config.typeOf(73174007));
        assertEquals(3, config.maxInArea(55, 6));
        assertEquals(5, config.maxInArea(60, 6));
        assertEquals(3, config.maxInArea(60, 7));
        assertTrue(config.isBuildScene(51327));
        assertFalse(config.isBuildScene(5));
    }

    @Test
    void legacyResourcesOfferBothNewTypesAndAcceptTheirSelections() {
        var config = new IceCreatureConfig();
        config.parseTypes(
                JsonParser.parseString(
                        """
                        [{"id":2,"order":1,"EIJNPJAALDL":20,"gadgetIdList":[73094010,73190019]},
                        {"id":99,"gadgetIdList":[70000000]}]
                        """));
        IceCreatureResources.supplementConfig(config);
        IceCreatureResources.supplementConfig(config);
        var player = new Player();
        var data = IceCreatureSystem.data(player, config);
        assertEquals(
                List.of(2, 6, 7),
                data.getTypeGadgetListList().stream().map(v -> v.getType()).toList());
        assertEquals(
                List.of(73094010, 73151004, 73154002, 73190019),
                data.getUnlockedGadgetIdListList());
        assertEquals(20, config.costOf(2));
        for (int area = 55; area <= 61; area++) {
            assertEquals(area >= 60 ? 5 : 3, config.maxInArea(area, 6));
            assertEquals(3, config.maxInArea(area, 7));
        }
        for (var entry : Map.of(6, 73154002, 7, 73151004).entrySet()) {
            assertTrue(
                    IceCreatureSystem.setTypeGadget(
                            player,
                            IceCreatureSetTypeGadgetReq.newBuilder()
                                    .setType(entry.getKey())
                                    .setGadgetId(entry.getValue())
                                    .build(),
                            config));
            assertEquals(entry.getValue(), player.getIceCreatureTypeGadgets().get(entry.getKey()));
        }
    }

    @Test
    void supplementPreservesResourcePackOverridesIncludingZeroLimitsAndCosts() {
        var config = new IceCreatureConfig();
        config.parseTypes(
                JsonParser.parseString(
                        """
                        [{"id":6,"order":12,"INIAMHDFIDE":0,"gadgetIdList":[73154002]}]
                        """));
        config.parseAreas(
                JsonParser.parseString("[{\"areaId\":55,\"JLLJNEOBNGP\":6,\"maxNum\":0}]"));
        IceCreatureResources.supplementConfig(config);
        assertEquals(0, config.costOf(6));
        assertEquals(0, config.maxInArea(55, 6));
        assertEquals(3, config.maxInArea(56, 6));
        assertEquals(25, config.costOf(7));
    }

    @Test
    void maximumPolicyCoversEveryKnownTypeWithoutIntegerOverflowOrMaterialExhaustion() {
        var options = new IceCreatureOptions();
        options.areaLimitOverride = Integer.MAX_VALUE;
        options.unlimitedMaterial = true;
        var config = new IceCreatureConfig(options);
        config.parseTypes(
                JsonParser.parseString(
                        """
                        [{"id":2,"order":1,"EIJNPJAALDL":20,"gadgetIdList":[73094010]},
                        {"id":20,"order":8,"EIJNPJAALDL":50,"gadgetIdList":[73174002]}]
                        """));
        IceCreatureResources.supplementConfig(config);
        for (int area = 55; area <= 61; area++) {
            for (int type : List.of(2, 6, 7, 20))
                assertEquals(2147483647, config.maxInArea(area, type));
        }
        assertEquals(0, config.maxInArea(55, 999));
        assertEquals(0, config.maxInArea(1, 6));
        var standing = new IceCreatureRecord();
        standing.setCost(400);
        assertEquals(400f, IceCreatureSystem.materialLeft(config, List.of(standing)));
        options.unlimitedMaterial = false;
        assertEquals(0f, IceCreatureSystem.materialLeft(config, List.of(standing)));
        options.areaLimitOverride = 0;
        assertEquals(3, config.maxInArea(55, 6));
    }

    @Test
    void newGadgetsHaveAbilitiesTypeValuesAndCombatAndExistingDefinitionsWin() {
        var gadgets = new HashMap<Integer, GadgetData>();
        var configs = new HashMap<String, ConfigEntityGadget>();
        IceCreatureResources.supplementGadgets(gadgets, configs);
        assertEquals(2, gadgets.size());
        for (var entry : Map.of(73154002, 6, 73151004, 7).entrySet()) {
            var gadget = gadgets.get(entry.getKey());
            assertNotNull(gadget.getType());
            var config = configs.get(gadget.getJsonName());
            assertNotNull(config);
            assertTrue(
                    config.getAbilities().stream()
                            .anyMatch(a -> gadget.getJsonName().equals(a.getAbilityName())));
            assertEquals(
                    entry.getValue().floatValue(),
                    config.getGlobalValue()
                            .getInitServerGlobalValues()
                            .get("SGV_IceCreature_Type"));
            assertTrue(config.getCombat().getProperty().getHP() > 0);
            assertEquals(1f, config.getCombat().getDie().getDieEndTime());
        }
        var customGadget = new GadgetData();
        var customConfig = new ConfigEntityGadget();
        String name = gadgets.get(73154002).getJsonName();
        gadgets.put(73154002, customGadget);
        configs.put(name, customConfig);
        IceCreatureResources.supplementGadgets(gadgets, configs);
        assertSame(customGadget, gadgets.get(73154002));
        assertSame(customConfig, configs.get(name));
    }
}
