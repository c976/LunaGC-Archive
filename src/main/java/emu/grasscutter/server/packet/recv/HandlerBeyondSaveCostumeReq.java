package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.beyond.BeyondAvatarSystem;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.BeyondAvatarAppearanceNotifyOuterClass.BeyondAvatarAppearanceNotify;
import emu.grasscutter.net.proto.BeyondSaveCostumeReqOuterClass.BeyondSaveCostumeReq;
import emu.grasscutter.net.proto.BeyondSaveCostumeRspOuterClass.BeyondSaveCostumeRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketBeyondAvatarCostumeDataNotify;

@Opcodes(PacketOpcodes.BeyondSaveCostumeReq)
public final class HandlerBeyondSaveCostumeReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var request = BeyondSaveCostumeReq.parseFrom(payload);
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var player = session.getPlayer();
        var avatar = player.getAvatars().getAvatarByGuid(request.getAvatarGuid());
        var result =
                avatar == null
                        ? Retcode.RET_CAN_NOT_FIND_AVATAR
                        : request.getSourceStyleIndex() != 0
                                ? Retcode.RET_BEYOND_COSTUME_SETTING_INVALID
                                : BeyondAvatarSystem.saveOutfit(
                                        player, avatar, request.getCostumeSetDetail());
        var packet = new BasePacket(PacketOpcodes.BeyondSaveCostumeRsp, sequence);
        packet.setData(
                BeyondSaveCostumeRsp.newBuilder()
                        .setRetcode(result.getNumber())
                        .setSaveRequestId(request.getSaveRequestId())
                        .setAvatarGuid(request.getAvatarGuid())
                        .setSourceStyleIndex(request.getSourceStyleIndex())
                        .setDataIndex(0));
        session.send(packet);
        if (result == Retcode.RET_SUCC) {
            session.send(new PacketBeyondAvatarCostumeDataNotify(player));
            var appearance = new BasePacket(PacketOpcodes.BeyondAvatarAppearanceNotify);
            appearance.setData(
                    BeyondAvatarAppearanceNotify.newBuilder()
                            .setAvatarGuid(avatar.getGuid())
                            .setCostumeSet(BeyondAvatarSystem.outfit(avatar)));
            if (player.getScene() != null) player.getScene().broadcastPacket(appearance);
            else session.send(appearance);
        }
    }
}
