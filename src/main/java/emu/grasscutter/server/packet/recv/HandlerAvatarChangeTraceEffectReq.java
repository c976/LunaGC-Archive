package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarChangeTraceEffectReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketAvatarChangeTraceEffectRsp;

@Opcodes(PacketOpcodes._AvatarChangeTraceEffectReq)
public class HandlerAvatarChangeTraceEffectReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        AvatarChangeTraceEffectReq._AvatarChangeTraceEffectReq req =
                AvatarChangeTraceEffectReq._AvatarChangeTraceEffectReq.parseFrom(payload);
        boolean success =
                session.getPlayer()
                        .getAvatars()
                        .changeTraceEffect(req.getAvatarGuid(), req.getTraceEffectId());
        session.getPlayer()
                .sendPacket(
                        success
                                ? new PacketAvatarChangeTraceEffectRsp(
                                        req.getAvatarGuid(), req.getTraceEffectId())
                                : new PacketAvatarChangeTraceEffectRsp());
    }
}
