package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.home.HomeWorld;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.HomeUpdateArrangementInfoReqOuterClass;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.*;

@Opcodes(PacketOpcodes.HomeUpdateArrangementInfoReq)
public class HandlerHomeUpdateArrangementInfoReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req =
                HomeUpdateArrangementInfoReqOuterClass.HomeUpdateArrangementInfoReq.parseFrom(
                        payload);

        var player = session.getPlayer();
        if (!(player.getWorld() instanceof HomeWorld world) || world != player.getCurHomeWorld()) {
            session.send(
                    new PacketHomeUpdateArrangementInfoRsp(
                            Retcode.RET_HOME_PLAYER_NOT_IN_HOME_WORLD_VALUE));
            return;
        }
        if (world.getHost().getUid() != player.getUid()) {
            session.send(
                    new PacketHomeUpdateArrangementInfoRsp(
                            Retcode.RET_HOME_PLAYER_NOT_IN_SELF_HOME_WORLD_VALUE));
            return;
        }
        if (!req.hasSceneArrangementInfo()
                || req.getSceneArrangementInfo().getSceneId() != player.getSceneId()) {
            session.send(new PacketHomeUpdateArrangementInfoRsp(Retcode.RET_SVR_ERROR_VALUE));
            return;
        }
        var home = world.getHome();
        var homeScene = home.getHomeSceneItem(player.getSceneId());

        var roomSceneId = homeScene.getRoomSceneId();
        homeScene.update(req.getSceneArrangementInfo(), player);
        // Persist accepted furniture even if an optional companion/map refresh fails.
        home.save();

        try {
            if (roomSceneId != homeScene.getRoomSceneId()) {
                home.onMainHouseChanged();
            }
            world.getModuleManager().onUpdateArrangement();
            session.send(new PacketHomeAvatarRewardEventNotify(player));
            session.send(new PacketHomeBasicInfoNotify(player, player.isInEditMode()));
            session.send(new PacketHomeAvatarTalkFinishInfoNotify(player));
            session.send(new PacketHomeAvatarSummonAllEventNotify(player));
        } catch (RuntimeException exception) {
            Grasscutter.getLogger()
                    .warn(
                            "Saved home arrangement for player {}, but could not refresh home events",
                            player.getUid(),
                            exception);
        }
        try {
            session.send(new PacketHomeMarkPointNotify(player));
        } catch (RuntimeException exception) {
            Grasscutter.getLogger()
                    .warn(
                            "Saved home arrangement for player {}, but could not refresh map markers",
                            player.getUid(),
                            exception);
        }

        session.send(new PacketHomeUpdateArrangementInfoRsp());
    }
}
