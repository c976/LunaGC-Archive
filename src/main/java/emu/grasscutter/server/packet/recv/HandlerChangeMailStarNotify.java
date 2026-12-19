package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.mail.Mail;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ChangeMailStarNotifyOuterClass.ChangeMailStarNotify;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketMailChangeNotify;
import java.util.ArrayList;
import java.util.List;

@Opcodes(PacketOpcodes.ChangeMailStarNotify)
public class HandlerChangeMailStarNotify extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {

        ChangeMailStarNotify req = ChangeMailStarNotify.parseFrom(payload);

        var player = session.getPlayer();

        var mailHandler = player.getMailHandler();

        int importance = req.getIsStar() ? 1 : 0;
        synchronized (player) {
            List<Mail> updated = new ArrayList<>();
            for (int clientId : req.getMailIdListList()) {
                int index = mailHandler.toInternalMailIndex(clientId);
                Mail message = mailHandler.getMailById(index);
                if (message == null || message.importance == importance) continue;
                message.importance = importance;
                mailHandler.replaceMailByIndex(index, message);
                updated.add(message);
            }

            if (!updated.isEmpty()) session.send(new PacketMailChangeNotify(player, updated));
        }
    }
}
