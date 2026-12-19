package emu.grasscutter.game.beyond;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.BeyondProfilePictureTable;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.ProfilePictureHelper;
import emu.grasscutter.net.proto.BeyondPlayerInfo._BeyondPlayerInfo;
import emu.grasscutter.net.proto.BeyondPlayerSocialInfo._BeyondPlayerSocialInfo;
import emu.grasscutter.net.proto.BeyondProfilePicture._BeyondProfilePicture;
import emu.grasscutter.server.game.GameSession;

/** Projections of saved player data for the separate Beyond profile queries. */
public final class BeyondPlayerProfiles {
    private BeyondPlayerProfiles() {}

    public static Player resolve(GameSession session, int uid) {
        if (uid == session.getPlayer().getUid()) return session.getPlayer();
        return session.getServer() == null ? null : session.getServer().getPlayerByUid(uid, true);
    }

    public static _BeyondPlayerSocialInfo social(Player player) {
        return _BeyondPlayerSocialInfo.newBuilder()
                .setUid(player.getUid())
                .setNickname(player.getNickname() == null ? "" : player.getNickname())
                .setSignature(player.getSignature() == null ? "" : player.getSignature())
                .setNameCardId(player.getNameCardId())
                .setBeyondProfilePicture(picture(player))
                .setProfilePicture(
                        ProfilePictureHelper.toProto(player.getHeadImage()).toBuilder()
                                .setProfileFrameId(player.getProfileFrameId()))
                .build();
    }

    public static _BeyondProfilePicture picture(Player player) {
        int id = player.getBeyondProfilePictureId();
        // The installed default Beyond mannequin portrait. Do not turn it into a photo slot.
        if (id == 0 && BeyondProfilePictureTable.find(900003) != null) id = 900003;
        return _BeyondProfilePicture.newBuilder().setProfilePictureId(id).build();
    }

    public static _BeyondPlayerInfo presence(Player player) {
        boolean inHall =
                GameData.getBeyondHallDataMap().values().stream()
                        .anyMatch(hall -> hall.getMainSceneId() == player.getSceneId());
        return _BeyondPlayerInfo.newBuilder()
                .setUid(player.getUid())
                .setOnlineState(
                        player.getSession() != null
                                ? _BeyondPlayerInfo.OLNNFFJAAPM.OLNNFFJAAPM_ONLINE
                                : _BeyondPlayerInfo.OLNNFFJAAPM.OLNNFFJAAPM_OFFLINE)
                .setWorldType(
                        inHall
                                ? _BeyondPlayerInfo.EMLLHGLCCJJ.EMLLHGLCCJJ_BEYOND
                                : _BeyondPlayerInfo.EMLLHGLCCJJ.EMLLHGLCCJJ_TEYVAT)
                .build();
    }
}
