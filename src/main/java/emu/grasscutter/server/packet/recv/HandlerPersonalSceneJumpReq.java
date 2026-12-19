package emu.grasscutter.server.packet.recv;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PersonalSceneJumpReqOuterClass.PersonalSceneJumpReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketPersonalSceneJumpRsp;

@Opcodes(PacketOpcodes.PersonalSceneJumpReq)
public class HandlerPersonalSceneJumpReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        PersonalSceneJumpReq req = PersonalSceneJumpReq.parseFrom(payload);
        var player = session.getPlayer();
        var prevSceneId = player.getSceneId();
        int pointId = req.getPointId();
        var entry =
                pointId > 0 && pointId <= 0xffff
                        ? GameData.getScenePointEntryById(prevSceneId, pointId)
                        : null;
        var point = entry == null ? null : entry.getPointData();
        if (point == null
                || !"PersonalSceneJumpPoint".equals(point.getType())
                || point.getTranPos() == null
                || point.getTranSceneId() <= 0
                || player.getWorld() == null) {
            session.send(new PacketPersonalSceneJumpRsp(Retcode.RET_ENTER_SCENE_FAIL));
            return;
        }

        Position pos = point.getTranPos().clone();
        int sceneId = point.getTranSceneId();
        if (!player.getWorld().transferPlayerToScene(player, sceneId, pos)) {
            session.send(new PacketPersonalSceneJumpRsp(Retcode.RET_ENTER_SCENE_FAIL));
            return;
        }
        player.getScene().setPrevScene(prevSceneId);
        session.send(new PacketPersonalSceneJumpRsp(sceneId, pos));
    }
}
