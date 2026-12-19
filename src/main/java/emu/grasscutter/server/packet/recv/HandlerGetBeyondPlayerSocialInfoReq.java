package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.beyond.BeyondPlayerProfiles;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetBeyondPlayerSocialInfoReq._GetBeyondPlayerSocialInfoReq;
import emu.grasscutter.net.proto.GetBeyondPlayerSocialInfoRsp._GetBeyondPlayerSocialInfoRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.GetBeyondPlayerSocialInfoReq)
public class HandlerGetBeyondPlayerSocialInfoReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var request = _GetBeyondPlayerSocialInfoReq.parseFrom(payload);
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var result = _GetBeyondPlayerSocialInfoRsp.newBuilder().setParam(request.getParam());
        for (int uid : request.getPlayerUidListList().stream().distinct().toList()) {
            var player = BeyondPlayerProfiles.resolve(session, uid);
            if (player == null) result.addInvalidPlayerUidList(uid);
            else result.addBeyondPlayerSocialInfoList(BeyondPlayerProfiles.social(player));
        }
        var packet = new BasePacket(PacketOpcodes.GetBeyondPlayerSocialInfoRsp, sequence);
        packet.setData(result);
        session.send(packet);
    }
}
