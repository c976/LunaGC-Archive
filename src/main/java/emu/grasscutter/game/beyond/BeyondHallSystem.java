package emu.grasscutter.game.beyond;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.excels.scene.BeyondHallData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.game.props.EnterReason;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.data.TeleportProperties;
import emu.grasscutter.net.proto.EnterTypeOuterClass.EnterType;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.server.event.player.PlayerTeleportEvent.TeleportType;
import emu.grasscutter.server.packet.send.PacketBeyondHallDataNotify;
import emu.grasscutter.server.packet.send.PacketBeyondHallSceneInfoNotify;
import emu.grasscutter.server.packet.send.PacketBeyondHallUnlockNotify;
import java.util.Comparator;
import java.util.Optional;

/** Local public-hall scene entry. There is no cross-server matchmaking service. */
public final class BeyondHallSystem {
    private BeyondHallSystem() {}

    public static Retcode enterPublicHall(Player player) {
        if (player.getWorld() == null || player.getScene() == null)
            return Retcode.RET_CUR_SCENE_IS_NULL;
        if (player.getSceneLoadState() != SceneLoadState.LOADED)
            return Retcode.RET_PLAYER_IS_ENTER_SCENE;
        var type = player.getScene().getSceneType();
        if (type == SceneType.SCENE_HOME_WORLD || type == SceneType.SCENE_HOME_ROOM)
            return Retcode.RET_NOT_IN_SELF_SCENE;

        var destination = findPublicHall();
        if (destination.isEmpty()) return Retcode.RET_HALL_SCENE_EMPTY;
        var properties = destination.get();
        if (properties.getSceneId() == player.getSceneId())
            return Retcode.RET_HALL_CANT_ENTER_CURRENT_SCENE_AGAIN;
        int originScene = player.getSceneId();
        var originPosition = player.getPosition().clone();
        var originRotation = player.getRotation().clone();
        if (!player.getWorld().transferPlayerToScene(player, properties))
            return Retcode.RET_HALL_JOIN_SCENE_FAIL;
        if (!isHallScene(originScene)) {
            player.setPrevSceneForBeyond(originScene);
            player.setPrevPosForBeyond(originPosition);
            player.setPrevRotForBeyond(originRotation);
            player.save();
        }
        return Retcode.RET_SUCC;
    }

    public static boolean isHallScene(int sceneId) {
        return GameData.getBeyondHallDataMap().values().stream()
                .anyMatch(hall -> hall.getMainSceneId() == sceneId);
    }

    public static void onSceneEntryDone(Player player) {
        BeyondAvatarSystem.onSceneEntryDone(player);
        GameData.getBeyondHallDataMap().values().stream()
                .filter(hall -> hall.getMainSceneId() == player.getSceneId())
                .findFirst()
                .ifPresent(hall -> {
                    if (hall.isPublic()) player.sendPacket(new PacketBeyondHallDataNotify(player));
                    player.sendPacket(new PacketBeyondHallSceneInfoNotify(hall));
                    player.sendPacket(new PacketBeyondHallUnlockNotify());
                });
    }

    public static Retcode leaveHall(Player player) {
        if (player.getWorld() == null || !isHallScene(player.getSceneId()))
            return Retcode.RET_HALL_NOT_IN_PLAY_SCENE;
        if (player.getSceneLoadState() != SceneLoadState.LOADED)
            return Retcode.RET_PLAYER_IS_ENTER_SCENE;
        int sceneId = player.getPrevSceneForBeyond();
        var position = player.getPrevPosForBeyond();
        var rotation = player.getPrevRotForBeyond();
        var sceneData = GameData.getSceneDataMap().get(sceneId);
        if (sceneData == null
                || sceneData.getSceneType() != SceneType.SCENE_WORLD
                || !validPosition(position)) {
            // Covers halls entered with an earlier JAR, whose entry point was not recorded.
            sceneId = 3;
            if (!GameData.getSceneDataMap().containsKey(sceneId))
                return Retcode.RET_INVALID_SCENE_ID;
            var meta = ScriptLoader.getSceneMeta(sceneId);
            if (meta == null || meta.config == null || !validPosition(meta.config.resolveBornPos()))
                return Retcode.RET_INVALID_SCENE_ID;
            position = meta.config.resolveBornPos();
            rotation = meta.config.resolveBornRot();
        }
        var properties =
                TeleportProperties.builder()
                        .sceneId(sceneId)
                        .teleportTo(position.clone())
                        .teleportRot(validPosition(rotation) ? rotation.clone() : null)
                        .teleportType(TeleportType.INTERNAL)
                        .enterReason(EnterReason.ClientTransmit)
                        .enterType(EnterType.EnterType_ENTER_JUMP)
                        .build();
        if (!player.getWorld().transferPlayerToScene(player, properties))
            return Retcode.RET_HALL_JOIN_SCENE_FAIL;
        player.setPrevSceneForBeyond(0);
        player.setPrevPosForBeyond(null);
        player.setPrevRotForBeyond(null);
        player.save();
        return Retcode.RET_SUCC;
    }

    /** Prefer the first available public theme, using its own loaded transfer point. */
    static Optional<TeleportProperties> findPublicHall() {
        return GameData.getBeyondHallDataMap().values().stream()
                .filter(BeyondHallData::isPublic)
                .sorted(Comparator.comparingInt(BeyondHallData::getId))
                .flatMap(hall -> destination(hall.getMainSceneId()).stream())
                .findFirst();
    }

    private static Optional<TeleportProperties> destination(int sceneId) {
        var scene = GameData.getSceneDataMap().get(sceneId);
        if (scene == null || scene.getSceneType() != SceneType.SCENE_ROOM) return Optional.empty();
        return GameData.getScenePointEntryMap().values().stream()
                .filter(entry -> entry.getSceneId() == sceneId)
                .filter(entry -> entry.getPointData().isUnlocked())
                .filter(entry -> validPosition(entry.getPointData().getTranPos()))
                .sorted(Comparator.comparingInt(entry -> entry.getPointData().getId()))
                .findFirst()
                .map(BeyondHallSystem::teleportProperties);
    }

    private static TeleportProperties teleportProperties(ScenePointEntry entry) {
        var point = entry.getPointData();
        return TeleportProperties.builder()
                .sceneId(entry.getSceneId())
                .teleportTo(point.getTranPos().clone())
                .teleportRot(validPosition(point.getTranRot()) ? point.getTranRot().clone() : null)
                .teleportType(TeleportType.INTERNAL)
                .enterReason(EnterReason.ClientTransmit)
                .enterType(EnterType.EnterType_ENTER_HALL)
                .build();
    }

    private static boolean validPosition(Position position) {
        return position != null
                && Float.isFinite(position.getX())
                && Float.isFinite(position.getY())
                && Float.isFinite(position.getZ());
    }
}
