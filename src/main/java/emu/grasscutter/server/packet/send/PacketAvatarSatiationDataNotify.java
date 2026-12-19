package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarSatiationDataNotifyOuterClass.AvatarSatiationDataNotify;
import emu.grasscutter.net.proto.AvatarSatiationDataOuterClass.AvatarSatiationData;

public class PacketAvatarSatiationDataNotify extends BasePacket {

    public PacketAvatarSatiationDataNotify(Avatar avatar, float finishTime, long penaltyTime) {
        super(PacketOpcodes.AvatarSatiationDataNotify);

        AvatarSatiationData.Builder avatarSatiation =
                AvatarSatiationData.newBuilder()
                        .setAvatarGuid(avatar.getGuid())
                        .setFinishTime(finishTime);

        // Penalty for overeating
        if (penaltyTime > 0) {
            avatarSatiation.setPenaltyFinishTime(penaltyTime);
        }

        avatarSatiation.build();

        AvatarSatiationDataNotify notify =
                AvatarSatiationDataNotify.newBuilder()
                        .addSatiationDataList(0, avatarSatiation)
                        .build();

        this.setData(notify);
    }

    public PacketAvatarSatiationDataNotify(float time, Avatar avatar) {
        super(PacketOpcodes.AvatarSatiationDataNotify);

        float penaltySeconds = avatar.getSatiationPenalty() / 100f;
        var avatarSatiation =
                AvatarSatiationData.newBuilder()
                        .setAvatarGuid(avatar.getGuid())
                        .setFinishTime(time + penaltySeconds + (avatar.getSatiation() / 30f));
        if (penaltySeconds > 0) {
            avatarSatiation.setPenaltyFinishTime(time + penaltySeconds);
        }

        AvatarSatiationDataNotify notify =
                AvatarSatiationDataNotify.newBuilder()
                        .addSatiationDataList(0, avatarSatiation)
                        .build();

        this.setData(notify);
    }
}
