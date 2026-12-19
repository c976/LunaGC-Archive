package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.mail.Mail;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ReadMailNotifyOuterClass.ReadMailNotify;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketMailChangeNotify;
import java.util.ArrayList;
import java.util.List;

@Opcodes(PacketOpcodes.ReadMailNotify)
public class HandlerReadMailNotify extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {

        ReadMailNotify req = ReadMailNotify.parseFrom(payload);

        var player = session.getPlayer();

        var mailHandler = player.getMailHandler();

        synchronized (player) {
            List<Mail> updated = new ArrayList<>();
            for (int clientId : req.getMailIdListList()) {
                int index = mailHandler.toInternalMailIndex(clientId);
                Mail message = mailHandler.getMailById(index);
                if (message == null || message.isRead) continue;
                message.isRead = true;
                mailHandler.replaceMailByIndex(index, message);
                updated.add(message);
            }

            if (!updated.isEmpty()) session.send(new PacketMailChangeNotify(player, updated));
        }
    }
}
