package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetShopReqOuterClass.GetShopReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketGetShopRsp;

@Opcodes(PacketOpcodes.GetShopReq)
public class HandlerGetShopReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        GetShopReq req = GetShopReq.parseFrom(payload);

        var player = session.getPlayer();
        PacketGetShopRsp response;
        // Building the listing also refreshes the same counters used by purchases.
        synchronized (player.getInventory()) {
            response = new PacketGetShopRsp(player, req.getShopType());
        }
        session.send(response);
    }
}
