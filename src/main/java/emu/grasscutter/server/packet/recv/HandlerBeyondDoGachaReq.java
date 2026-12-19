package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.beyond.BeyondGachaCatalog;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.BeyondDoGachaReq._BeyondDoGachaReq;
import emu.grasscutter.net.proto.BeyondDoGachaRsp._BeyondDoGachaRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;

/** Banner display is available; draw weights and guarantees have no local configuration yet. */
@Opcodes(PacketOpcodes._BeyondDoGachaReq)
public final class HandlerBeyondDoGachaReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var request = _BeyondDoGachaReq.parseFrom(payload);
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        boolean known =
                BeyondGachaCatalog.banners().stream()
                        .anyMatch(banner ->
                                banner.getScheduleId() == request.getScheduleId()
                                        && banner.getBeyondGachaType()
                                                == request.getBeyondGachaType());
        int error =
                !known
                        ? Retcode.RET_BEYOND_GACHA_SCHEDULE_INVALID_VALUE
                        : request.getVerifyCode() != BeyondGachaCatalog.VERIFY_CODE
                                ? Retcode.RET_BEYOND_GACHA_VERIFY_CODE_NOT_MATCH_VALUE
                                : Retcode.RET_NOT_FOUND_CONFIG_VALUE;
        var packet = new BasePacket(PacketOpcodes._BeyondDoGachaRsp, sequence);
        packet.setData(
                _BeyondDoGachaRsp.newBuilder()
                        .setBeyondGachaType(request.getBeyondGachaType())
                        .setScheduleId(request.getScheduleId())
                        .setGachaTimes(request.getGachaTimes())
                        .setRetcode(error));
        session.send(packet);
    }
}
