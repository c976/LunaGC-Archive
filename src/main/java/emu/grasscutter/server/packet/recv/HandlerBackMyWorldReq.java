package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.home.HomeWorld;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketBackMyWorldRsp;

@Opcodes(PacketOpcodes.BackMyWorldReq)
public class HandlerBackMyWorldReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var player = session.getPlayer();
        var world = player.getWorld();
        boolean result = false;
        // HomeWorld is also multiplayer, but the home exit restores its own return point.
        if (world instanceof HomeWorld) {
            int prevScene = player.getPrevScene();
            if (prevScene >= 2000 && prevScene <= 2400) prevScene = 3;
            result = session.getServer().getHomeWorldMPSystem().leaveCoop(player, prevScene);
        } else if (world != null && world.isMultiplayer()) {
            result = session.getServer().getMultiplayerSystem().leaveCoop(player);
        }
        session.send(
                new PacketBackMyWorldRsp(result ? 0 : RetcodeOuterClass.Retcode.RET_FAIL_VALUE));
    }
}
