package emu.grasscutter.server.packet.recv;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.avatar.AvatarStorage;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarExpeditionBasicInfo._AvatarExpeditionBasicInfo;
import emu.grasscutter.net.proto.AvatarExpeditionStartReqOuterClass.AvatarExpeditionStartReq;
import emu.grasscutter.net.proto.AvatarExpeditionStartRspOuterClass.AvatarExpeditionStartRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class AvatarExpeditionStartTest {
    private static final long FIRST = 1001L;
    private static final long SECOND = 1002L;
    private static final long THIRD = 1003L;
    private final List<BasePacket> sent = new ArrayList<>();
    private TestPlayer player;
    private GameSession session;

    @BeforeEach
    void setUp() {
        player = new TestPlayer();
        session =
                new GameSession(null) {
                    @Override
                    public void send(BasePacket packet) {
                        sent.add(packet);
                    }
                };
        session.setPlayer(player);
    }

    @Test
    void identicalRetryKeepsTheTimerAndUnclaimedRewardWhileANewSpotStarts() throws Exception {
        player.addExpeditionInfo(FIRST, 806, 20, 1234);
        var finished = player.getExpeditionInfo(FIRST);
        finished.setState(2);
        var assignments = List.of(assignment(FIRST, 806, 20), assignment(SECOND, 801, 4));

        assertEquals(assignments, request(assignments).getExpeditionBasicInfoListList());
        assertEquals(2, player.getExpeditionInfo().size());
        assertSame(finished, player.getExpeditionInfo(FIRST));
        assertEquals(1234, finished.getStartTime());
        assertEquals(2, finished.getState());
        var newlyStarted = player.getExpeditionInfo(SECOND);
        assertEquals(801, newlyStarted.getExpId());
        assertEquals(1, newlyStarted.getState());
        assertEquals(1, player.saves);

        var retry = request(assignments);
        assertEquals(Retcode.RET_SUCC_VALUE, retry.getRetcode());
        assertEquals(assignments, retry.getExpeditionBasicInfoListList());
        assertSame(newlyStarted, player.getExpeditionInfo(SECOND));
        assertEquals(1, player.saves);
    }

    @Test
    void malformedBatchIsRejectedBeforeAnyAssignmentStarts() throws Exception {
        var valid = assignment(FIRST, 101, 4);
        assertEquals(
                Retcode.RET_CAN_NOT_FIND_AVATAR_VALUE,
                request(List.of(valid, assignment(9999, 102, 4))).getRetcode());
        assertEquals(
                Retcode.RET_DUPLICATE_AVATAR_VALUE, request(List.of(valid, valid)).getRetcode());
        assertEquals(
                Retcode.RET_FAIL_VALUE,
                request(List.of(valid, assignment(SECOND, 999, 4))).getRetcode());
        assertEquals(
                Retcode.RET_FAIL_VALUE,
                request(List.of(valid, assignment(SECOND, 102, 0))).getRetcode());
        assertTrue(player.getExpeditionInfo().isEmpty());
        assertEquals(0, player.saves);
    }

    @Test
    void conflictingOrOversizedBatchKeepsAllExistingAssignments() throws Exception {
        player.addExpeditionInfo(FIRST, 101, 4, 4321);
        var existing = player.getExpeditionInfo(FIRST);
        var existingAssignment = assignment(FIRST, 101, 4);
        var second = assignment(SECOND, 102, 8);
        var conflicting = request(List.of(second, assignment(FIRST, 103, 4)));
        assertEquals(Retcode.RET_TEAM_AVATAR_IN_EXPEDITION_VALUE, conflicting.getRetcode());
        assertTrue(conflicting.getExpeditionBasicInfoListList().isEmpty());
        var oversized = request(List.of(existingAssignment, second, assignment(THIRD, 103, 12)));
        assertEquals(Retcode.RET_AVATAR_EXPEDITION_COUNT_LIMIT_VALUE, oversized.getRetcode());
        assertTrue(oversized.getExpeditionBasicInfoListList().isEmpty());
        assertEquals(Set.of(FIRST), player.getExpeditionInfo().keySet());
        assertSame(existing, player.getExpeditionInfo(FIRST));
        assertEquals(4321, existing.getStartTime());
        assertEquals(0, player.saves);
    }

    private AvatarExpeditionStartRsp request(List<_AvatarExpeditionBasicInfo> assignments)
            throws Exception {
        sent.clear();
        new HandlerAvatarExpeditionStartReq()
                .handle(
                        session,
                        PacketHead.newBuilder().setClientSequenceId(42).build().toByteArray(),
                        AvatarExpeditionStartReq.newBuilder()
                                .addAllBasicInfoList(assignments)
                                .build()
                                .toByteArray());
        assertEquals(
                List.of(
                        PacketOpcodes.AvatarExpeditionStartRsp,
                        PacketOpcodes.AvatarExpeditionDataNotify,
                        PacketOpcodes.AvatarExpeditionAllDataRsp),
                sent.stream().map(BasePacket::getOpcode).toList());
        var packet = sent.getFirst();
        assertEquals(42, PacketHead.parseFrom(packet.getHeader()).getClientSequenceId());
        return AvatarExpeditionStartRsp.parseFrom(packet.getData());
    }

    private static _AvatarExpeditionBasicInfo assignment(long guid, int spot, int hours) {
        return _AvatarExpeditionBasicInfo.newBuilder()
                .setAvatarGuid(guid)
                .setExpId(spot)
                .setHourTime(hours)
                .build();
    }

    private static class TestPlayer extends Player {
        private final AvatarStorage avatars =
                new AvatarStorage(this) {
                    private final Avatar owned = new Avatar();

                    @Override
                    public Avatar getAvatarByGuid(long guid) {
                        return guid == FIRST || guid == SECOND || guid == THIRD ? owned : null;
                    }
                };
        private int saves;

        @Override
        public AvatarStorage getAvatars() {
            return avatars;
        }

        @Override
        public int getExpeditionLimit() {
            return 2;
        }

        @Override
        public void save() {
            saves++;
        }
    }
}
