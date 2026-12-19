package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.ability.NatsaurusVehicleHelper;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.CreateVehicleRspOuterClass.CreateVehicleRsp;
import java.util.List;

public class PacketCreateVehicleRsp extends BasePacket {

    public PacketCreateVehicleRsp(
            Player player, int vehicleId, int pointId, Position pos, Position rot) {
        super(PacketOpcodes.CreateVehicleRsp);
        CreateVehicleRsp.Builder proto = CreateVehicleRsp.newBuilder();

        // Eject vehicle members and Kill previous vehicles if there are any
        List<GameEntity> previousVehicles =
                player.getScene().getEntities().values().stream()
                        .filter(entity ->
                                entity instanceof EntityVehicle
                                        && ((EntityVehicle) entity).getGadgetId() == vehicleId
                                        && ((EntityVehicle) entity).getOwner().equals(player))
                        .toList();

        previousVehicles.stream()
                .forEach(entity -> {
                    var vehicle = (EntityVehicle) entity;
                    if (!NatsaurusVehicleHelper.isNatsaurusMount(vehicle)) vehicle.ejectMembers();
                    player.getScene().killEntity(entity, 0);
                });

        EntityVehicle vehicle =
                new EntityVehicle(player.getScene(), player, vehicleId, pointId, pos, rot);
        player.getScene().addEntity(vehicle);

        proto.setVehicleId(vehicleId);
        proto.setEntityId(vehicle.getId());

        this.setData(proto.build());
    }
}
