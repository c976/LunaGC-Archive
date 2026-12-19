package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.expedition.ExpeditionHelper;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarExpeditionBasicInfo._AvatarExpeditionBasicInfo;
import emu.grasscutter.net.proto.AvatarExpeditionStartReqOuterClass.AvatarExpeditionStartReq;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketAvatarExpeditionAllDataRsp;
import emu.grasscutter.server.packet.send.PacketAvatarExpeditionDataNotify;
import emu.grasscutter.server.packet.send.PacketAvatarExpeditionStartRsp;
import emu.grasscutter.utils.Utils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Opcodes(PacketOpcodes.AvatarExpeditionStartReq)
public class HandlerAvatarExpeditionStartReq extends PacketHandler {
    // These are the timeRewardVec options for every supported 7.2 expedition spot.
    private static final Set<Integer> SUPPORTED_HOURS = Set.of(4, 8, 12, 20);

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        AvatarExpeditionStartReq req = AvatarExpeditionStartReq.parseFrom(payload);
        var player = session.getPlayer();

        int clientSeq = 0;
        try {
            if (header != null && header.length > 0) {
                clientSeq = PacketHead.parseFrom(header).getClientSequenceId();
            }
        } catch (Exception ignored) {
        }

        var assignments = req.getBasicInfoListList();
        PacketAvatarExpeditionStartRsp startRsp;
        PacketAvatarExpeditionDataNotify dataNotify;
        PacketAvatarExpeditionAllDataRsp allDataRsp;
        synchronized (player) {
            int slotLimit = player.getExpeditionLimit();
            var retcode = startBatch(player, assignments, slotLimit);
            var expeditions = player.getExpeditionInfo();
            // A successful start must echo the basic info list to refresh the open UI.
            startRsp =
                    new PacketAvatarExpeditionStartRsp(
                            expeditions,
                            retcode == Retcode.RET_SUCC ? assignments : List.of(),
                            retcode);
            dataNotify = new PacketAvatarExpeditionDataNotify(expeditions);
            allDataRsp = new PacketAvatarExpeditionAllDataRsp(expeditions, slotLimit);
        }
        if (clientSeq > 0) {
            startRsp.buildHeader(clientSeq);
        }
        session.send(startRsp);
        session.send(dataNotify);
        session.send(allDataRsp);
    }

    private static Retcode startBatch(
            Player player, List<_AvatarExpeditionBasicInfo> assignments, int slotLimit) {
        var expeditions = player.getExpeditionInfo();
        var spots = ExpeditionHelper.allOpenExpeditionIds();
        var seen = new HashSet<Long>();
        var pending = new ArrayList<_AvatarExpeditionBasicInfo>();
        for (var assignment : assignments) {
            long guid = assignment.getAvatarGuid();
            if (guid == 0 || player.getAvatars().getAvatarByGuid(guid) == null) {
                return Retcode.RET_CAN_NOT_FIND_AVATAR;
            }
            if (!seen.add(guid)) return Retcode.RET_DUPLICATE_AVATAR;
            if (!spots.contains(assignment.getExpId())
                    || !SUPPORTED_HOURS.contains(assignment.getHourTime())) {
                return Retcode.RET_FAIL;
            }
            var existing = expeditions.get(guid);
            if (existing == null) {
                pending.add(assignment);
            } else if (existing.getExpId() != assignment.getExpId()
                    || existing.getHourTime() != assignment.getHourTime()) {
                return Retcode.RET_TEAM_AVATAR_IN_EXPEDITION;
            }
            // Replaying the same assignment preserves its original timer and reward status.
        }

        if (pending.isEmpty()) return Retcode.RET_SUCC;
        if ((long) expeditions.size() + pending.size() > slotLimit) {
            return Retcode.RET_AVATAR_EXPEDITION_COUNT_LIMIT;
        }
        int startTime = Utils.getCurrentSeconds();
        for (var assignment : pending) {
            player.addExpeditionInfo(
                    assignment.getAvatarGuid(),
                    assignment.getExpId(),
                    assignment.getHourTime(),
                    startTime);
        }
        player.save();
        return Retcode.RET_SUCC;
    }
}
