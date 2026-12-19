package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.SetPlayerSignatureReqOuterClass.SetPlayerSignatureReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSetPlayerSignatureRsp;

@Opcodes(PacketOpcodes.SetPlayerSignatureReq)
public class HandlerSetPlayerSignatureReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        SetPlayerSignatureReq req = SetPlayerSignatureReq.parseFrom(payload);
        var player = session.getPlayer();
        if (!req.getSignature().equals(player.getSignature())) {
            player.setSignature(req.getSignature());
            player.save();
        }
        session.send(new PacketSetPlayerSignatureRsp(player));
    }
}
