package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.activity.leylinechallenge.LeyLineChallengeCombat;
import emu.grasscutter.game.activity.leylinechallenge.StygianProtocol;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.server.game.GameSession;

/** 7.2.0 LeyLineChallengeRetryReq (KEDNMKDFBKC, 6042) -> 29973. */
@Opcodes(PacketOpcodes.LeyLineChallengeRetryReq)
public final class HandlerStygianRetryReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var p = session.getPlayer();
        if (p == null) return;
        int retcode = LeyLineChallengeCombat.retryRound(p);
        session.send(StygianProtocol.retryRsp(retcode));
    }
}
