package emu.grasscutter.game.activity.leylinechallenge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.utils.FileUtils;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Native data for activity 5269, Stygian Onslaught (7.2.0). */
public final class LeyLineChallengeData {
    private LeyLineChallengeData() {}

    public record Level(
            int id,
            int difficulty,
            int reviseLevel,
            int timeLimitSeconds,
            List<Integer> watcherIds,
            List<Integer> levelConfigIds) {}

    public record Schedule(
            int id, long begin, long end, List<Integer> levelIds, int rewardWatcherId) {}

    public record Difficulty(int id, int dungeonId, int requiredCompletion) {}

    public record ArenaDungeon(
            int id, int dungeonId, int prepareGalleryId, int battleGalleryId) {}

    public record BossConfig(
            int levelConfigId,
            int monsterId,
            int poseId,
            int aiConfigId,
            List<Integer> affixIds,
            List<Integer> summonTagIds,
            float hpMultiplier,
            float attackMultiplier,
            Position pos,
            Position rot,
            int verifiedDifficulty) {}

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId CN = ZoneId.of("Asia/Shanghai");

    private static final Map<Integer, Level> LEVELS = loadLevels();
    private static final Map<Integer, Difficulty> DIFFICULTIES = loadDifficulties();
    private static final List<Schedule> SCHEDULES = loadSchedules();
    private static final Map<Integer, String> LEVEL_CONFIG_ICONS = loadLevelConfigIcons();
    private static final Map<Integer, ArenaDungeon> ARENA_DUNGEONS = loadArenaDungeons();
    private static final Map<Integer, BossConfig> BOSS_CONFIGS = loadBossConfigs();

    private static JsonElement read(String relativePath) {
        try (var reader =
                Files.newBufferedReader(
                        FileUtils.getResourcePath(relativePath), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader);
        } catch (Exception e) {
            Grasscutter.getLogger().warn("Cannot read LeyLine data {}", relativePath, e);
            return null;
        }
    }

    private static List<Integer> ints(JsonObject row, String key) {
        if (!row.has(key) || !row.get(key).isJsonArray()) return List.of();
        var result = new ArrayList<Integer>();
        for (var element : row.getAsJsonArray(key)) {
            try {
                result.add(element.getAsInt());
            } catch (RuntimeException ignored) {
            }
        }
        return List.copyOf(result);
    }

    private static Map<Integer, Level> loadLevels() {
        var result = new HashMap<Integer, Level>();
        var root = read("ExcelBinOutput/LeyLineLevelExcelConfigData.json");
        if (root == null || !root.isJsonArray()) return Map.of();
        for (var element : root.getAsJsonArray()) {
            if (!element.isJsonObject()) continue;
            var row = element.getAsJsonObject();
            try {
                int id = row.get("id").getAsInt();
                int difficulty = row.has("MMKEJFCFMBN") ? row.get("MMKEJFCFMBN").getAsInt() : 0;
                int revise = row.has("reviseLevel") ? row.get("reviseLevel").getAsInt() : 0;
                var limits = ints(row, "PFCPNCCOAPB");
                int limit = limits.isEmpty() ? 0 : limits.get(0);
                result.put(
                        id,
                        new Level(
                                id,
                                difficulty,
                                revise,
                                limit,
                                ints(row, "watcherList"),
                                ints(row, "levelConfigList")));
            } catch (RuntimeException ignored) {
            }
        }
        return Map.copyOf(result);
    }

    private static Map<Integer, Difficulty> loadDifficulties() {
        var result = new HashMap<Integer, Difficulty>();
        var root = read("ExcelBinOutput/LeyLineDifficultyExcelConfigData.json");
        if (root == null || !root.isJsonArray()) return Map.of();
        for (var element : root.getAsJsonArray()) {
            if (!element.isJsonObject()) continue;
            var row = element.getAsJsonObject();
            try {
                int id = row.get("id").getAsInt();
                int dungeon =
                        row.has("leyLineDungeonId") ? row.get("leyLineDungeonId").getAsInt() : 0;
                int required =
                        row.has("requiredDifficultyCompletionToUnlock")
                                ? row.get("requiredDifficultyCompletionToUnlock").getAsInt()
                                : 0;
                result.put(id, new Difficulty(id, dungeon, required));
            } catch (RuntimeException ignored) {
            }
        }
        return Map.copyOf(result);
    }

    private static Map<Integer, String> loadLevelConfigIcons() {
        var result = new HashMap<Integer, String>();
        var root = read("ExcelBinOutput/LeyLineLevelConfigExcelConfigData.json");
        if (root == null || !root.isJsonArray()) return Map.of();
        for (var element : root.getAsJsonArray()) {
            if (!element.isJsonObject()) continue;
            var row = element.getAsJsonObject();
            try {
                int id = row.get("id").getAsInt();
                String icon =
                        row.has("specialMonsterIcon")
                                ? row.get("specialMonsterIcon").getAsString()
                                : "";
                result.put(id, icon == null ? "" : icon);
            } catch (RuntimeException ignored) {
            }
        }
        return Map.copyOf(result);
    }

    private static Map<Integer, ArenaDungeon> loadArenaDungeons() {
        var result = new HashMap<Integer, ArenaDungeon>();
        var root = read("ExcelBinOutput/LeyLineDungeonExcelConfigData.json");
        if (root == null || !root.isJsonArray()) return Map.of();
        for (var element : root.getAsJsonArray()) {
            if (!element.isJsonObject()) continue;
            var row = element.getAsJsonObject();
            try {
                int id = row.get("id").getAsInt();
                int dungeonId = row.get("dungeonId").getAsInt();
                int prepare = row.has("HLKOKPADLEH") ? row.get("HLKOKPADLEH").getAsInt() : 0;
                int battle = row.has("LGGKCOFNJAK") ? row.get("LGGKCOFNJAK").getAsInt() : 0;
                result.put(dungeonId, new ArenaDungeon(id, dungeonId, prepare, battle));
            } catch (RuntimeException ignored) {
            }
        }
        return Map.copyOf(result);
    }

    private static Map<Integer, BossConfig> loadBossConfigs() {
        var path = FileUtils.getResourcePath("Server/LeyLineChallenge.json");
        if (!Files.isRegularFile(path)) return Map.of();
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return parseBossConfigs(reader);
        } catch (Exception e) {
            Grasscutter.getLogger().warn("Cannot read Server/LeyLineChallenge.json", e);
            return Map.of();
        }
    }

    static Map<Integer, BossConfig> parseBossConfigs(Reader reader) {
        var root = JsonParser.parseReader(reader);
        if (root == null || !root.isJsonArray()) return Map.of();
        var result = new HashMap<Integer, BossConfig>();
        for (var element : root.getAsJsonArray()) {
            if (!element.isJsonObject()) continue;
            var row = element.getAsJsonObject();
            try {
                int levelConfigId = row.get("levelConfigId").getAsInt();
                int monsterId = row.get("monsterId").getAsInt();
                int poseId = row.has("poseId") ? row.get("poseId").getAsInt() : 0;
                int aiConfigId = row.has("aiConfigId") ? row.get("aiConfigId").getAsInt() : -1;
                float hpMult =
                        row.has("hpMultiplier") ? row.get("hpMultiplier").getAsFloat() : 1.0f;
                float atkMult =
                        row.has("attackMultiplier")
                                ? row.get("attackMultiplier").getAsFloat()
                                : 1.0f;
                Position pos = parseVector(row.get("pos"));
                Position rot = parseVector(row.get("rot"));
                int verified =
                        row.has("verifiedDifficulty")
                                ? row.get("verifiedDifficulty").getAsInt()
                                : 0;
                result.put(
                        levelConfigId,
                        new BossConfig(
                                levelConfigId,
                                monsterId,
                                poseId,
                                aiConfigId,
                                ints(row, "affixIds"),
                                ints(row, "summonTagIds"),
                                hpMult,
                                atkMult,
                                pos,
                                rot,
                                verified));
            } catch (RuntimeException ignored) {
            }
        }
        return Map.copyOf(result);
    }

    private static Position parseVector(JsonElement element) {
        if (element == null || !element.isJsonObject()) return null;
        var obj = element.getAsJsonObject();
        float x = obj.has("x") ? obj.get("x").getAsFloat() : 0f;
        float y = obj.has("y") ? obj.get("y").getAsFloat() : 0f;
        float z = obj.has("z") ? obj.get("z").getAsFloat() : 0f;
        return new Position(x, y, z);
    }

    public static BossConfig bossConfig(int levelConfigId) {
        return BOSS_CONFIGS.get(levelConfigId);
    }

    public static ArenaDungeon arenaDungeon(int dungeonId) {
        return ARENA_DUNGEONS.get(dungeonId);
    }

    public static String levelConfigIcon(int levelConfigId) {
        return LEVEL_CONFIG_ICONS.getOrDefault(levelConfigId, "");
    }

    private static long parseTime(String text) {
        try {
            return LocalDateTime.parse(text.trim(), TIME_FORMAT).atZone(CN).toEpochSecond();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static List<Schedule> loadSchedules() {
        var result = new ArrayList<Schedule>();
        var root = read("ExcelBinOutput/LeyLineChallengeExcelConfigData.json");
        if (root == null || !root.isJsonArray()) return List.of();
        for (var element : root.getAsJsonArray()) {
            if (!element.isJsonObject()) continue;
            var row = element.getAsJsonObject();
            try {
                int id = row.get("scheduleId").getAsInt();
                long begin = parseTime(row.get("scheduleStartTime").getAsString());
                long end = parseTime(row.get("scheduleEndTime").getAsString());
                int reward =
                        row.has("rewardWatcherId") ? row.get("rewardWatcherId").getAsInt() : 0;
                result.add(new Schedule(id, begin, end, ints(row, "levelIdList"), reward));
            } catch (RuntimeException ignored) {
            }
        }
        result.sort(Comparator.comparingLong(Schedule::begin));
        return List.copyOf(result);
    }

    public static Schedule currentSchedule() {
        long now = System.currentTimeMillis() / 1000;
        for (var schedule : SCHEDULES) {
            if (now >= schedule.begin() && now <= schedule.end()) return schedule;
        }
        return SCHEDULES.isEmpty() ? null : SCHEDULES.get(SCHEDULES.size() - 1);
    }

    public static boolean isScheduleActive(Schedule schedule) {
        if (schedule == null) return false;
        long now = System.currentTimeMillis() / 1000;
        return now >= schedule.begin() && now <= schedule.end();
    }

    /** Level id for a 1-based difficulty inside the schedule. */
    public static int levelIdForDifficulty(Schedule schedule, int difficulty) {
        if (schedule == null || difficulty <= 0 || difficulty > schedule.levelIds().size()) return 0;
        return schedule.levelIds().get(difficulty - 1);
    }

    public static Level level(int levelId) {
        return LEVELS.get(levelId);
    }

    public static int difficultyForLevel(int levelId) {
        var level = LEVELS.get(levelId);
        return level == null ? 0 : level.difficulty();
    }

    public static Difficulty difficulty(int difficulty) {
        return DIFFICULTIES.get(difficulty);
    }

    public static int timeLimitSeconds(int difficulty, Level level) {
        if (level != null && level.timeLimitSeconds() > 0) return level.timeLimitSeconds();
        return difficulty >= 6 ? 180 : 600;
    }

    public static int dungeonForDifficulty(int difficulty) {
        var data = DIFFICULTIES.get(difficulty);
        int candidate = data == null ? 0 : data.dungeonId();
        if (candidate > 0 && GameData.getDungeonDataMap().containsKey(candidate)) return candidate;
        // Difficulties 1-3 map to 20003-20005; difficulties 4-6 reuse the same 3 arenas.
        int fallback = 20003 + Math.floorMod(difficulty - 1, 3);
        if (GameData.getDungeonDataMap().containsKey(fallback)) return fallback;
        int base = 20000 + Math.floorMod(difficulty - 1, 3);
        if (GameData.getDungeonDataMap().containsKey(base)) return base;
        return 20003;
    }

    public static int difficultyForDungeon(int dungeonId) {
        for (var data : DIFFICULTIES.values()) {
            if (data.dungeonId() == dungeonId) return data.id();
        }
        if (dungeonId >= 20003 && dungeonId <= 20005) return dungeonId - 20002;
        if (dungeonId >= 20000 && dungeonId <= 20002) return dungeonId - 19999;
        return 0;
    }
}
