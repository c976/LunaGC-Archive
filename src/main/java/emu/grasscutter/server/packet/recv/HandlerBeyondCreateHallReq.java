package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketBeyondCreateHallRsp;

/** An archive must exist before a personal hall can be created. */
@Opcodes(PacketOpcodes._BeyondCreateHallReq)
public final class HandlerBeyondCreateHallReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        session.send(
                new PacketBeyondCreateHallRsp(
                        0L, Retcode.RET_HALL_ARCHIVE_NOT_EXIST_VALUE, sequence));
    }
}
