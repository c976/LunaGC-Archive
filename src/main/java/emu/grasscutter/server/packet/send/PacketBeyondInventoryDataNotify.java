package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.beyond.BeyondInventorySystem;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;

public final class PacketBeyondInventoryDataNotify extends BasePacket {
    public PacketBeyondInventoryDataNotify(Player player) {
        super(PacketOpcodes.BeyondInventoryDataNotify);
        setData(BeyondInventorySystem.snapshot(player));
    }
}
