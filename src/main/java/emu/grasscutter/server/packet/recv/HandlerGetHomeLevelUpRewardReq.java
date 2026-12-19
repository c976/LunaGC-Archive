package emu.grasscutter.server.packet.recv;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.InventoryGrantBuilder;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetHomeLevelUpRewardReqOuterClass.GetHomeLevelUpRewardReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketGetHomeLevelUpRewardRsp;
import java.util.*;

@Opcodes(PacketOpcodes.GetHomeLevelUpRewardReq)
public class HandlerGetHomeLevelUpRewardReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int level = GetHomeLevelUpRewardReq.parseFrom(payload).getLevel();
        Player player = session.getPlayer();
        synchronized (player) {
            var home = player.getHome();
            var levelData = GameData.getHomeWorldLevelDataMap().get(level);
            if (level <= 0 || levelData == null || home == null || level > home.getLevel()) {
                session.send(
                        new PacketGetHomeLevelUpRewardRsp(
                                level, Retcode.RET_HOME_CLIENT_PARAM_INVALID));
                return;
            }

            var rewarded = player.getHomeRewardedLevels();
            if (rewarded != null && rewarded.contains(level)) {
                session.send(new PacketGetHomeLevelUpRewardRsp(level, Retcode.RET_SUCC));
                return;
            }

            var data = GameData.getRewardDataMap().get(levelData.getRewardId());
            if (levelData.getRewardId() <= 0 || data == null) {
                session.send(new PacketGetHomeLevelUpRewardRsp(level, Retcode.RET_FAIL));
                return;
            }
            var rewards = new ArrayList<GameItem>();
            try {
                for (var item : data.getAllRewardItems()) {
                    rewards.addAll(
                            InventoryGrantBuilder.create(
                                    GameData.getItemDataMap().get(item.getId()),
                                    item.getCount(),
                                    1));
                }
            } catch (IllegalArgumentException invalidReward) {
                session.send(new PacketGetHomeLevelUpRewardRsp(level, Retcode.RET_FAIL));
                return;
            }
            if (!player.getInventory()
                    .addItems(rewards, ActionReason.GetHomeLevelupReward)
                    .allAccepted()) {
                session.send(new PacketGetHomeLevelUpRewardRsp(level, Retcode.RET_FAIL));
                return;
            }

            if (rewarded == null) rewarded = new HashSet<>();
            rewarded.add(level);
            player.setHomeRewardedLevels(rewarded);
            player.save();
            home.onClaimReward(player);
            session.send(new PacketGetHomeLevelUpRewardRsp(level, Retcode.RET_SUCC));
        }
    }
}
