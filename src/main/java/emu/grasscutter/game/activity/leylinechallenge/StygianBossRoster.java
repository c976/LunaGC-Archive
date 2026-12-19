package emu.grasscutter.game.activity.leylinechallenge;

/** Resolves Stygian Onslaught boss monster IDs and levels from Server/LeyLineChallenge.json or icon fallback. */
public final class StygianBossRoster {
    // 7.1 schedule 5269012 fallback (difficulties 1..3 share tier 0; 4->1, 5->2, 6->3).
    private static final int[][] SCHEDULE_12_MONSTERS = {
        {25139002, 24090501, 25135202},
        {25139003, 24090502, 25135205},
        {25139004, 24090503, 25135206},
        {25139005, 24090504, 25135207}
    };
    // 7.2 schedule 5269013 fallback (Volkodlak Whale, HermitCrab Primo, Magbeast Gecko).
    // Difficulties 1..3 -> tier 0, 4 -> tier 1, 5..6 -> tier 2.
    private static final int[][] SCHEDULE_13_MONSTERS = {
        {25134604, 26170103, 26302104},
        {25134605, 26170104, 26302105},
        {25134606, 26170105, 26302106}
    };
    private static final int[] LEVELS = {40, 70, 90, 100, 105, 110};

    private StygianBossRoster() {}

    /** Primary 7.2 resolution: use verified Server/LeyLineChallenge.json entry by levelConfigId when available. */
    public static int monsterForConfig(int difficulty, int levelConfigId, String icon) {
        if (difficulty < 1 || difficulty > 6) {
            throw new IllegalArgumentException("Invalid difficulty: " + difficulty);
        }
        var config = LeyLineChallengeData.bossConfig(levelConfigId);
        if (config != null && config.monsterId() > 0) {
            return config.monsterId();
        }
        return monster(difficulty, icon);
    }

    /** Fallback resolution by monster icon for schedules 5269012 and 5269013. */
    public static int monster(int difficulty, String icon) {
        if (difficulty < 1 || difficulty > 6) {
            throw new IllegalArgumentException("Invalid difficulty: " + difficulty);
        }
        if (icon == null) {
            throw new IllegalArgumentException("Unsupported Stygian monster icon: null");
        }
        int s13 =
                icon.contains("Volkodlak_Whale")
                        ? 0
                        : icon.contains("HermitCrab_Primo")
                                ? 1
                                : icon.contains("Magbeast_Gecko") ? 2 : -1;
        if (s13 >= 0) {
            int tier = Math.min(2, Math.max(0, difficulty - 3));
            return SCHEDULE_13_MONSTERS[tier][s13];
        }
        int s12 =
                icon.contains("Karzelek")
                        ? 0
                        : icon.contains("DragonCollar")
                                ? 1
                                : icon.contains("Snegurochka_Contessa") ? 2 : -1;
        if (s12 >= 0) {
            return SCHEDULE_12_MONSTERS[Math.max(0, difficulty - 3)][s12];
        }
        throw new IllegalArgumentException("Unsupported Stygian monster icon: " + icon);
    }

    public static int level(int difficulty, LeyLineChallengeData.Level levelData) {
        if (levelData != null && levelData.reviseLevel() > 0) {
            return levelData.reviseLevel() + 1;
        }
        return level(difficulty);
    }

    public static int level(int difficulty) {
        if (difficulty < 1 || difficulty > 6) {
            throw new IllegalArgumentException("Invalid difficulty: " + difficulty);
        }
        return LEVELS[difficulty - 1];
    }
}
