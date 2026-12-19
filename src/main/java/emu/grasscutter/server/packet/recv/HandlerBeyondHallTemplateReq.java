package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.BEMPKOCHKCDOuterClass.BEMPKOCHKCD;
import emu.grasscutter.net.proto.NAEJNNLANGMOuterClass.NAEJNNLANGM;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketBeyondHallTemplatesNotify;

@Opcodes(PacketOpcodes.BeyondHallTemplateReq)
public final class HandlerBeyondHallTemplateReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var request = BEMPKOCHKCD.parseFrom(payload);
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        session.send(new PacketBeyondHallTemplatesNotify());
        var packet = new BasePacket(PacketOpcodes.BeyondHallTemplateRsp, sequence);
        packet.setData(
                NAEJNNLANGM
                        .newBuilder()
                        .setCKOMAKMKPCH(request.getCKOMAKMKPCH())
                        .setRetcode(Retcode.RET_HALL_SYSTEM_ARCHIVE_NOT_EXIST_VALUE));
        session.send(packet);
    }
}
