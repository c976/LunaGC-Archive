package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.expedition.*;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarExpeditionGetRewardReqOuterClass.AvatarExpeditionGetRewardReq;
import emu.grasscutter.net.proto.AvatarExpeditionRewardInfo._AvatarExpeditionRewardInfo;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.*;
import java.util.*;

@Opcodes(PacketOpcodes.AvatarExpeditionGetRewardReq)
public class HandlerAvatarExpeditionGetRewardReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        AvatarExpeditionGetRewardReq req = AvatarExpeditionGetRewardReq.parseFrom(payload);
        var player = session.getPlayer();

        int clientSeq = 0;
        try {
            if (header != null && header.length > 0) {
                clientSeq = PacketHead.parseFrom(header).getClientSequenceId();
            }
        } catch (Exception ignored) {
        }

        synchronized (player) {
            claim(session, req, clientSeq);
        }
    }

    private void claim(GameSession session, AvatarExpeditionGetRewardReq req, int clientSeq) {
        var player = session.getPlayer();
        boolean changed = ExpeditionHelper.refreshFinishedStates(player);
        List<GameItem> allItems = new ArrayList<>();
        List<_AvatarExpeditionRewardInfo> rewardInfos = new ArrayList<>();

        List<Map.Entry<Long, ExpeditionInfo>> toClaim = new ArrayList<>();
        if (req.getIsClaimAll()) {
            for (var entry : player.getExpeditionInfo().entrySet()) {
                if (entry.getValue().getState() == 2) {
                    toClaim.add(entry);
                }
            }
        } else {
            ExpeditionInfo expInfo = player.getExpeditionInfo(req.getAvatarGuid());
            if (expInfo != null && expInfo.getState() == 2) {
                toClaim.add(Map.entry(req.getAvatarGuid(), expInfo));
            }
        }

        List<Long> claimedGuids = new ArrayList<>();
        for (var entry : toClaim) {
            long guid = entry.getKey();
            ExpeditionInfo expInfo = entry.getValue();
            List<GameItem> items;
            try {
                var rolled = ExpeditionHelper.rollRewards(player, expInfo);
                if (rolled.isEmpty()) continue;
                items = rolled.get();
            } catch (IllegalArgumentException
                    | IllegalStateException
                    | ArithmeticException invalidData) {
                continue;
            }
            if (items.isEmpty()) continue;
            allItems.addAll(items);
            rewardInfos.add(PacketAvatarExpeditionGetRewardRsp.toRewardInfo(guid, expInfo, items));
            claimedGuids.add(guid);
        }

        Retcode result = Retcode.RET_AVATAR_EXPEDITION_NO_AVATAR_CAN_TAKE_REWARD;
        if (!allItems.isEmpty()) {
            var delivery = player.getInventory().addItems(allItems, ActionReason.ExpeditionReward);
            if (delivery.allAccepted()) {
                claimedGuids.forEach(player::removeExpeditionInfo);
                changed = true;
                result = Retcode.RET_SUCC;
            } else {
                rewardInfos.clear();
                result = Retcode.RET_ITEM_EXCEED_LIMIT;
            }
        }

        if (changed) player.save();
        var rsp =
                new PacketAvatarExpeditionGetRewardRsp(
                        player.getExpeditionInfo(), rewardInfos, result);
        if (clientSeq > 0) {
            rsp.buildHeader(clientSeq);
        }
        session.send(rsp);
        session.send(new PacketAvatarExpeditionDataNotify(player.getExpeditionInfo()));
        session.send(
                new PacketAvatarExpeditionAllDataRsp(
                        player.getExpeditionInfo(), player.getExpeditionLimit()));
    }
}
