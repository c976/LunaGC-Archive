package emu.grasscutter.game.managers;

import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.player.*;
import emu.grasscutter.server.packet.send.*;

public class SatiationManager extends BasePlayerManager {

    public SatiationManager(Player player) {
        super(player);
    }

    /********************
     * Change satiation
     ********************/
    public synchronized boolean addSatiation(Avatar avatar, float satiationIncrease, int itemId) {
        if (!Float.isFinite(satiationIncrease) || satiationIncrease < 0) return false;
        int satiation = Math.round(satiationIncrease * 100);
        if (!addSatiationDirectly(avatar, satiation)) return false;

        updateTime();
        updateSingleAvatar(avatar, 0);
        return true;
    }

    public synchronized boolean addSatiationDirectly(Avatar avatar, int value) {
        if (value < 0 || (long) avatar.getSatiation() + value > Integer.MAX_VALUE) return false;
        if (!avatar.addSatiation(value)) return false;
        if (avatar.getSatiation() > 10000 && avatar.getSatiationPenalty() == 0) {
            avatar.setSatiationPenalty(3000);
        }
        avatar.save();
        return true;
    }

    public synchronized void removeSatiationDirectly(Avatar avatar, int value) {
        avatar.reduceSatiation(value);
        avatar.reduceSatiationPenalty(3000);
        avatar.save();
        // Update avatar to no satiation
        updateSingleAvatar(avatar, 0);
    }

    public synchronized void reduceSatiation() {
        /* Satiation may not reduce while paused on official but it will here */
        // Get all avatars with satiation
        player.getAvatars()
                .forEach(avatar -> {
                    if (avatar.getSatiation() <= 0 && avatar.getSatiationPenalty() <= 0) return;
                    if (avatar.getSatiationPenalty() > 0) {
                        int reduction =
                                avatar.getSatiation() > 0 ? 100 : avatar.getSatiationPenalty();
                        avatar.reduceSatiationPenalty(reduction);
                    } else {
                        avatar.reduceSatiation(30);
                    }
                    avatar.save();
                    updateSingleAvatar(avatar, 0);
                });
    }

    /********************
     * Player Updates
     ********************/
    public synchronized void updateSingleAvatar(Avatar avatar, float givenTime) {
        float time = (player.getClientTime() / 1000f) + givenTime;
        player.getSession().send(new PacketAvatarPropNotify(avatar));
        player.getSession().send(new PacketAvatarSatiationDataNotify(time, avatar));
    }

    private void updateTime() {
        if (player.getWorld() != null) {
            player.getSession().send(new PacketPlayerGameTimeNotify(player));
        }
        player.getSession().send(new PacketPlayerTimeNotify(player));
    }
}
