package emu.grasscutter.game.managers.blossom;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.dungeons.DomainStatueClaimHelper;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import emu.grasscutter.net.proto.ResinCostTypeOuterClass.ResinCostType;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

/** Verified 7.2 GadgetInteractReq field 1 normal-resin claim multiplier and blossom opcodes (#174). */
final class BlossomClaimProtocolTest {
    @Test
    void fieldOneSelectsSingleOrDoubleNormalResinClaimsForBlossomsAndDomains() throws Exception {
        // Wire bytes: field 1 = 2 (08 02), op_type = FINISH (28 00), resin_cost_type = NORMAL (30 01),
        // gadget_entity_id = 5 (58 05).
        var req = GadgetInteractReq.parseFrom(HexFormat.of().parseHex("0802280030015805"));
        assertTrue(BlossomManager.isClaimFinish(req));
        assertEquals(2, BlossomManager.normalClaimCount(req));
        assertEquals(
                new BlossomManager.ClaimCost(2, 106, 40),
                BlossomManager.claimCost(req.getResinCostType(), 0, BlossomManager.normalClaimCount(req)));
        assertEquals(DomainStatueClaimHelper.ClaimMode.NORMAL_2X, DomainStatueClaimHelper.resolve(req));
    }

    @Test
    void absentFieldOneDefaultsToSingleClaimAndTripleModesStayThreeRolls() {
        var req =
                GadgetInteractReq.newBuilder()
                        .setGadgetEntityId(5)
                        .setOpType(InterOpType.InterOpType_INTER_OP_FINISH)
                        .setResinCostType(ResinCostType.ResinCostType_NORMAL)
                        .build();
        assertEquals(1, BlossomManager.normalClaimCount(req));
        assertEquals(
                new BlossomManager.ClaimCost(1, 106, 20),
                BlossomManager.claimCost(ResinCostType.ResinCostType_NORMAL, 0, 1));
        assertEquals(
                new BlossomManager.ClaimCost(3, 220007, 1),
                BlossomManager.claimCost(ResinCostType.ResinCostType_CONDENSE, 0, 1));
        assertEquals(
                new BlossomManager.ClaimCost(3, 107009, 1),
                BlossomManager.claimCost(ResinCostType.ResinCostType_FRAGILE, 0, 1));
        assertEquals(
                new BlossomManager.ClaimCost(3, 107012, 1),
                BlossomManager.claimCost(ResinCostType.ResinCostType_TIMING, 0, 1));
    }

    @Test
    void worldOwnerBlossomBriefInfoNotifyUsesVerifiedSevenTwoOpcode() {
        assertEquals(20409, PacketOpcodes.WorldOwnerBlossomBriefInfoNotify);
    }
}
