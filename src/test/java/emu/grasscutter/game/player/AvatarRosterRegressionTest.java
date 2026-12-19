package emu.grasscutter.game.player;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarPromoteData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.avatar.AvatarStorage;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.props.ItemUseAction.ItemUseAddExp;
import emu.grasscutter.game.systems.InventorySystem;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarUpgradeRspOuterClass.AvatarUpgradeRsp;
import emu.grasscutter.net.proto.AvatarWearFlycloakReqOuterClass.AvatarWearFlycloakReq;
import emu.grasscutter.net.proto.AvatarWearFlycloakRspOuterClass.AvatarWearFlycloakRsp;
import emu.grasscutter.net.proto.GrantReasonOuterClass.GrantReason;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerAvatarWearFlycloakReq;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class AvatarRosterRegressionTest {
    private static final Gson GSON = new Gson();
    private static final int AMBER = 10000021;
    private static final int KAEYA = 10000015;

    @Test
    void questTrialTeamIsTransientAndOnlyItsOwnQuestRetiresIt() throws Exception {
        var player = new RecordingPlayer();
        var amber = player.addOwned(AMBER);
        amber.setLevel(80);
        var saved = player.team.getCurrentSinglePlayerTeamInfo();
        saved.getAvatars().add(AMBER);

        var trialAmber = new RecordingAvatar(AMBER, player);
        trialAmber.setTrialAvatarId(91);
        trialAmber.setGrantReason(GrantReason.GRANT_REASON_BY_QUEST.getNumber());
        trialAmber.setFromParentQuestId(4001);
        trialAmber.setLevel(20);
        var trialKaeya = new RecordingAvatar(KAEYA, player);
        trialKaeya.setTrialAvatarId(92);
        trialKaeya.setGrantReason(GrantReason.GRANT_REASON_BY_QUEST.getNumber());
        trialKaeya.setFromParentQuestId(4002);

        player.team.setupTrialAvatars(true);
        player.team.getTrialAvatars().put(AMBER, trialAmber);
        player.team.getTrialAvatars().put(KAEYA, trialKaeya);
        player.team.getCurrentTeamInfo().addAvatar(trialKaeya);
        assertNotSame(saved, player.team.getCurrentTeamInfo());
        assertEquals(List.of(AMBER), saved.getAvatars());
        assertSame(trialAmber, player.team.getPartyAvatar(AMBER));
        assertTrue(trialAmber.isTrialAvatar());
        assertFalse(amber.isTrialAvatar());

        player.team.removeQuestTrialAvatars(4001);
        assertSame(amber, player.team.getPartyAvatar(AMBER));
        assertEquals(List.of(KAEYA), new ArrayList<>(player.team.getTrialAvatars().keySet()));
        assertTrue(player.team.isUsingTrialTeam());
        player.team.removeQuestTrialAvatars(4002);
        assertSame(saved, player.team.getCurrentTeamInfo());
        assertEquals(List.of(AMBER), saved.getAvatars());
        assertSame(amber, player.getAvatars().getAvatarById(AMBER));
        assertEquals(80, amber.getLevel());
    }

    @Test
    void deletingTeamsPreservesTheSelectedPartyAndBuiltInSlots() throws Exception {
        var player = new RecordingPlayer();
        player.team.getTeams().put(5, new TeamInfo());
        player.team.getTeams().put(6, new TeamInfo());
        set(TeamManager.class, player.team, "currentTeamIndex", 5);

        player.team.removeCustomTeam(5);
        player.team.removeCustomTeam(1);
        assertNotNull(player.team.getCurrentTeamInfo());
        assertEquals(5, player.team.getCurrentTeamId());
        assertTrue(player.team.getTeams().containsKey(1));
        player.team.removeCustomTeam(6);
        assertFalse(player.team.getTeams().containsKey(6));
    }

    @Test
    void cappedAvatarUpgradeDoesNotChargeBooksOrMora() throws Exception {
        var player = new RecordingPlayer();
        var amber = player.addOwned(AMBER);
        amber.setLevel(20);
        var promote =
                GSON.fromJson(
                        "{\"avatarPromoteId\":7891,\"promoteLevel\":0,\"unlockMaxLevel\":20}",
                        AvatarPromoteData.class);
        var map = GameData.getAvatarPromoteDataMap();
        var previous = map.put(promote.getId(), promote);
        var book =
                GSON.fromJson(
                        "{\"id\":104001,\"itemType\":\"ITEM_MATERIAL\",\"materialType\":\"MATERIAL_EXP_FRUIT\"}",
                        ItemData.class);
        set(
                ItemData.class,
                book,
                "itemUseActions",
                List.of(new ItemUseAddExp(new String[] {"1000"})));
        var books = GameData.getItemDataMap();
        var previousBook = books.put(book.getId(), book);
        try {
            new InventorySystem(null)
                    .upgradeAvatar(
                            player,
                            amber.getGuid(),
                            List.of(ItemParam.newBuilder().setItemId(104001).setCount(1).build()));
            assertEquals(0, player.inventory.payments);
            assertEquals(20, amber.getLevel());
            assertEquals(
                    Retcode.RET_AVATAR_LIMIT_LEVEL_ERROR_VALUE,
                    AvatarUpgradeRsp.parseFrom(player.packets.getLast().getData()).getRetcode());
        } finally {
            if (previous == null) map.remove(promote.getId());
            else map.put(promote.getId(), previous);
            if (previousBook == null) books.remove(book.getId());
            else books.put(book.getId(), previousBook);
        }
    }

    @Test
    void gliderBatchValidatesAllAvatarsAndAcknowledgesBoth() throws Exception {
        var player = new RecordingPlayer();
        var amber = player.addOwned(AMBER);
        var kaeya = player.addOwned(KAEYA);
        int glider = 140002;
        player.getFlyCloakList().add(glider);
        var requested = List.of(amber.getGuid(), kaeya.getGuid());
        assertNotEquals(
                0, wearGlider(player, List.of(amber.getGuid(), 123456789L), glider).getRetcode());
        assertNotEquals(glider, amber.getFlyCloak());
        assertNotEquals(glider, kaeya.getFlyCloak());
        assertEquals(requested, wearGlider(player, requested, glider).getAvatarGuidListList());
        assertEquals(glider, amber.getFlyCloak());
        assertEquals(glider, kaeya.getFlyCloak());
    }

    private static AvatarWearFlycloakRsp wearGlider(
            RecordingPlayer player, List<Long> guids, int id) throws Exception {
        var session =
                new GameSession(null) {
                    @Override
                    public Player getPlayer() {
                        return player;
                    }
                };
        var request =
                AvatarWearFlycloakReq.newBuilder().addAllAvatarGuidList(guids).setFlycloakId(id);
        new HandlerAvatarWearFlycloakReq()
                .handle(session, new byte[0], request.build().toByteArray());
        var packet = player.packets.getLast();
        assertEquals(PacketOpcodes.AvatarWearFlycloakRsp, packet.getOpcode());
        return AvatarWearFlycloakRsp.parseFrom(packet.getData());
    }

    private static void set(Class<?> type, Object target, String field, Object value)
            throws Exception {
        var declared = type.getDeclaredField(field);
        declared.setAccessible(true);
        declared.set(target, value);
    }

    private static final class RecordingPlayer extends Player {
        final TeamManager team = new TeamManager(this);
        final ArrayList<BasePacket> packets = new ArrayList<>();
        final CountingInventory inventory = new CountingInventory(this);
        final AvatarStorage avatars =
                new AvatarStorage(this) {
                    @Override
                    public Avatar getAvatarByGuid(long id) {
                        return getAvatars().values().stream()
                                .filter(avatar -> avatar.getGuid() == id)
                                .findFirst()
                                .orElse(null);
                    }
                };

        RecordingAvatar addOwned(int id) throws Exception {
            var avatar = new RecordingAvatar(id, this);
            avatars.getAvatars().put(id, avatar);
            return avatar;
        }

        @Override
        public TeamManager getTeamManager() {
            return team;
        }

        @Override
        public AvatarStorage getAvatars() {
            return avatars;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }

        @Override
        public void save() {}
    }

    private static final class RecordingAvatar extends Avatar {
        RecordingAvatar(int id, Player player) throws Exception {
            set(Avatar.class, this, "avatarId", id);
            setAvatarData(
                    GSON.fromJson(
                            "{\"id\":" + id + ",\"avatarPromoteId\":7891}", AvatarData.class));
            setOwner(player);
        }

        @Override
        public void save() {}
    }

    private static final class CountingInventory extends Inventory {
        int payments;

        CountingInventory(Player player) {
            super(player);
        }

        @Override
        public boolean payItems(Iterable<ItemParamData> cost) {
            payments++;
            return false;
        }
    }
}
