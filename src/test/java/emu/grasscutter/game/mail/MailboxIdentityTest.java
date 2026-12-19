package emu.grasscutter.game.mail;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.DelMailReqOuterClass.DelMailReq;
import emu.grasscutter.net.proto.DelMailRspOuterClass.DelMailRsp;
import emu.grasscutter.net.proto.GetAllMailResultNotifyOuterClass.GetAllMailResultNotify;
import emu.grasscutter.net.proto.MailChangeNotifyOuterClass.MailChangeNotify;
import emu.grasscutter.net.proto.MailDataOuterClass.MailData;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerDelMailReq;
import emu.grasscutter.server.packet.send.PacketGetAllMailResultNotify;
import emu.grasscutter.server.packet.send.PacketMailChangeNotify;
import java.util.ArrayList;
import java.util.List;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class MailboxIdentityTest {
    @Test
    void removedMailIdsCannotPointAtAnotherLetterAfterTheListCompacts() throws Exception {
        var player = new Player();
        var handler = player.getMailHandler();
        var first = new Mail();
        var second = new Mail();
        var id = new ObjectId();
        var field = Mail.class.getDeclaredField("id");
        field.setAccessible(true);
        field.set(first, id);
        handler.getMail().addAll(List.of(first, second));

        assertEquals(List.of(1, 2), listIds(player));
        assertEquals(1, handler.removeLoadedMail(id));
        assertEquals(-1, handler.toInternalMailIndex(1));
        assertEquals(0, handler.toInternalMailIndex(2));
        handler.getMail().add(new Mail());
        assertEquals(List.of(2, 3), listIds(player));
        var update =
                MailChangeNotify.parseFrom(new PacketMailChangeNotify(player, second).getData());
        assertEquals(2, update.getMailList(0).getMailId());
    }

    @Test
    void playerDeletionCannotRemoveProtectedAnnouncements() throws Exception {
        var player = new Player();
        var packets = new ArrayList<BasePacket>();
        var session =
                new GameSession(null) {
                    @Override
                    public void send(BasePacket packet) {
                        packets.add(packet);
                    }
                };
        session.setPlayer(player);

        var announcement = SystemMailHelper.newSystemMail();
        announcement.mailContent.title = SystemMailHelper.normalizeTitle("Maintenance");
        player.getAllMail().add(announcement);
        int id = player.getMailHandler().getClientMailId(announcement);
        var request = DelMailReq.newBuilder().addMailIdList(id).build();
        new HandlerDelMailReq().handle(session, null, request.toByteArray());

        var response = DelMailRsp.parseFrom(packets.getFirst().getData());
        assertEquals(Retcode.RET_FAIL_VALUE, response.getRetcode());
        assertTrue(response.getMailIdListList().isEmpty());
        assertSame(announcement, player.getAllMail().getFirst());
        assertEquals(id, player.getMailHandler().getClientMailId(announcement));
        assertEquals(1, packets.size());
    }

    private static List<Integer> listIds(Player player) throws Exception {
        return GetAllMailResultNotify.parseFrom(
                        new PacketGetAllMailResultNotify(player, false).getData())
                .getMailListList()
                .stream()
                .map(MailData::getMailId)
                .toList();
    }
}
