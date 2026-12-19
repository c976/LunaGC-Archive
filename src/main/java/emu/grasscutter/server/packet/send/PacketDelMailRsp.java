package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.DelMailRspOuterClass.DelMailRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import java.util.List;

public class PacketDelMailRsp extends BasePacket {

    public PacketDelMailRsp(Player player, List<Integer> toDeleteIds) {
        this(player, toDeleteIds, Retcode.RET_SUCC);
    }

    public PacketDelMailRsp(Player player, List<Integer> toDeleteIds, Retcode retcode) {
        super(PacketOpcodes.DelMailRsp);

        DelMailRsp proto =
                DelMailRsp.newBuilder()
                        .setRetcode(retcode.getNumber())
                        .addAllMailIdList(toDeleteIds)
                        .build();

        this.setData(proto);
    }
}
