package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.entity.EntityVehicle;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.VehicleInteractReqOuterClass;
import emu.grasscutter.net.proto.VehicleInteractTypeOuterClass.VehicleInteractType;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketVehicleInteractRsp;

@Opcodes(PacketOpcodes.VehicleInteractReq)
public class HandlerVehicleInteractReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        VehicleInteractReqOuterClass.VehicleInteractReq req =
                VehicleInteractReqOuterClass.VehicleInteractReq.parseFrom(payload);
        var player = session.getPlayer();
        var scene = player.getScene();
        var entity = scene == null ? null : scene.getEntityById(req.getEntityId());
        var type = req.getInteractType();
        if (!(entity instanceof EntityVehicle vehicle) || !vehicle.isAlive()) {
            session.send(
                    new PacketVehicleInteractRsp(
                            req.getEntityId(), type, Retcode.RET_GADGET_NOT_VEHICLE));
            return;
        }
        synchronized (vehicle) {
            boolean riding =
                    vehicle.getVehicleMembers().stream()
                            .anyMatch(member -> member.getUid() == player.getUid());
            if (type == VehicleInteractType.VehicleInteractType_VEHICLE_INTERACT_IN
                    || (riding
                            && type
                                    == VehicleInteractType
                                            .VehicleInteractType_VEHICLE_INTERACT_OUT)) {
                if (!riding
                        || type == VehicleInteractType.VehicleInteractType_VEHICLE_INTERACT_OUT) {
                    player.getStaminaManager()
                            .handleVehicleInteractReq(session, vehicle.getId(), type);
                }
                session.send(new PacketVehicleInteractRsp(player, vehicle.getId(), type));
                return;
            }
        }
        session.send(
                new PacketVehicleInteractRsp(req.getEntityId(), type, Retcode.RET_NOT_IN_VEHICLE));
    }
}
