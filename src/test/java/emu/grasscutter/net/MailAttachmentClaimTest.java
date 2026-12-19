package emu.grasscutter.net;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.mail.Mail;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.EquipParamOuterClass.EquipParam;
import emu.grasscutter.net.proto.GetMailItemReqOuterClass.GetMailItemReq;
import emu.grasscutter.net.proto.GetMailItemRspOuterClass.GetMailItemRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerGetMailItemReq;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class MailAttachmentClaimTest {
    private static final int MATERIAL = 991662;
    private static final int BLOCKED = 991663;
    private final Map<Integer, ItemData> previous = new HashMap<>();
    private final List<BasePacket> packets = new ArrayList<>();
    private RecordingPlayer player;
    private GameSession session;

    @BeforeEach
    void setup() {
        var gson = new Gson();
        for (int id : List.of(MATERIAL, BLOCKED)) {
            var data =
                    gson.fromJson(
                            "{id:%d,itemType:'ITEM_MATERIAL',materialType:'MATERIAL_NONE',stackLimit:99}"
                                    .formatted(id),
                            ItemData.class);
            previous.put(id, GameData.getItemDataMap().put(id, data));
        }
        player = new RecordingPlayer();
        session =
                new GameSession(null) {
                    @Override
                    public void send(BasePacket packet) {
                        packets.add(packet);
                    }
                };
        session.setPlayer(player);
    }

    @AfterEach
    void restore() {
        previous.forEach((id, value) -> {
            if (value == null) GameData.getItemDataMap().remove(id.intValue());
            else GameData.getItemDataMap().put(id.intValue(), value);
        });
    }

    @Test
    void aRefusedAttachmentKeepsTheWholeMessageAvailableForRetry() throws Exception {
        var mail = addMail(new Mail.MailItem(MATERIAL, 2), new Mail.MailItem(BLOCKED, 3));
        player.inventory.blocked = BLOCKED;

        var refusal = claim(List.of(1));
        assertEquals(Retcode.RET_PACK_EXCEED_MAX_WEIGHT_VALUE, refusal.getRetcode());
        assertTrue(refusal.getMailIdListList().isEmpty());
        assertTrue(refusal.getItemListList().isEmpty());
        assertFalse(mail.isAttachmentGot);
        assertEquals(0, player.savedMail);
        assertTrue(player.inventory.stock.isEmpty());
        assertFalse(
                packets.stream()
                        .anyMatch(packet -> packet.getOpcode() == PacketOpcodes.MailChangeNotify));

        player.inventory.blocked = 0;
        var success = claim(List.of(1, 1));
        assertEquals(List.of(1), success.getMailIdListList());
        assertEquals(
                List.of(2, 3),
                success.getItemListList().stream().map(EquipParam::getItemNum).toList());
        assertEquals(Map.of(MATERIAL, 2, BLOCKED, 3), player.inventory.stock);
        assertTrue(mail.isAttachmentGot);
        assertEquals(1, player.savedMail);

        assertTrue(claim(List.of(1)).getItemListList().isEmpty());
        assertEquals(Map.of(MATERIAL, 2, BLOCKED, 3), player.inventory.stock);
        assertEquals(1, player.savedMail);
    }

    @Test
    void claimAllReportsOnlyTheMessagesThatWereDelivered() throws Exception {
        var first = addMail(new Mail.MailItem(BLOCKED, 1));
        var second = addMail(new Mail.MailItem(MATERIAL, 2));
        player.inventory.blocked = BLOCKED;

        var reply = claim(List.of(1, 2));
        assertEquals(0, reply.getRetcode());
        assertEquals(List.of(2), reply.getMailIdListList());
        assertEquals(
                List.of(MATERIAL),
                reply.getItemListList().stream().map(EquipParam::getItemId).toList());
        assertEquals(Map.of(MATERIAL, 2), player.inventory.stock);
        assertFalse(first.isAttachmentGot);
        assertTrue(second.isAttachmentGot);
        assertEquals(1, player.savedMail);
    }

    private Mail addMail(Mail.MailItem... items) {
        var mail = new Mail();
        mail.itemList.addAll(List.of(items));
        player.getMailHandler().getMail().add(mail);
        return mail;
    }

    private GetMailItemRsp claim(List<Integer> ids) throws Exception {
        packets.clear();
        new HandlerGetMailItemReq()
                .handle(
                        session,
                        new byte[0],
                        GetMailItemReq.newBuilder().addAllMailIdList(ids).build().toByteArray());
        return GetMailItemRsp.parseFrom(
                packets.stream()
                        .filter(packet -> packet.getOpcode() == PacketOpcodes.GetMailItemRsp)
                        .findFirst()
                        .orElseThrow()
                        .getData());
    }

    private static final class RecordingPlayer extends Player {
        private final RecordingInventory inventory = new RecordingInventory(this);
        private int savedMail;

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public boolean replaceMailByIndex(int index, Mail mail) {
            assertSame(mail, getMail(index));
            assertTrue(mail.isAttachmentGot);
            savedMail++;
            return true;
        }

        @Override
        public void save() {}
    }

    private static final class RecordingInventory extends Inventory {
        private final Map<Integer, Integer> stock = new HashMap<>();
        private int blocked;

        private RecordingInventory(Player player) {
            super(player);
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> attachments, ActionReason reason) {
            assertEquals(ActionReason.MailAttachment, reason);
            if (attachments.stream().anyMatch(item -> item.getItemId() == blocked)) {
                return InventoryAddResult.rejected(
                        attachments, InventoryAddResult.Status.CAPACITY_FULL);
            }
            return new InventoryAddResult(
                    attachments.stream()
                            .map(item -> {
                                stock.merge(item.getItemId(), item.getCount(), Integer::sum);
                                return new InventoryAddResult.Entry(
                                        item.getItemId(),
                                        item.getCount(),
                                        item.getCount(),
                                        InventoryAddResult.Status.ADDED);
                            })
                            .toList());
        }
    }
}
