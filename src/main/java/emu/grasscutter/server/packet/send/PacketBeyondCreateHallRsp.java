package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.BeyondCreateHallRsp._BeyondCreateHallRsp;

/** 7.2 NLGGDGMFBIF / 9131. No hall GUID is reported for a failed creation. */
public final class PacketBeyondCreateHallRsp extends BasePacket {
    public static final int OPCODE = PacketOpcodes._BeyondCreateHallRsp;

    public PacketBeyondCreateHallRsp(long hallId, int retcode, int sequence) {
        super(OPCODE, sequence);
        setData(_BeyondCreateHallRsp.newBuilder().setRetcode(retcode).setCreatedHallGuid(hallId));
    }
}
