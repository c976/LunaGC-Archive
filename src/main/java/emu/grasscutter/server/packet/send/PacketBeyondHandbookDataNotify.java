package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.beyond.BeyondHandbook;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;

public final class PacketBeyondHandbookDataNotify extends BasePacket {
    public PacketBeyondHandbookDataNotify() {
        super(PacketOpcodes.BeyondHandbookDataNotify);
        setData(BeyondHandbook.initialState());
    }
}
