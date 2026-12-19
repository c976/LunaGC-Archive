package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.DelMailReqOuterClass.DelMailReq;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.DelMailReq)
public class HandlerDelMailReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {

        DelMailReq req = DelMailReq.parseFrom(payload);

        var player = session.getPlayer();

        var mailHandler = player.getMailHandler();

        synchronized (player) {
            var indexes =
                    req.getMailIdListList().stream()
                            .distinct()
                            .map(mailHandler::toInternalMailIndex)
                            .filter(index -> index >= 0)
                            .toList();
            mailHandler.deleteMail(indexes);
        }
    }
}
