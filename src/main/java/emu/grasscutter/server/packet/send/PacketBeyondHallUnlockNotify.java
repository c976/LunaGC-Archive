package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.GameData;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.CABLCBALLKDOuterClass.CABLCBALLKD;

/** Built-in private themes offered by this local server; this is distinct from archive metadata. */
public final class PacketBeyondHallUnlockNotify extends BasePacket {
    public PacketBeyondHallUnlockNotify() {
        super(PacketOpcodes.BeyondHallUnlockNotify);
        var themes =
                GameData.getBeyondHallDataMap().values().stream()
                        .filter(hall -> !hall.isPublic())
                        .filter(hall ->
                                GameData.getSceneDataMap().containsKey(hall.getMainSceneId()))
                        .map(hall -> hall.getId())
                        .sorted()
                        .toList();
        setData(CABLCBALLKD.newBuilder().addAllBBBMGBABKKI(themes));
    }
}
