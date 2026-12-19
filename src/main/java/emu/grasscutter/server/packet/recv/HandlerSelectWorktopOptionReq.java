package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.dungeons.fallback.MissingDomainFallbackManager;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SelectWorktopOptionReqOuterClass.SelectWorktopOptionReq;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSelectWorktopOptionRsp;

@Opcodes(PacketOpcodes.SelectWorktopOptionReq)
public class HandlerSelectWorktopOptionReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        SelectWorktopOptionReq req = SelectWorktopOptionReq.parseFrom(payload);

        var retcode = Retcode.RET_FAIL;
        try {
            var player = session.getPlayer();
            var scene = player.getScene();
            var entity = scene == null ? null : scene.getEntityById(req.getGadgetEntityId());

            if (!(entity instanceof EntityGadget gadget)) {
                retcode = Retcode.RET_GADGET_NOT_EXIST;
                return;
            }

            if (gadget.getContent()
                    instanceof emu.grasscutter.game.entity.gadget.GadgetLiyueJadeMaterials jade) {
                retcode =
                        jade.openCage(player, req.getOptionId())
                                ? Retcode.RET_SUCC
                                : Retcode.RET_WORKTOP_OPTION_NOT_EXIST;
                return;
            }
            if (!(gadget.getContent() instanceof GadgetWorktop worktop)
                    || !worktop.getWorktopOptions().contains(req.getOptionId())) {
                retcode = Retcode.RET_WORKTOP_OPTION_NOT_EXIST;
                return;
            }

            // Andrius first: avoid lua suite-3 CreateMonster stacking a second boss.
            if (emu.grasscutter.game.world.AndriusTrialStartHelper.tryStart(
                    player, gadget, req.getOptionId())) {
                retcode = Retcode.RET_SUCC;
                return;
            }

            // Ley-line encounters dispatch their original EVENT_SELECT_OPTION once.
            // Do not also deliver the legacy EVENT_SELECT_OPTION trigger.
            boolean notifyLua =
                    !(scene.getBlossomManager() != null
                            && scene.getBlossomManager()
                                    .isAuthoredWorktop(gadget.getGroupId(), gadget.getGadgetId())
                            && req.getOptionId() == 187);
            scene.selectWorktopOptionWith(req);
            if (notifyLua) {
                scene.getScriptManager()
                        .callEvent(
                                new ScriptArgs(
                                        entity.getGroupId(),
                                        EventType.EVENT_SELECT_OPTION,
                                        entity.getConfigId(),
                                        req.getOptionId()));
            }
            session.getPlayer()
                    .getQuestManager()
                    .queueEvent(
                            QuestContent.QUEST_CONTENT_WORKTOP_SELECT,
                            entity.getConfigId(),
                            req.getOptionId());

            MissingDomainFallbackManager.handleSelectWorktopOption(
                    session.getPlayer().getScene(), entity, req.getOptionId());

            // Secret-realm entrance: the option enters the domain. This is the private-server F
            // fallback;
            // officially it goes through the activity page EnterReq.
            if (entity instanceof EntityGadget leyGadget
                    && emu.grasscutter.game.activity.leylinechallenge.LeyLineChallengeGroupLoader
                            .isEntranceGadget(leyGadget)
                    && req.getOptionId()
                            == emu.grasscutter.game.activity.leylinechallenge
                                    .LeyLineChallengeGroupLoader.ENTER_OPTION_ID) {
                emu.grasscutter.game.activity.leylinechallenge.LeyLineChallengeEnterFlow.enter(
                        session.getPlayer(), 1, true);
            }
            retcode = Retcode.RET_SUCC;
        } finally {
            // Always send packet
            session.send(
                    new PacketSelectWorktopOptionRsp(
                            req.getGadgetEntityId(), req.getOptionId(), retcode));
        }
    }
}
