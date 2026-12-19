package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.WeaponPromoteRspOuterClass.WeaponPromoteRsp;

public class PacketWeaponPromoteRsp extends BasePacket {
    public PacketWeaponPromoteRsp(long targetGuid, Retcode error) {
        super(PacketOpcodes.WeaponPromoteRsp);
        this.setData(
                WeaponPromoteRsp.newBuilder()
                        .setTargetWeaponGuid(targetGuid)
                        .setRetcode(error.getNumber()));
    }

    public PacketWeaponPromoteRsp(GameItem item, int oldPromoteLevel) {
        super(PacketOpcodes.WeaponPromoteRsp);

        WeaponPromoteRsp proto =
                WeaponPromoteRsp.newBuilder()
                        .setTargetWeaponGuid(item.getGuid())
                        .setCurPromoteLevel(item.getPromoteLevel())
                        .setOldPromoteLevel(oldPromoteLevel)
                        .build();

        this.setData(proto);
    }
}
