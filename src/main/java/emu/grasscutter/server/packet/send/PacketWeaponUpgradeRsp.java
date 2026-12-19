package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.WeaponUpgradeRspOuterClass.WeaponUpgradeRsp;
import java.util.List;

public class PacketWeaponUpgradeRsp extends BasePacket {
    public PacketWeaponUpgradeRsp(long targetGuid, Retcode error) {
        super(PacketOpcodes.WeaponUpgradeRsp);
        this.setData(
                WeaponUpgradeRsp.newBuilder()
                        .setTargetWeaponGuid(targetGuid)
                        .setRetcode(error.getNumber()));
    }

    public PacketWeaponUpgradeRsp(GameItem item, int oldLevel, List<ItemParam> leftoverOres) {
        super(PacketOpcodes.WeaponUpgradeRsp);

        WeaponUpgradeRsp proto =
                WeaponUpgradeRsp.newBuilder()
                        .setTargetWeaponGuid(item.getGuid())
                        .setCurLevel(item.getLevel())
                        .setOldLevel(oldLevel)
                        .addAllItemParamList(leftoverOres)
                        .build();

        this.setData(proto);
    }
}
