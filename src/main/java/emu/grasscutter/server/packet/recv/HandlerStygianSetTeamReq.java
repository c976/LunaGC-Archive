package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.activity.leylinechallenge.LeyLineChallengeCombat;
import emu.grasscutter.game.activity.leylinechallenge.StygianProtocol;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.server.game.GameSession;
import java.io.IOException;

/** 7.2.0 LeyLineChallengeSetTeamReq (27097): difficulty = 2, repeated CGIFNLOOHCA team_list = 12. */
@Opcodes(PacketOpcodes.LeyLineChallengeSetTeamReq)
public final class HandlerStygianSetTeamReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var p = session.getPlayer();
        if (p == null) return;
        try {
            int difficulty = StygianProtocol.fields(payload).getOrDefault(2, 0);
            var teams = StygianProtocol.parseTeamList(payload, 12);
            int retcode = LeyLineChallengeCombat.setTeams(p, difficulty, teams);
            session.send(StygianProtocol.setTeamRsp(retcode));
        } catch (IOException invalid) {
            Grasscutter.getLogger()
                    .warn("Invalid Stygian set-team request uid={}: {}", p.getUid(), invalid.getMessage());
            session.send(StygianProtocol.setTeamRsp(14276));
        }
    }
}
