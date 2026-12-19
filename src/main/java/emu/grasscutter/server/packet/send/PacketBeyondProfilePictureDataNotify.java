package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.beyond.BeyondPlayerProfiles;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BeyondProfilePictureDataNotify._BeyondProfilePictureDataNotify;

/** 7.2 current Beyond portrait. Photo slots are empty until an upload service is implemented. */
public final class PacketBeyondProfilePictureDataNotify extends BasePacket {
    public PacketBeyondProfilePictureDataNotify(Player player) {
        super(PacketOpcodes._BeyondProfilePictureDataNotify);
        setData(
                _BeyondProfilePictureDataNotify.newBuilder()
                        .setBeyondProfilePicture(BeyondPlayerProfiles.picture(player)));
    }
}
