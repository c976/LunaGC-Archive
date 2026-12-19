package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.activity.leylinechallenge.StygianMatchmaking;
import emu.grasscutter.game.activity.leylinechallenge.StygianProtocol;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.server.game.GameSession;

/**
 * 7.2.0 PlayerStartMatchReq (20106):
 *   uint32 mp_play_id = 1;
 *   uint32 dungeon_id = 4;
 *   uint32 match_id = 11;
 *   MatchType.Value match_type = 12;
 */
@Opcodes(PacketOpcodes.PlayerStartMatchReq)
public final class HandlerPlayerStartMatchReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var p = session.getPlayer();
        if (p == null) return;
        var f = StygianProtocol.fields(payload);
        int matchType = f.getOrDefault(12, 0);
        int dungeon = f.getOrDefault(4, 0);
        if (matchType != 1 || dungeon < 20003 || dungeon > 20005) return;
        StygianMatchmaking.of(p.getServer())
                .start(p, matchType, dungeon, f.getOrDefault(1, 0), f.getOrDefault(11, 0));
    }
}
