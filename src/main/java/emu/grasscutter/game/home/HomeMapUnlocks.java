package emu.grasscutter.game.home;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.HomeWorldLevelData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.server.packet.send.PacketHomeBasicInfoNotify;
import emu.grasscutter.server.packet.send.PacketHomeMarkPointNotify;
import emu.grasscutter.server.packet.send.PacketPlayerHomeCompInfoNotify;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;

/** Teapot map areas use trust level and home block state, independently of overworld waypoints. */
public final class HomeMapUnlocks {
    private HomeMapUnlocks() {}

    public static boolean unlock(Player player) {
        var home = player.getHome();
        if (home == null || !apply(player, home)) return false;
        home.save();
        player.sendPacket(new PacketPlayerHomeCompInfoNotify(player));
        var world = player.getCurHomeWorld();
        // A visitor's command changes their own home, not the home they are visiting.
        if (world != null && world.getHost() == player && player.getCurrentRealmId() > 0) {
            boolean editMode = player.isInEditMode();
            player.sendPacket(new PacketHomeBasicInfoNotify(player, editMode));
            player.sendPacket(new PacketHomeMarkPointNotify(player));
            for (var guest : world.getGuests()) {
                guest.sendPacket(new PacketHomeBasicInfoNotify(guest, editMode));
                guest.sendPacket(new PacketHomeMarkPointNotify(guest));
            }
        }
        return true;
    }

    static boolean apply(Player player, GameHome home) {
        var levels = GameData.getHomeWorldLevelDataMap().values();
        int maximumBlocks =
                levels.stream()
                        .mapToInt(HomeWorldLevelData::getOutdoorUnlockBlockCount)
                        .max()
                        .orElse(0);
        if (maximumBlocks <= 0) return false;
        int requiredLevel =
                levels.stream()
                        .filter(level ->
                                level.getLevel() > 0
                                        && level.getOutdoorUnlockBlockCount() == maximumBlocks)
                        .min(Comparator.comparingInt(HomeWorldLevelData::getLevel))
                        .map(HomeWorldLevelData::getLevel)
                        .orElse(0);
        if (requiredLevel <= 0) return false;

        var realms =
                new HashSet<>(
                        player.getRealmList() == null ? Set.<Integer>of() : player.getRealmList());
        if (player.getCurrentRealmId() > 0) realms.add(player.getCurrentRealmId());
        var layouts = new ArrayList<HomeSceneItem>();
        for (int realm : realms) {
            var module = GameData.getHomeWorldModuleDataMap().get(realm);
            int scene = module == null ? 2000 + realm : module.getWorldSceneId();
            if (realm <= 0 || scene <= 2000 || scene >= 2200) continue;
            var layout = home.getSceneMap().get(scene);
            if (layout == null && GameData.getHomeworldDefaultSaveData().containsKey(scene)) {
                layout = home.getHomeSceneItem(scene);
            }
            if (layout != null
                    && layout.getBlockItems() != null
                    && !layout.getBlockItems().isEmpty()) {
                layouts.add(layout);
            }
        }
        if (layouts.isEmpty()) return false;
        if (home.getLevel() < requiredLevel) {
            home.setLevel(requiredLevel);
            home.setExp(0);
        }
        layouts.forEach(layout ->
                layout.getBlockItems().values().forEach(block -> block.setUnlocked(true)));
        if (!realms.equals(player.getRealmList())) player.setRealmList(realms);
        return true;
    }
}
