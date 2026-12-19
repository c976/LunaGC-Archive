package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.activity.leylinechallenge.StygianNativeEntry;
import emu.grasscutter.game.activity.leylinechallenge.StygianProtocol;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.server.game.GameSession;
import java.io.IOException;
import java.util.List;

/** 7.2.0 LeyLineChallengeEnterReq (20391): difficulty = 4, repeated CGIFNLOOHCA team_list = 13. */
@Opcodes(PacketOpcodes.LeyLineChallengeEnterReq)
public final class HandlerStygianStartChallengeReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var p = session.getPlayer();
        if (p == null) return;
        int difficulty = StygianProtocol.fields(payload).getOrDefault(4, 0);
        List<List<Integer>> teams;
        try {
            teams = StygianProtocol.parseTeamList(payload, 13);
        } catch (IOException invalid) {
            Grasscutter.getLogger()
                    .warn("Invalid Stygian enter teams uid={}: {}", p.getUid(), invalid.getMessage());
            session.send(StygianProtocol.enterRsp(14276));
            return;
        }
        int retcode = StygianNativeEntry.enter(p, difficulty, teams);
        session.send(StygianProtocol.enterRsp(retcode));
    }
}
