package emu.grasscutter.server.packet.recv;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.quest.TeleportData;
import emu.grasscutter.game.world.SceneDummyPoints;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.QuestTransmitReqOuterClass.QuestTransmitReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketQuestTransmitRsp;

@Opcodes(PacketOpcodes.QuestTransmitReq)
public class HandlerQuestTransmitReq extends PacketHandler {
    private static final SceneDummyPoints POINTS = new SceneDummyPoints();

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = QuestTransmitReq.parseFrom(payload);
        var player = session.getPlayer();
        var quest = player.getQuestManager().getQuestById(req.getQuestId());
        boolean result = false;
        if (quest != null && player.getWorld() != null) {
            var point =
                    findPoint(
                            GameData.getTeleportDataMap().get(quest.getSubQuestId()),
                            req.getPointId());
            if (point != null) {
                var position = POINTS.resolve(point.getScene_id(), point.getPos());
                result =
                        position != null
                                && player.getWorld()
                                        .transferPlayerToScene(
                                                player, point.getScene_id(), position);
            }
        }
        session.send(new PacketQuestTransmitRsp(result, req));
    }

    private static TeleportData.TransmitPoint findPoint(TeleportData data, int pointId) {
        if (data == null
                || data.getTransmit_points() == null
                || data.getTransmit_points().isEmpty()) {
            return null;
        }
        if (pointId == 0) return data.getTransmit_points().getFirst();
        return data.getTransmit_points().stream()
                .filter(point -> point != null && point.getPoint_id() == pointId)
                .findFirst()
                .orElse(null);
    }
}
