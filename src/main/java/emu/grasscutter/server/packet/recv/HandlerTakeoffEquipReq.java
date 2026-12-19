package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeoffEquipReqOuterClass.TakeoffEquipReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketTakeoffEquipRsp;

@Opcodes(PacketOpcodes.TakeoffEquipReq)
public class HandlerTakeoffEquipReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        TakeoffEquipReq req = TakeoffEquipReq.parseFrom(payload);

        boolean removed =
                session.getPlayer().getInventory().unequipItem(req.getAvatarGuid(), req.getSlot());
        session.send(
                new PacketTakeoffEquipRsp(
                        req.getAvatarGuid(),
                        req.getSlot(),
                        removed ? Retcode.RET_SUCC : Retcode.RET_FAIL));
    }
}
