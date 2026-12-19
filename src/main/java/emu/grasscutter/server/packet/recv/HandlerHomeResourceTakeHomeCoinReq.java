package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketHomeResourceNotify;
import emu.grasscutter.server.packet.send.PacketHomeResourceTakeHomeCoinRsp;

@Opcodes(PacketOpcodes.HomeResourceTakeHomeCoinReq)
public class HandlerHomeResourceTakeHomeCoinReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {

        var player = session.getPlayer();
        var result = player.getHome().takeHomeCoin(player);
        session.send(new PacketHomeResourceNotify(player));
        session.send(new PacketHomeResourceTakeHomeCoinRsp(player, result));
    }
}
