package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.activity.leylinechallenge.LeyLineChallengeCombat;
import emu.grasscutter.game.activity.leylinechallenge.StygianProtocol;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.server.game.GameSession;
import java.io.IOException;

/** 7.2.0 LeyLineChallengeStartReq (HCPCKNCIKPN, 26138): repeated CGIFNLOOHCA team_list = 7 -> 3376. */
@Opcodes(PacketOpcodes.LeyLineChallengeStartReq)
public final class HandlerStygianStartBattleReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var p = session.getPlayer();
        if (p == null) return;
        try {
            var teams = StygianProtocol.parseTeamList(payload, 7);
            int retcode = LeyLineChallengeCombat.startBattle(p, teams);
            session.send(StygianProtocol.startRsp(retcode));
        } catch (IOException invalid) {
            Grasscutter.getLogger()
                    .warn("Invalid Stygian start request uid={}: {}", p.getUid(), invalid.getMessage());
            session.send(StygianProtocol.startRsp(14276));
        }
    }
}
