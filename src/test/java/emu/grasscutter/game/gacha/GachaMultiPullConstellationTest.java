package emu.grasscutter.game.gacha;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.game.player.Player;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class GachaMultiPullConstellationTest {
    @Test
    void repeatedCharacterCardsUseTheProgressFromPreviousDraws() {
        int id = 10000021;
        var map = GameData.getAvatarDataMap();
        var previous = map.put(id, new Gson().fromJson("{\"id\":" + id + "}", AvatarData.class));
        try {
            var player = new Player();
            var pulls = new HashMap<Integer, Integer>();
            for (int level = -1; level <= 5; level++) {
                assertEquals(level, GachaSystem.projectedConstellation(player, id, id, pulls));
            }
            assertEquals(6, GachaSystem.projectedConstellation(player, id, id, pulls));
            assertEquals(6, GachaSystem.projectedConstellation(player, id, id, pulls));
            assertEquals(-2, GachaSystem.projectedConstellation(player, 12345, 0, pulls));
        } finally {
            if (previous == null) map.remove(id);
            else map.put(id, previous);
        }
    }
}
