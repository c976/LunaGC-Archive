package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarWearFlycloakReqOuterClass.AvatarWearFlycloakReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketAvatarWearFlycloakRsp;

@Opcodes(PacketOpcodes.AvatarWearFlycloakReq)
public class HandlerAvatarWearFlycloakReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        AvatarWearFlycloakReq req = AvatarWearFlycloakReq.parseFrom(payload);

        var player = session.getPlayer();
        var avatars = req.getAvatarGuidListList();
        if (player.getAvatars().wearFlycloak(avatars, req.getFlycloakId())) {
            player.sendPacket(new PacketAvatarWearFlycloakRsp(avatars, req.getFlycloakId()));
        } else {
            player.sendPacket(new PacketAvatarWearFlycloakRsp());
        }
    }
}
