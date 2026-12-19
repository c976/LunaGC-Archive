package emu.grasscutter.game.friends;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.GameConstants;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.systems.TestPlayers.TestPlayer;
import emu.grasscutter.net.proto.AskAddFriendNotifyOuterClass.AskAddFriendNotify;
import emu.grasscutter.net.proto.AskAddFriendRspOuterClass.AskAddFriendRsp;
import emu.grasscutter.net.proto.DealAddFriendResultTypeOuterClass.DealAddFriendResultType;
import emu.grasscutter.net.proto.DealAddFriendRspOuterClass.DealAddFriendRsp;
import emu.grasscutter.net.proto.FriendBriefOuterClass.FriendBrief;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import java.util.List;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class FriendsListTest {
    private static final DealAddFriendResultType ACCEPT =
            DealAddFriendResultType.DealAddFriendResultType_DEAL_ADD_FRIEND_ACCEPT;
    private static final DealAddFriendResultType DECLINE =
            DealAddFriendResultType.DealAddFriendResultType_DEAL_ADD_FRIEND_REJECT;

    private TestPlayer asker, recipient;
    private Record mine, theirs;

    @BeforeEach
    void setup() {
        var server = TestPlayers.server();
        asker = new TestPlayer(server, 100);
        recipient = new TestPlayer(server, 200);
        mine = new Record(recipient, asker, asker);
        theirs = new Record(asker, recipient, asker);
        recipient.getFriendsList().addPendingFriend(mine);
        asker.getFriendsList().addPendingFriend(theirs);
    }

    @Test
    void acceptClearsBothPendingListsAndMakesFriends() {
        recipient.getFriendsList().handleFriendRequest(asker.getUid(), ACCEPT);

        assertTrue(recipient.getFriendsList().getPendingFriends().isEmpty());
        assertTrue(asker.getFriendsList().getPendingFriends().isEmpty());
        assertSame(mine, recipient.getFriendsList().getFriends().get(asker.getUid()));
        assertSame(theirs, asker.getFriendsList().getFriends().get(recipient.getUid()));
        assertEquals(0, mine.deletes + theirs.deletes);
    }

    @Test
    void declineClearsBothPendingLists() {
        recipient.getFriendsList().handleFriendRequest(asker.getUid(), DECLINE);

        assertTrue(recipient.getFriendsList().getPendingFriends().isEmpty());
        assertTrue(asker.getFriendsList().getPendingFriends().isEmpty());
        assertEquals(1, mine.deletes);
        assertEquals(1, theirs.deletes);
    }

    @Test
    void staleAndRepeatedFriendDecisionsReceiveAReply() throws Exception {
        asker.getFriendsList().handleFriendRequest(recipient.getUid(), ACCEPT);
        var outgoing = DealAddFriendRsp.parseFrom(asker.sent.getLast().getData());
        assertEquals(Retcode.RET_PLAYER_NOT_ASK_FRIEND_VALUE, outgoing.getRetcode());
        assertSame(theirs, asker.getFriendsList().getPendingFriends().get(recipient.getUid()));

        recipient.getFriendsList().handleFriendRequest(asker.getUid(), ACCEPT);
        recipient.getFriendsList().handleFriendRequest(asker.getUid(), ACCEPT);
        var repeated = DealAddFriendRsp.parseFrom(recipient.sent.getLast().getData());
        assertEquals(Retcode.RET_SUCC_VALUE, repeated.getRetcode());
        assertEquals(ACCEPT, repeated.getDealAddFriendResult());
        assertSame(mine, recipient.getFriendsList().getFriends().get(asker.getUid()));

        recipient.getFriendsList().handleFriendRequest(999, DECLINE);
        var missing = DealAddFriendRsp.parseFrom(recipient.sent.getLast().getData());
        assertEquals(Retcode.RET_PLAYER_NOT_ASK_FRIEND_VALUE, missing.getRetcode());
        assertEquals(999, missing.getTargetUid());
    }

    @Test
    void declineAfterTheAskerAlreadyBefriendedReportsAccept() throws Exception {
        asker.getFriendsList().getPendingFriends().remove(recipient.getUid());
        theirs.setIsFriend(true);
        asker.getFriendsList().addFriend(theirs);

        recipient.getFriendsList().handleFriendRequest(asker.getUid(), DECLINE);

        var rsp =
                DealAddFriendRsp.parseFrom(recipient.sent.get(recipient.sent.size() - 1).getData());
        assertEquals(ACCEPT, rsp.getDealAddFriendResult());
        assertTrue(mine.isFriend());
        assertEquals(0, mine.deletes + theirs.deletes);
    }

    @Test
    void repeatedOrInvalidFriendApplicationsReturnAResultWithoutDuplicatingTheRequest()
            throws Exception {
        var friends = asker.getFriendsList();
        friends.sendFriendRequest(recipient.getUid());
        var duplicate = AskAddFriendRsp.parseFrom(asker.sent.getLast().getData());
        assertEquals(recipient.getUid(), duplicate.getTargetUid());
        assertEquals(Retcode.RET_SUCC_VALUE, duplicate.getRetcode());
        assertSame(theirs, friends.getPendingFriends().get(recipient.getUid()));
        assertEquals(1, friends.getPendingFriends().size());
        assertTrue(recipient.sent.isEmpty());

        friends.sendFriendRequest(asker.getUid());
        assertEquals(
                Retcode.RET_CANNOT_ADD_SELF_FRIEND_VALUE,
                AskAddFriendRsp.parseFrom(asker.sent.getLast().getData()).getRetcode());
        friends.sendFriendRequest(GameConstants.SERVER_CONSOLE_UID);
        assertEquals(
                Retcode.RET_PLAYER_NOT_EXIST_VALUE,
                AskAddFriendRsp.parseFrom(asker.sent.getLast().getData()).getRetcode());

        recipient.getFriendsList().handleFriendRequest(asker.getUid(), ACCEPT);
        friends.sendFriendRequest(recipient.getUid());
        assertEquals(
                Retcode.RET_PLAYER_ALREADY_IS_FRIEND_VALUE,
                AskAddFriendRsp.parseFrom(asker.sent.getLast().getData()).getRetcode());
    }

    @Test
    void loadingPendingRequestsNotifiesAnIncomingRequestEvenIfAnOutgoingOneLoadsFirst()
            throws Exception {
        var server = TestPlayers.server();
        var player = new TestPlayer(server, 710001);
        var outgoingTarget = new TestPlayer(server, 710002);
        var incomingSender = new TestPlayer(server, 710003);
        var outgoing = new Record(player, outgoingTarget, player);
        var incoming = new Record(player, incomingSender, incomingSender);

        player.getFriendsList().loadFriendships(List.of(outgoing, incoming));

        assertEquals(2, player.getFriendsList().getPendingFriends().size());
        assertEquals(1, player.sent.size());
        var notify = AskAddFriendNotify.parseFrom(player.sent.getFirst().getData());
        assertEquals(incomingSender.getUid(), notify.getTargetUid());
    }

    @Test
    void offlineProfileLookupsPreserveTheLastActiveTime() throws Exception {
        var server = asker.getSession().getServer();
        var gameServer = Grasscutter.class.getDeclaredField("gameServer");
        gameServer.setAccessible(true);
        var previous = gameServer.get(null);
        gameServer.set(null, server);
        try {
            var profile = mine.getFriendProfile();
            assertSame(asker, profile.getPlayer());
            var lastActiveTime = PlayerProfile.class.getDeclaredField("lastActiveTime");
            lastActiveTime.setAccessible(true);
            lastActiveTime.setInt(profile, 123456);
            server.getPlayers().remove(asker.getUid());

            assertNull(profile.getPlayer());
            assertFalse(mine.isOnline());
            assertEquals(123456, profile.getLastActiveTime());
        } finally {
            gameServer.set(null, previous);
        }
    }

    private static final class Record extends Friendship {
        int deletes;

        Record(Player owner, Player friend, Player asker) {
            super(owner, friend, asker);
        }

        @Override
        public void save() {}

        @Override
        public void delete() {
            deletes++;
        }

        @Override
        public FriendBrief toProto() {
            return FriendBrief.newBuilder().setUid(getFriendId()).build();
        }
    }
}
