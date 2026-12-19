package emu.grasscutter.server.packet.recv;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.dungeons.enums.DungeonEntryCondCombType;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.DungeonEntryBlockReasonOuterClass.DungeonEntryBlockReason;
import emu.grasscutter.net.proto.GetDungeonEntryExploreConditionReqOuterClass.GetDungeonEntryExploreConditionReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketDungeonEntryToBeExploreNotify;
import emu.grasscutter.server.packet.send.PacketGetDungeonEntryExploreConditionRsp;

@Opcodes(PacketOpcodes.GetDungeonEntryExploreConditionReq)
public class HandlerGetDungeonEntryExploreConditionReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = GetDungeonEntryExploreConditionReq.parseFrom(payload);

        var entry = GameData.getDungeonEntryDataMap().get(req.getDungeonEntryConfigId());
        var player = session.getPlayer();
        if (entry == null
                || entry.getSceneId() != req.getSceneId()
                || entry.getDungeonEntryId() != req.getDungeonEntryScenePointId()) {
            session.send(
                    new PacketGetDungeonEntryExploreConditionRsp(
                            Retcode.RET_DUNGEON_ENTER_FAIL, null, 0));
            return;
        }

        int requiredRank = entry.getLevelCondition();
        int requiredQuest = entry.getQuestCondition();
        boolean rankMet = requiredRank == 0 || player.getLevel() >= requiredRank;
        var quests = player.getQuestManager();
        var quest =
                requiredQuest == 0 || quests == null ? null : quests.getQuestById(requiredQuest);
        boolean questMet =
                requiredQuest == 0
                        || (quest != null && quest.getState() == QuestState.QUEST_STATE_FINISHED);
        boolean eitherCondition =
                requiredRank > 0
                        && requiredQuest > 0
                        && entry.getCondComb()
                                == DungeonEntryCondCombType.DUNGEON_ENTRY_COND_COMB_LOGIC_OR;
        if (!entry.isDefaultOpen()
                && !(eitherCondition ? rankMet || questMet : rankMet && questMet)) {
            session.send(
                    new PacketGetDungeonEntryExploreConditionRsp(
                            Retcode.RET_SUCC,
                            rankMet
                                    ? DungeonEntryBlockReason
                                            .DungeonEntryBlockReason_DUNGEON_ENTRY_REASON_QUEST
                                    : DungeonEntryBlockReason
                                            .DungeonEntryBlockReason_DUNGEON_ENTRY_REASON_LEVEL,
                            rankMet ? requiredQuest : requiredRank));
            return;
        }
        session.send(
                new PacketDungeonEntryToBeExploreNotify(
                        req.getDungeonEntryScenePointId(),
                        req.getSceneId(),
                        req.getDungeonEntryConfigId()));
    }
}
