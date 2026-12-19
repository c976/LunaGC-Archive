package emu.grasscutter.game.icecreature;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.config.ConfigEntityGadget;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.utils.JsonUtils;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Missing lamp and pickaxe definitions in resource packs based on 7.1. */
public final class IceCreatureResources {
    private IceCreatureResources() {}

    private static final class Definitions {
        private static final JsonObject DATA = read();

        private static JsonObject read() {
            try (var stream =
                    IceCreatureResources.class.getResourceAsStream("7.2-supplement.json")) {
                if (stream == null)
                    throw new IllegalStateException("Missing Ice Creature 7.2 supplement");
                return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                        .getAsJsonObject();
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Cannot read Ice Creature 7.2 supplement", e);
            }
        }
    }

    static void supplementConfig(IceCreatureConfig config) {
        config.addMissingTypesAndAreas(
                Definitions.DATA.get("types"), Definitions.DATA.get("areas"));
    }

    /** Run after external resources load, including reloads, so existing definitions always win. */
    public static void loadMissingGadgets() {
        supplementGadgets(GameData.getGadgetDataMap(), GameData.getGadgetConfigData());
    }

    static void supplementGadgets(
            Map<Integer, GadgetData> gadgets, Map<String, ConfigEntityGadget> configs) {
        for (var row : Definitions.DATA.getAsJsonArray("gadgets")) {
            var gadget = JsonUtils.decode(row, GadgetData.class);
            gadgets.putIfAbsent(gadget.getId(), gadget);
        }
        Definitions.DATA
                .getAsJsonObject("gadgetConfigs")
                .entrySet()
                .forEach(entry ->
                        configs.computeIfAbsent(
                                entry.getKey(),
                                ignored ->
                                        JsonUtils.decode(
                                                entry.getValue(), ConfigEntityGadget.class)));
    }
}
