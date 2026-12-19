package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.beyond.BeyondGachaCatalog;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetBeyondGachaInfoReqOuterClass.GetBeyondGachaInfoReq;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameSession;

/** Resource-backed local banner display; does not invent official draw weights. */
@Opcodes(PacketOpcodes.GetBeyondGachaInfoReq)
public final class HandlerGetBeyondGachaInfoReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        GetBeyondGachaInfoReq.parseFrom(payload);
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var packet = new BasePacket(PacketOpcodes._GetBeyondGachaInfoRsp, sequence);
        packet.setData(BeyondGachaCatalog.info());
        session.send(packet);
    }
}
