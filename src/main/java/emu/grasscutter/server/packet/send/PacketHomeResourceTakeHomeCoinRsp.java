package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.HomeResourceOuterClass.HomeResource;
import emu.grasscutter.net.proto.HomeResourceTakeHomeCoinRspOuterClass;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketHomeResourceTakeHomeCoinRsp extends BasePacket {
    public PacketHomeResourceTakeHomeCoinRsp(Player player, Retcode result) {
        super(PacketOpcodes.HomeResourceTakeHomeCoinRsp);

        var home = player.getHome();

        var coin =
                HomeResource.newBuilder()
                        .setNextRefreshTime(home.getNextUpdateTime())
                        .setStoreLimit(home.getMaxCoin(home.getLevel()))
                        .setStoreValue(home.getStoredCoin())
                        .build();

        var proto =
                HomeResourceTakeHomeCoinRspOuterClass.HomeResourceTakeHomeCoinRsp.newBuilder()
                        .setHomeCoin(coin)
                        .setRetcode(result.getNumber())
                        .build();

        this.setData(proto);
    }
}
