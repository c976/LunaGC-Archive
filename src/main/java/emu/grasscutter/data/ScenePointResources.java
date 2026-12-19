package emu.grasscutter.data;

import com.google.gson.JsonParser;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.utils.JsonUtils;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Fills verified release points missing from older resource packs. */
final class ScenePointResources {
    private ScenePointResources() {}

    static void loadMissing() {
        supplement(
                GameData.getScenePointEntryMap(),
                GameData.getScenePointsPerScene(),
                GameData.getScenePointIdList());
    }

    /** Existing pack definitions win; all three scene-point indexes stay in sync. */
    static void supplement(
            Map<Integer, ScenePointEntry> entries,
            Map<Integer, List<Integer>> perScene,
            List<Integer> allPointIds) {
        try (var stream = ScenePointResources.class.getResourceAsStream("7.2-scene-points.json")) {
            if (stream == null) throw new IllegalStateException("Missing 7.2 scene-point supplement");
            var scenes = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonObject("scenes");
            for (var scene : scenes.entrySet()) {
                int sceneId = Integer.parseInt(scene.getKey());
                var config = JsonUtils.decode(scene.getValue(), ResourceLoader.ScenePointConfig.class);
                for (var point : config.points.entrySet()) {
                    int pointId = point.getKey();
                    int key = (sceneId << 16) + pointId;
                    if (entries.containsKey(key)) continue;
                    var data = point.getValue();
                    data.setId(pointId);
                    data.updateDailyDungeon();
                    entries.put(key, new ScenePointEntry(sceneId, data));
                    var ids = new ArrayList<>(perScene.getOrDefault(sceneId, List.of()));
                    if (!ids.contains(pointId)) ids.add(pointId);
                    perScene.put(sceneId, ids);
                    if (!allPointIds.contains(pointId)) allPointIds.add(pointId);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read 7.2 scene-point supplement", e);
        }
    }
}
