package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.EnterTransPointRegionNotifyOuterClass.EnterTransPointRegionNotify;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.EnterTransPointRegionNotify)
public class HandlerEnterTransPointRegionNotify extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var player = session.getPlayer();
        if (player == null) return;
        int sceneId = 0;
        int pointId = 0;
        try {
            var notify = EnterTransPointRegionNotify.parseFrom(payload);
            sceneId = notify.getSceneId();
            pointId = notify.getPointId();
        } catch (Throwable ignored) {
        }
        player.getSotsManager().handleEnterTransPointRegionNotify(sceneId, pointId);
    }
}
