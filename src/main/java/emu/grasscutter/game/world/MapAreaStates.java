package emu.grasscutter.game.world;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

import com.google.gson.JsonParser;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.utils.FileUtils;
import java.io.Reader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Map area states (Inazuma mist, Sumeru sandstorms, Natlan erosion zones and the like) from
 * MapAreaConfigData. An open MistOpen state enables its fog mask; native exploration quests clear
 * it with state zero. Other area types may control mutually exclusive terrain variants.
 */
public final class MapAreaStates {
    private static volatile List<Area> areas;

    record Area(int id, int sceneId, int pointId, String state) {
        boolean isWaypointFog() {
            return sceneId > 0 && pointId > 0 && "MistOpen".equals(state);
        }
    }

    private MapAreaStates() {}

    /** The configured map area ids, read once from MapAreaConfigData. */
    public static List<Integer> ids() {
        return areas().stream().map(Area::id).toList();
    }

    private static List<Area> areas() {
        var loaded = areas;
        if (loaded == null) {
            synchronized (MapAreaStates.class) {
                loaded = areas;
                if (loaded == null) areas = loaded = load();
            }
        }
        return loaded;
    }

    /** Explicit quest states win; free exploration reveals fog at activated native waypoints. */
    public static Map<Integer, Boolean> forPlayer(Player player) {
        return forPlayer(player, areas(), !GAME_OPTIONS.questing.enabled);
    }

    static Map<Integer, Boolean> forPlayer(
            Player player, List<Area> configured, boolean revealActivatedFog) {
        var states = new TreeMap<Integer, Boolean>();
        var overrides = player == null ? Map.<Integer, Boolean>of() : player.getMapAreaStates();
        for (var area : configured) {
            boolean defaultState = !(revealActivatedFog && activatedWaypointFog(player, area));
            states.put(area.id(), overrides.getOrDefault(area.id(), defaultState));
        }
        // A quest may name an area the table does not list; keep what it set.
        overrides.forEach(states::putIfAbsent);
        return states;
    }

    /** Map unlock commands clear waypoint fog without selecting unrelated terrain variants. */
    public static void clearWaypointFog(Player player) {
        clearWaypointFog(player, areas());
    }

    static void clearWaypointFog(Player player, List<Area> configured) {
        for (var area : configured) {
            if (activatedWaypointFog(player, area)) {
                player.getMapAreaStates().put(area.id(), false);
            }
        }
    }

    private static boolean activatedWaypointFog(Player player, Area area) {
        return player != null
                && area.isWaypointFog()
                && player.getUnlockedScenePoints(area.sceneId()).contains(area.pointId())
                && !player.isScenePointForceLocked(area.sceneId(), area.pointId());
    }

    private static List<Area> load() {
        var out = new ArrayList<Area>();
        try {
            var path = FileUtils.getExcelPath("MapAreaConfigData.json");
            if (Files.isRegularFile(path)) {
                try (Reader reader = Files.newBufferedReader(path)) {
                    for (var row : JsonParser.parseReader(reader).getAsJsonArray()) {
                        var data = row.getAsJsonObject();
                        var id = data.get("id");
                        if (id == null) continue;
                        out.add(new Area(
                                id.getAsInt(),
                                data.has("sceneID") ? data.get("sceneID").getAsInt() : 0,
                                data.has("scenePointID") ? data.get("scenePointID").getAsInt() : 0,
                                data.has("mapAreaState") ? data.get("mapAreaState").getAsString() : ""));
                    }
                }
            }
        } catch (Exception e) {
            Grasscutter.getLogger().warn("Failed to read MapAreaConfigData", e);
        }
        out.sort(java.util.Comparator.comparingInt(Area::id));
        Grasscutter.getLogger().debug("[MapArea] loaded {} map areas", out.size());
        return List.copyOf(out);
    }
}
