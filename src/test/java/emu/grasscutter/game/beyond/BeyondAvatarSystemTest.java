package emu.grasscutter.game.beyond;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.scene.BeyondHallData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.avatar.AvatarStorage;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.BeyondAvatarCostumeDataNotifyOuterClass.BeyondAvatarCostumeDataNotify;
import emu.grasscutter.net.proto.HJAACFCDPDEOuterClass.HJAACFCDPDE;
import emu.grasscutter.net.proto.NJCGFHDEGGOOuterClass.NJCGFHDEGGO;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerBeyondSelectAvatarReq;
import emu.grasscutter.server.packet.send.PacketBeyondAvatarCostumeDataNotify;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.utils.JsonUtils;
import java.nio.file.Files;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class BeyondAvatarSystemTest {
    private Map<Integer, BeyondHallData> previousHalls;
    private RecordingPlayer player;

    @BeforeEach
    void setup() {
        previousHalls = new HashMap<>(GameData.getBeyondHallDataMap());
        GameData.getBeyondHallDataMap().clear();
        GameData.getBeyondHallDataMap()
                .put(
                        1011,
                        JsonUtils.decode(
                                "{id:1011,mainSceneId:2811,hallType:'BEYOND_HALL_PUBLIC'}",
                                BeyondHallData.class));
        player = new RecordingPlayer();
        player.setUid(1099);
    }

    @AfterEach
    void restore() {
        GameData.getBeyondHallDataMap().clear();
        GameData.getBeyondHallDataMap().putAll(previousHalls);
    }

    @Test
    void capturedCharacterChangeSelectsAnOwnedAvatarAndRepliesWithItsGuid() throws Exception {
        byte[] request = HexFormat.of().parseHex("78b9808080b08901");
        long guid = HJAACFCDPDE.parseFrom(request).getMLCOHNLKLIK();
        player.storage.getAvatars().put(123, new RecordingAvatar(123, guid));
        player.setSceneId(3);
        var packets = new ArrayList<BasePacket>();
        var session =
                new GameSession(null) {
                    @Override
                    public void send(BasePacket packet) {
                        packets.add(packet);
                    }
                };
        session.setPlayer(player);
        new HandlerBeyondSelectAvatarReq()
                .handle(
                        session,
                        PacketHead.newBuilder().setClientSequenceId(29229).build().toByteArray(),
                        request);
        var packet = packets.getFirst();
        assertEquals(26780, packet.getOpcode());
        assertEquals(29229, PacketHead.parseFrom(packet.getHeader()).getClientSequenceId());
        var reply = NJCGFHDEGGO.parseFrom(packet.getData());
        assertEquals(0, reply.getRetcode());
        assertEquals(guid, reply.getMLCOHNLKLIK());
        assertEquals(guid, player.getBeyondAvatarGuid());
        assertEquals(1, player.saves);
        assertFalse(player.isBeyondPartyActive());
        assertEquals(
                Retcode.RET_CAN_NOT_FIND_AVATAR, BeyondAvatarSystem.selectAvatar(player, guid + 1));
        assertEquals(guid, player.getBeyondAvatarGuid());
    }

    @Test
    void leavingAHallRestoresTheTeyvatCharacterIndexAndClearsOnlyItsTemporaryParty()
            throws Exception {
        player.storage.getAvatars().put(123, new RecordingAvatar(123, 5678));
        player.team.setupTemporaryTeam(List.of(List.of(5678L)));
        // A loaded hall's temporary party; avoid scene entity creation in this isolated test.
        var active = TeamManager.class.getDeclaredField("useTemporarilyTeamIndex");
        active.setAccessible(true);
        active.setInt(player.team, 0);
        player.setBeyondPartyActive(true);
        player.setBeyondPartyPreviousIndex(2);
        player.setSceneId(3);
        BeyondAvatarSystem.onSceneEntryDone(player);
        assertFalse(player.isBeyondPartyActive());
        assertFalse(player.team.hasTemporaryTeam());
        assertEquals(2, player.team.getCurrentCharacterIndex());
    }

    @Test
    void anotherModesTemporaryPartyIsPreserved() {
        player.storage.getAvatars().put(123, new RecordingAvatar(123, 5678));
        player.setSceneId(2811);
        player.team.setupTemporaryTeam(List.of(List.of(5678L)));
        assertEquals(Retcode.RET_HALL_IN_DUNGEON, BeyondAvatarSystem.selectAvatar(player, 5678));
        assertEquals(0, player.getBeyondAvatarGuid());
        assertEquals(1, player.team.getTemporaryTeamCount());
        assertEquals(0, player.saves);
    }

    @Test
    void bothMannequinsGetCompleteStarterClothingAndMakeupAndSavedBytesSurviveReload()
            throws Exception {
        assumeTrue(
                Files.isRegularFile(
                        FileUtils.getExcelPath("BeyondCreateAvatarExcelConfigData.json")));
        for (int id : new int[] {10000117, 10000118}) {
            var avatar = new RecordingAvatar(id, id + 100L);
            player.storage.getAvatars().put(id, avatar);
            var outfit = BeyondAvatarSystem.outfit(avatar);
            assertNotNull(outfit);
            assertEquals(3, outfit.getCostumeSet().getPieceInfoCount());
            assertEquals(5, outfit.getMakeupSet().getPieceInfoCount());
            assertEquals(Retcode.RET_SUCC, BeyondAvatarSystem.saveOutfit(avatar, outfit));
            assertEquals(1, avatar.saves);
            var reloaded = new RecordingAvatar(id, id + 100L);
            reloaded.setBeyondCostumeSet(avatar.getBeyondCostumeSet().clone());
            assertEquals(outfit, BeyondAvatarSystem.outfit(reloaded));
        }
        var packet = new PacketBeyondAvatarCostumeDataNotify(player);
        assertEquals(24800, packet.getOpcode());
        var data = BeyondAvatarCostumeDataNotify.parseFrom(packet.getData());
        assertEquals(2, data.getAvatarDataListCount());
        assertTrue(
                data.getAvatarDataListList().stream()
                        .allMatch(row ->
                                row.getCostumeSetListCount() == 1
                                        && row.getPlanNameListCount() == 1
                                        && row.getDisplayInfo().getAvatarGuid()
                                                == row.getAvatarGuid()));
        var boy = (RecordingAvatar) player.storage.getAvatarById(10000117);
        var girl = player.storage.getAvatarById(10000118);
        assertEquals(
                Retcode.RET_BEYOND_COSTUME_SETTING_INVALID,
                BeyondAvatarSystem.saveOutfit(boy, BeyondAvatarSystem.outfit(girl)));
        assertEquals(1, boy.saves);
    }

    private static final class RecordingAvatar extends Avatar {
        final int avatarId;
        final long guid;
        int saves;

        RecordingAvatar(int avatarId, long guid) {
            this.avatarId = avatarId;
            this.guid = guid;
        }

        @Override
        public int getAvatarId() {
            return avatarId;
        }

        @Override
        public long getGuid() {
            return guid;
        }

        @Override
        public float getFightProperty(FightProperty property) {
            return 100;
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class RecordingPlayer extends Player {
        int saves;
        final TeamManager team = new TeamManager(this);
        final AvatarStorage storage =
                new AvatarStorage(this) {
                    @Override
                    public Avatar getAvatarByGuid(long guid) {
                        return getAvatars().values().stream()
                                .filter(a -> a.getGuid() == guid)
                                .findFirst()
                                .orElse(null);
                    }
                };

        @Override
        public TeamManager getTeamManager() {
            return team;
        }

        @Override
        public AvatarStorage getAvatars() {
            return storage;
        }

        @Override
        public void save() {
            saves++;
        }
    }
}
