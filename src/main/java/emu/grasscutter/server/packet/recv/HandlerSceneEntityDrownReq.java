package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PlayerDieTypeOuterClass.PlayerDieType;
import emu.grasscutter.net.proto.SceneEntityDrownReqOuterClass.SceneEntityDrownReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSceneEntityDrownRsp;

@Opcodes(PacketOpcodes.SceneEntityDrownReq)
public class HandlerSceneEntityDrownReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        SceneEntityDrownReq req = SceneEntityDrownReq.parseFrom(payload);

        var player = session.getPlayer();
        var scene = player == null ? null : player.getScene();
        if (scene == null) {
            return;
        }
        GameEntity entity = scene.getEntityById(req.getEntityId());

        if (entity == null
                || !(entity instanceof EntityMonster || entity instanceof EntityAvatar)) {
            return;
        }

        if (entity instanceof EntityAvatar avatar) {
            if (avatar.getPlayer() != player || !avatar.isAlive()) {
                return;
            }
            player.getStaminaManager()
                    .killAvatar(session, avatar, PlayerDieType.PlayerDieType_PLAYER_DIE_DRAWN);
        } else {
            entity.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 0);

            // TODO: make a list somewhere of all entities to remove per tick rather than one by one
            scene.killEntity(entity, 0);
        }
        scene.broadcastPacket(new PacketSceneEntityDrownRsp(req.getEntityId()));
    }
}
