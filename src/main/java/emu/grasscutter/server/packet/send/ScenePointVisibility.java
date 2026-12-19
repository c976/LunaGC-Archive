package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;

/** Reconciles native point visibility with saved activation and quest overrides. */
final class ScenePointVisibility {
    private ScenePointVisibility() {}

    static boolean shouldRevealOnUnlock(Player player, int sceneId, int pointId) {
        if (!player.getUnlockedScenePoints(sceneId).contains(pointId)
                || player.isScenePointForceLocked(sceneId, pointId)
                || player.isScenePointHidden(sceneId, pointId)) return false;

        var entry = GameData.getScenePointEntryById(sceneId, pointId);
        return entry != null
                && entry.getPointData() != null
                && !"Never".equals(entry.getPointData().getMapVisibility());
    }
}
