package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.beyond.BeyondPlayerProfiles;
import emu.grasscutter.game.player.BeyondProfilePictureTable;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SetBeyondProfilePictureReqOuterClass.SetBeyondProfilePictureReq;
import emu.grasscutter.net.proto.SetBeyondProfilePictureRspOuterClass.SetBeyondProfilePictureRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketBeyondProfilePictureDataNotify;

@Opcodes(PacketOpcodes.SetBeyondProfilePictureReq)
public final class HandlerSetBeyondProfilePictureReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var request = SetBeyondProfilePictureReq.parseFrom(payload);
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var player = session.getPlayer();
        int result = 0;
        if (request.getJEKNGDGAGGK() || request.getGOLIGBNCFBH() != 0) {
            // No uploaded photo slots exist on this server. The observed built-in request is 0/0.
            result = Retcode.RET_BEYOND_PROFILE_PICTURE_NO_CUSTOM_VALUE;
        } else if (BeyondProfilePictureTable.find(request.getProfilePictureId()) == null) {
            result = Retcode.RET_PROFILE_PICTURE_NOT_UNLOCKED_VALUE;
        } else {
            player.setBeyondProfilePictureId(request.getProfilePictureId());
        }
        var packet = new BasePacket(PacketOpcodes.SetBeyondProfilePictureRsp, sequence);
        packet.setData(
                SetBeyondProfilePictureRsp.newBuilder()
                        .setRetcode(result)
                        .setProfilePictureId(
                                BeyondPlayerProfiles.picture(player).getProfilePictureId()));
        session.send(packet);
        if (result == 0) session.send(new PacketBeyondProfilePictureDataNotify(player));
    }
}
