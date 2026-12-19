package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.GetMailItemReqOuterClass.GetMailItemReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketGetMailItemRsp;

@Opcodes(PacketOpcodes.GetMailItemReq)
public class HandlerGetMailItemReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {

        GetMailItemReq req = GetMailItemReq.parseFrom(payload);

        var player = session.getPlayer();

        var mailHandler = player.getMailHandler();

        synchronized (player) {
            var indexes =
                    req.getMailIdListList().stream()
                            .distinct()
                            .map(mailHandler::toInternalMailIndex)
                            .filter(index -> index >= 0)
                            .toList();
            session.send(new PacketGetMailItemRsp(player, indexes));
        }
    }
}
