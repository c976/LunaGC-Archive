package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.beyond.BeyondHallSystem;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.BeyondLeaveHallReqOuterClass.BeyondLeaveHallReq;
import emu.grasscutter.net.proto.BeyondLeaveHallRspOuterClass.BeyondLeaveHallRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.BeyondLeaveHallReq)
public final class HandlerBeyondLeaveHallReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        BeyondLeaveHallReq.parseFrom(payload);
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        Retcode result;
        try {
            result = BeyondHallSystem.leaveHall(session.getPlayer());
        } catch (RuntimeException error) {
            Grasscutter.getLogger()
                    .error(
                            "Leaving local Beyond hall failed for {}",
                            session.getPlayer().getUid(),
                            error);
            result = Retcode.RET_HALL_JOIN_SCENE_FAIL;
        }
        var packet = new BasePacket(PacketOpcodes.BeyondLeaveHallRsp, sequence);
        packet.setData(BeyondLeaveHallRsp.newBuilder().setRetcode(result.getNumber()));
        session.send(packet);
    }
}
