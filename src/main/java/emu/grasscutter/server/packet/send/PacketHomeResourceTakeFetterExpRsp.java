package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.home.GameHome;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.HomeResourceOuterClass.HomeResource;
import emu.grasscutter.net.proto.HomeResourceTakeFetterExpRspOuterClass;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketHomeResourceTakeFetterExpRsp extends BasePacket {
    public PacketHomeResourceTakeFetterExpRsp(GameHome home, Retcode retcode) {
        super(PacketOpcodes.HomeResourceTakeFetterExpRsp);

        var fetterExp =
                HomeResource.newBuilder()
                        .setNextRefreshTime(home.getNextUpdateTime())
                        .setStoreLimit(home.getMaxFetter(home.getLevel()))
                        .setStoreValue(home.getStoredFetterExp())
                        .build();

        var proto =
                HomeResourceTakeFetterExpRspOuterClass.HomeResourceTakeFetterExpRsp.newBuilder()
                        .setFetterExp(fetterExp)
                        .setRetcode(retcode.getNumber())
                        .build();

        this.setData(proto);
    }
}
