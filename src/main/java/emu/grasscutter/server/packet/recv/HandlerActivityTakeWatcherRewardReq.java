package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ActivityTakeWatcherRewardReqOuterClass;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketActivityTakeWatcherRewardRsp;

@Opcodes(PacketOpcodes.ActivityTakeWatcherRewardReq)
public class HandlerActivityTakeWatcherRewardReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req =
                ActivityTakeWatcherRewardReqOuterClass.ActivityTakeWatcherRewardReq.parseFrom(
                        payload);

        var activityManager = session.getPlayer().getActivityManager();
        var activity =
                activityManager == null
                        ? null
                        : activityManager.getPlayerActivityDataMap().get(req.getActivityId());
        Retcode retcode =
                activity == null || !activityManager.isActivityOpen(req.getActivityId())
                        ? Retcode.RET_ACTIVITY_CLOSE
                        : activity.takeWatcherReward(req.getWatcherId());

        session.send(
                new PacketActivityTakeWatcherRewardRsp(
                        req.getActivityId(), req.getWatcherId(), retcode));
    }
}
