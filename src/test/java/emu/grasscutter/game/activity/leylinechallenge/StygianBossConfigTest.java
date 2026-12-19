package emu.grasscutter.game.activity.leylinechallenge;

import static org.junit.jupiter.api.Assertions.*;

import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Test;

class StygianBossConfigTest {
    @Test
    void parsesServerLeyLineChallengeBossConfigs() {
        String json =
                """
                [
                  {
                    "levelConfigId": 1013051,
                    "monsterId": 25134605,
                    "poseId": 111,
                    "aiConfigId": 49086001,
                    "affixIds": [1541, 5599, 5717, 55316],
                    "summonTagIds": [],
                    "hpMultiplier": 4,
                    "attackMultiplier": 1,
                    "pos": {"x": 500.044, "y": 249.873, "z": 499.898},
                    "rot": {"y": 92.217},
                    "verifiedDifficulty": 4
                  }
                ]
                """;
        var map = LeyLineChallengeData.parseBossConfigs(new StringReader(json));
        assertEquals(1, map.size());
        var cfg = map.get(1013051);
        assertNotNull(cfg);
        assertEquals(25134605, cfg.monsterId());
        assertEquals(111, cfg.poseId());
        assertEquals(49086001, cfg.aiConfigId());
        assertEquals(List.of(1541, 5599, 5717, 55316), cfg.affixIds());
        assertEquals(4.0f, cfg.hpMultiplier(), 0.001f);
        assertEquals(1.0f, cfg.attackMultiplier(), 0.001f);
        assertEquals(500.044f, cfg.pos().getX(), 0.001f);
        assertEquals(92.217f, cfg.rot().getY(), 0.001f);
    }

    @Test
    void resolvesSchedule13AndSchedule12BossRosterAndLevels() {
        // Schedule 5269013 (7.2) icons
        assertEquals(25134604, StygianBossRoster.monster(3, "UI_MonsterIcon_Volkodlak_Whale"));
        assertEquals(25134605, StygianBossRoster.monster(4, "UI_MonsterIcon_Volkodlak_Whale"));
        assertEquals(25134606, StygianBossRoster.monster(5, "UI_MonsterIcon_Volkodlak_Whale"));
        assertEquals(25134606, StygianBossRoster.monster(6, "UI_MonsterIcon_Volkodlak_Whale"));
        assertEquals(26170103, StygianBossRoster.monster(1, "UI_MonsterIcon_HermitCrab_Primo"));
        assertEquals(26170104, StygianBossRoster.monster(4, "UI_MonsterIcon_HermitCrab_Primo"));
        assertEquals(26170105, StygianBossRoster.monster(5, "UI_MonsterIcon_HermitCrab_Primo"));
        assertEquals(26302104, StygianBossRoster.monster(2, "UI_MonsterIcon_Magbeast_Gecko"));
        assertEquals(26302105, StygianBossRoster.monster(4, "UI_MonsterIcon_Magbeast_Gecko"));
        assertEquals(26302106, StygianBossRoster.monster(6, "UI_MonsterIcon_Magbeast_Gecko"));

        // Schedule 5269012 (7.1) fallback icons
        assertEquals(25139002, StygianBossRoster.monster(3, "UI_MonsterIcon_Karzelek"));
        assertEquals(24090502, StygianBossRoster.monster(4, "UI_MonsterIcon_DragonCollar"));
        assertEquals(25135207, StygianBossRoster.monster(6, "UI_MonsterIcon_Snegurochka_Contessa"));

        // reviseLevel + 1 takes precedence over fallback table
        var levelData = new LeyLineChallengeData.Level(101305, 5, 104, 0, List.of(), List.of());
        assertEquals(105, StygianBossRoster.level(5, levelData));
        assertEquals(110, StygianBossRoster.level(6));
    }
}
