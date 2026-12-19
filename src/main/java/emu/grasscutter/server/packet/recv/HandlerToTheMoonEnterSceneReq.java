package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.ToTheMoonEnterSceneReq)
public class HandlerToTheMoonEnterSceneReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var head = PacketHead.parseFrom(header);
        var response =
                new BasePacket(PacketOpcodes.ToTheMoonEnterSceneRsp, head.getClientSequenceId());
        response.setData(new byte[0]);
        session.send(response);
    }
}
