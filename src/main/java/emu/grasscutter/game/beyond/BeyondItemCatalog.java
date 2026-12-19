package emu.grasscutter.game.beyond;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.utils.FileUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

/** The Beyond item domain is separate from the Teyvat inventory and editor-only UGC materials. */
public final class BeyondItemCatalog {
    private BeyondItemCatalog() {}

    public record Use(String operation, List<Integer> parameters) {}

    public record Item(int id, String type, int stackLimit, boolean useOnGain, List<Use> uses) {
        public int inventoryStackLimit() {
            return emu.grasscutter.config.Configuration.INVENTORY_LIMITS.stackLimit(stackLimit);
        }
    }

    public record Costume(int id, Set<String> bodies, boolean clothing) {}

    public record Data(
            Map<Integer, Item> items,
            Map<Integer, Costume> costumes,
            Map<Integer, List<Integer>> suits,
            Set<Integer> currencies,
            Set<Integer> ordinaryMaterials) {}

    private static final class Loaded {
        static final Data DATA = load();
    }

    public static Data data() {
        return Loaded.DATA;
    }

    static JsonArray table(String name) throws IOException {
        try (var reader = Files.newBufferedReader(FileUtils.getExcelPath(name))) {
            return JsonParser.parseReader(reader).getAsJsonArray();
        }
    }

    private static int integer(JsonObject row, String key, int fallback) {
        return row.has(key) ? row.get(key).getAsInt() : fallback;
    }

    private static Data load() {
        try {
            var items = new TreeMap<Integer, Item>();
            for (var value : table("BydMaterialExcelConfigData.json")) {
                var row = value.getAsJsonObject();
                int id = row.get("id").getAsInt();
                var uses = new ArrayList<Use>();
                if (row.has("itemUse"))
                    for (var element : row.getAsJsonArray("itemUse")) {
                        var use = element.getAsJsonObject();
                        if (!use.has("useOp")) continue;
                        var parameters = new ArrayList<Integer>();
                        if (use.has("useParam"))
                            for (var parameter : use.getAsJsonArray("useParam")) {
                                var text = parameter.getAsString();
                                if (text.matches("[0-9]+")) parameters.add(Integer.parseInt(text));
                            }
                        uses.add(new Use(use.get("useOp").getAsString(), List.copyOf(parameters)));
                    }
                items.put(
                        id,
                        new Item(
                                id,
                                row.has("bydMaterialType")
                                        ? row.get("bydMaterialType").getAsString()
                                        : "",
                                Math.max(1, integer(row, "stackLimit", 1)),
                                row.has("useOnGain") && row.get("useOnGain").getAsBoolean(),
                                List.copyOf(uses)));
            }
            var clothingSlots = new HashSet<String>();
            for (var value : table("BeyondCostumeUISlotEntryExcelConfigData.json")) {
                var row = value.getAsJsonObject();
                if (row.has("KLGIDMBANOI")
                        && row.has("LOPKMKDOKMM")
                        && "Costume".equals(row.get("LOPKMKDOKMM").getAsString()))
                    clothingSlots.add(row.get("KLGIDMBANOI").getAsString());
            }
            var costumes = new HashMap<Integer, Costume>();
            for (var value : table("BeyondCostumeExcelConfigData.json")) {
                var row = value.getAsJsonObject();
                var bodies = new HashSet<String>();
                if (row.has("JKOKOGCFAKF"))
                    for (var body : row.getAsJsonArray("JKOKOGCFAKF"))
                        bodies.add(body.getAsString());
                boolean clothing = false;
                if (row.has("NIHIONHKJFH"))
                    for (var element : row.getAsJsonArray("NIHIONHKJFH")) {
                        var slots = element.getAsJsonObject();
                        if (!slots.has("NIGAGANHPHI")) continue;
                        for (var slot : slots.getAsJsonArray("NIGAGANHPHI"))
                            if (clothingSlots.contains(slot.getAsString())) clothing = true;
                    }
                int id = row.get("costumeId").getAsInt();
                costumes.put(id, new Costume(id, Set.copyOf(bodies), clothing));
            }
            var suits = new HashMap<Integer, List<Integer>>();
            for (var value : table("BeyondCostumeSuitExcelConfigData.json")) {
                var row = value.getAsJsonObject();
                var pieces = new ArrayList<Integer>();
                if (row.has("FKLBIDGKEJK"))
                    for (var piece : row.getAsJsonArray("FKLBIDGKEJK")) {
                        int id = piece.getAsInt();
                        if (costumes.containsKey(id)) pieces.add(id);
                    }
                suits.put(row.get("suitId").getAsInt(), List.copyOf(pieces));
            }
            var currencies = new TreeSet<Integer>();
            var ordinary = new TreeSet<Integer>();
            for (var value : table("MaterialExcelConfigData.json")) {
                var row = value.getAsJsonObject();
                boolean beyond =
                        row.entrySet().stream()
                                .anyMatch(e ->
                                        e.getValue().isJsonPrimitive()
                                                && "MATERIAL_SYS_TYPE_BEYOND"
                                                        .equals(e.getValue().getAsString()));
                String materialType =
                        row.has("materialType") ? row.get("materialType").getAsString() : "";
                if (!beyond && !materialType.startsWith("MATERIAL_BEYOND_")) continue;
                int id = row.get("id").getAsInt();
                if (row.has("itemType") && "ITEM_VIRTUAL".equals(row.get("itemType").getAsString()))
                    currencies.add(id);
                else ordinary.add(id);
            }
            return new Data(
                    Collections.unmodifiableMap(items),
                    Map.copyOf(costumes),
                    Map.copyOf(suits),
                    Set.copyOf(currencies),
                    Set.copyOf(ordinary));
        } catch (IOException | RuntimeException error) {
            Grasscutter.getLogger().error("Cannot load the Beyond item catalog", error);
            return new Data(Map.of(), Map.of(), Map.of(), Set.of(), Set.of());
        }
    }
}
