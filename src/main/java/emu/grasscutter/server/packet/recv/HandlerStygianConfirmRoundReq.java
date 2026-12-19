package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.activity.leylinechallenge.LeyLineChallengeCombat;
import emu.grasscutter.game.activity.leylinechallenge.StygianProtocol;
import emu.grasscutter.game.activity.leylinechallenge.StygianRoundRequest;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.server.game.GameSession;
import java.io.IOException;

/** 7.2.0 LeyLineChallengeSetRoundTeamReq (GDOHIHDCLIO, 21181) -> 25464. */
@Opcodes(PacketOpcodes.LeyLineChallengeSetRoundTeamReq)
public final class HandlerStygianConfirmRoundReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var p = session.getPlayer();
        if (p == null) return;
        try {
            var request = StygianRoundRequest.parse(payload);
            int result = LeyLineChallengeCombat.confirmRound(p, request);
            session.send(StygianProtocol.setRoundTeamRsp(result));
            Grasscutter.getLogger()
                    .info(
                            "Stygian confirm round uid={} round={} avatars={} hasTeam={} result={}",
                            p.getUid(),
                            request.round(),
                            request.avatars(),
                            request.hasTeam(),
                            result);
        } catch (IOException invalid) {
            Grasscutter.getLogger()
                    .warn("Invalid Stygian round request uid={}: {}", p.getUid(), invalid.getMessage());
            session.send(StygianProtocol.setRoundTeamRsp(14276));
        }
    }
}
