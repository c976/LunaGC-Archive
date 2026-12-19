package emu.grasscutter.command.commands;

import static emu.grasscutter.utils.lang.Language.translate;

import emu.grasscutter.command.Command;
import emu.grasscutter.command.CommandHandler;
import emu.grasscutter.command.CommandOutput;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.game.home.HomeMapUnlocks;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.PlayerProgressManager;
import emu.grasscutter.game.world.MapAreaStates;
import emu.grasscutter.server.packet.send.PacketAvatarDataNotify;
import emu.grasscutter.server.packet.send.PacketMapAreaChangeNotify;
import emu.grasscutter.server.packet.send.PacketOpenStateUpdateNotify;
import emu.grasscutter.server.packet.send.PacketSceneAreaUnlockNotify;
import emu.grasscutter.server.packet.send.PacketScenePointUnlockNotify;
import emu.grasscutter.server.packet.send.SceneAreaVisibility;
import java.util.ArrayList;
import java.util.List;
import picocli.CommandLine;
import picocli.CommandLine.Option;

@Command(
        label = "unlock",
        permission = "player.unlockall",
        permissionTargeted = "player.unlockall.others")
public final class UnlockAllCommand implements CommandHandler {

    @Override
    public CommandLine createCommandLine(Player sender, Player targetPlayer) {
        var commandLine = new CommandLine(new Root(sender));
        commandLine.addSubcommand("all", new All(sender, targetPlayer));
        commandLine.addSubcommand("map", new MapUnlock(sender, targetPlayer));
        return commandLine;
    }

    // Existing language keys and permission strings remain compatible.
    @Override
    public String getDescriptionKey() {
        return "commands.unlockall.description";
    }

    @CommandLine.Command(name = "unlock")
    private final class Root implements Runnable {
        private final Player sender;

        private Root(Player sender) {
            this.sender = sender;
        }

        @Override
        public void run() {
            UnlockAllCommand.this.sendUsageMessage(sender);
        }
    }

    @CommandLine.Command(name = "all")
    private static final class All implements Runnable {
        private final Player sender;
        private final Player targetPlayer;

        private All(Player sender, Player targetPlayer) {
            this.sender = sender;
            this.targetPlayer = targetPlayer;
        }

        @Override
        public void run() {
            for (var state : GameData.getOpenStateList()) {
                if (PlayerProgressManager.BLACKLIST_OPEN_STATES.contains(state.getId())) {
                    continue;
                }
                if (targetPlayer.getProgressManager().getOpenState(state.getId()) == 0) {
                    targetPlayer.getOpenStates().put(state.getId(), 1);
                }
            }
            targetPlayer.sendPacket(new PacketOpenStateUpdateNotify(targetPlayer));

            unlockMap(targetPlayer, false);
            HomeMapUnlocks.unlock(targetPlayer);

            int currentScene = targetPlayer.getSceneId();
            targetPlayer.sendPacket(
                    new PacketScenePointUnlockNotify(
                            targetPlayer, currentScene, targetPlayer.getUnlockedScenePoints(currentScene)));
            targetPlayer.sendPacket(
                    new PacketSceneAreaUnlockNotify(
                            currentScene, targetPlayer.getUnlockedSceneAreas(currentScene)));
            targetPlayer.sendPacket(new PacketMapAreaChangeNotify(MapAreaStates.forPlayer(targetPlayer)));

            GameData.getAvatarFlycloakDataMap()
                    .keySet()
                    .forEach(targetPlayer.getFlyCloakList()::add);
            GameData.getAvatarTraceEffectDataMap()
                    .keySet()
                    .forEach(targetPlayer.getTraceEffectList()::add);

            var fetterEntries = GameData.getFetterDataEntries();
            for (var avatar : targetPlayer.getAvatars().getAvatars().values()) {
                var dataFetters = fetterEntries.get(avatar.getAvatarId());
                if (dataFetters != null) {
                    List<Integer> current = avatar.getFetterList();
                    if (current == null) {
                        avatar.setFetterList(new ArrayList<>(dataFetters));
                    } else {
                        for (int fetterId : dataFetters) {
                            if (!current.contains(fetterId)) {
                                current.add(fetterId);
                            }
                        }
                    }
                }
                avatar.recalcStats(true);
                avatar.save();
            }
            targetPlayer.sendPacket(new PacketAvatarDataNotify(targetPlayer));

            // Scene tags are intentionally left unchanged.
            // Many tags represent mutually exclusive quest/activity world states. Enabling all of
            // them simultaneously can make the client load incompatible terrain variants and
            // produce
            // missing ground/collision. Use /tag reset or /tag add <id> explicitly instead.

            targetPlayer.save();

            CommandOutput.sendMessage(
                    sender,
                    translate(sender, "commands.unlockall.success", targetPlayer.getNickname()));
            CommandOutput.sendMessage(sender, "Scene tags left unchanged.");
        }
    }

    enum PointCategory {
        WAYPOINT,
        STATUE,
        OTHER
    }

    static PointCategory classifyPoint(PointData data) {
        if (data == null) return PointCategory.OTHER;
        if (StatueCommand.isStatuePoint(data)) return PointCategory.STATUE;
        if (WaypointsCommand.isWaypointType(data.getType())) return PointCategory.WAYPOINT;
        return PointCategory.OTHER;
    }

    record MapUnlockResult(int waypoints, int statues, int otherPoints, int areaFlags) {
        int totalPoints() {
            return waypoints + statues + otherPoints;
        }
    }

    /** Add all map points, skipping story-protected ones unless explicitly forced. */
    static MapUnlockResult unlockMap(Player player, boolean force) {
        int waypoints = 0;
        int statues = 0;
        int otherPoints = 0;
        int areaFlags = 0;
        for (var scene : GameData.getScenePointsPerScene().entrySet()) {
            int sceneId = scene.getKey();
            var unlocked = player.getUnlockedScenePoints(sceneId);
            for (int pointId : scene.getValue()) {
                var entry = GameData.getScenePointEntryById(sceneId, pointId);
                PointData data = entry == null ? null : entry.getPointData();
                if (!force) {
                    if (player.isScenePointForceLocked(sceneId, pointId)) continue;
                    if (data == null || data.isForbidSimpleUnlock()) continue;
                    if ("SceneBuildingPoint".equals(data.getType()) && !data.isUnlocked()) continue;
                }
                if (force) player.getForceLockedScenePoints(sceneId).remove(pointId);
                boolean added = unlocked.add(pointId);
                if (!added) continue;
                switch (classifyPoint(data)) {
                    case WAYPOINT -> waypoints++;
                    case STATUE -> statues++;
                    case OTHER -> otherPoints++;
                }
            }
            var unlockedAreas = player.getUnlockedSceneAreas(sceneId);
            for (int area : SceneAreaVisibility.configuredAreas(sceneId)) {
                if (unlockedAreas.add(area)) areaFlags++;
            }
        }
        MapAreaStates.clearWaypointFog(player);
        if (player.getSotsManager() != null)
            player.getSotsManager().refreshNearbyStatueInteractions();
        return new MapUnlockResult(waypoints, statues, otherPoints, areaFlags);
    }

    @CommandLine.Command(name = "map")
    private static final class MapUnlock implements Runnable {
        private final Player sender;
        private final Player targetPlayer;

        @Option(names = "--force", description = "Also unlock quest-protected map points")
        private boolean force;

        private MapUnlock(Player sender, Player targetPlayer) {
            this.sender = sender;
            this.targetPlayer = targetPlayer;
        }

        @Override
        public void run() {
            MapUnlockResult result = unlockMap(targetPlayer, force);
            HomeMapUnlocks.unlock(targetPlayer);
            for (int sceneId : GameData.getScenePointsPerScene().keySet()) {
                targetPlayer.sendPacket(
                        new PacketScenePointUnlockNotify(
                                targetPlayer, sceneId, targetPlayer.getUnlockedScenePoints(sceneId)));
                targetPlayer.sendPacket(
                        new PacketSceneAreaUnlockNotify(
                                sceneId, targetPlayer.getUnlockedSceneAreas(sceneId)));
            }
            targetPlayer.save();
            targetPlayer.sendPacket(new PacketMapAreaChangeNotify(MapAreaStates.forPlayer(targetPlayer)));
            CommandOutput.sendMessage(
                    sender,
                    "Unlocked "
                            + result.totalPoints()
                            + " new map point(s): "
                            + result.waypoints()
                            + " waypoint(s), "
                            + result.statues()
                            + " statue(s), "
                            + result.otherPoints()
                            + " other point(s); "
                            + result.areaFlags()
                            + " new area flag(s)."
                            + (force ? " Quest-protected points included." : ""));
        }
    }
}
