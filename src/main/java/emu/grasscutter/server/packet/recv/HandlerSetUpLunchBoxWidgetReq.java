package emu.grasscutter.server.packet.recv;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.inventory.MaterialType;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.LunchBoxDataOuterClass.LunchBoxData;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SetUpLunchBoxWidgetReqOuterClass;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSetUpLunchBoxWidgetRsp;

@Opcodes(PacketOpcodes.SetUpLunchBoxWidgetReq)
public class HandlerSetUpLunchBoxWidgetReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = SetUpLunchBoxWidgetReqOuterClass.SetUpLunchBoxWidgetReq.parseFrom(payload);

        var player = session.getPlayer();
        synchronized (player) {
            var proposed = req.getLunchBoxData().getSlotMaterialMapMap();
            if (!req.hasLunchBoxData()
                    || proposed.entrySet().stream()
                            .anyMatch(entry ->
                                    entry.getKey() < 0 || !isFoodOrEmpty(entry.getValue()))) {
                var current =
                        LunchBoxData.newBuilder()
                                .putAllSlotMaterialMap(player.getLunchBoxSlots())
                                .build();
                session.send(
                        new PacketSetUpLunchBoxWidgetRsp(current, Retcode.RET_ITEM_NOT_USABLE));
                return;
            }

            player.setLunchBoxSlots(proposed);
            player.save();
            session.send(new PacketSetUpLunchBoxWidgetRsp(req.getLunchBoxData()));
        }
    }

    private static boolean isFoodOrEmpty(int itemId) {
        if (itemId == 0) return true;
        var definition = GameData.getItemDataMap().get(itemId);
        return definition != null && definition.getMaterialType() == MaterialType.MATERIAL_FOOD;
    }
}
