package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.activity.leyline.LeyLineChallengeActivityHandler;
import emu.grasscutter.game.props.ActivityType;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.LeyLineChallengeStartReqOuterClass.LeyLineChallengeStartReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketLeyLineChallengeStartRsp;

@Opcodes(PacketOpcodes.LeyLineChallengeStartReq)
public class HandlerLeyLineChallengeStartReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = LeyLineChallengeStartReq.parseFrom(payload);
        var player = session.getPlayer();

        player
                .getActivityManager()
                .getActivityHandlerAs(
                        ActivityType.NEW_ACTIVITY_LEY_LINE_CHALLENGE, LeyLineChallengeActivityHandler.class)
                .ifPresentOrElse(
                        handler -> handler.startChallenge(player, req.getDifficulty()),
                        () -> session.send(new PacketLeyLineChallengeStartRsp(Retcode.RET_FAIL_VALUE)));
    }
}
