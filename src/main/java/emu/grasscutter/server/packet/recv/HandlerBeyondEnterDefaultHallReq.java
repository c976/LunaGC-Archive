package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.beyond.BeyondHallSystem;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BeyondEnterDefaultHallReqOuterClass.BeyondEnterDefaultHallReq;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketBeyondEnterRandomPublicHallRsp;

@Opcodes(PacketOpcodes.BeyondEnterDefaultHallReq)
public final class HandlerBeyondEnterDefaultHallReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        BeyondEnterDefaultHallReq.parseFrom(payload);
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        Retcode result;
        try {
            result = BeyondHallSystem.enterPublicHall(session.getPlayer());
        } catch (RuntimeException e) {
            Grasscutter.getLogger()
                    .error(
                            "Local public hall transfer failed for {}",
                            session.getPlayer().getUid(),
                            e);
            result = Retcode.RET_HALL_JOIN_SCENE_FAIL;
        }
        session.send(new PacketBeyondEnterRandomPublicHallRsp(result, sequence));
    }
}
