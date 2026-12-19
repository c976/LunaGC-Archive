package emu.grasscutter.game.player;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.avatar.AvatarCostumeData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.avatar.AvatarStorage;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarChangeTraceEffectReq._AvatarChangeTraceEffectReq;
import emu.grasscutter.net.proto.AvatarChangeTraceEffectRsp._AvatarChangeTraceEffectRsp;
import emu.grasscutter.net.proto.AvatarChangeWeaponSkinReq._AvatarChangeWeaponSkinReq;
import emu.grasscutter.net.proto.AvatarChangeWeaponSkinRsp._AvatarChangeWeaponSkinRsp;
import emu.grasscutter.net.proto.ChangeMpTeamAvatarReqOuterClass.ChangeMpTeamAvatarReq;
import emu.grasscutter.net.proto.ChangeMpTeamAvatarRspOuterClass.ChangeMpTeamAvatarRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerAvatarChangeTraceEffectReq;
import emu.grasscutter.server.packet.recv.HandlerAvatarChangeWeaponSkinReq;
import emu.grasscutter.server.packet.recv.HandlerChangeMpTeamAvatarReq;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import sun.misc.Unsafe;

@ExtendWith(ServerResourceFixture.class)
class AvatarCustomizationAndPartyTest {
    private static final int AMBER = 10000021;

    @Test
    void ownedCostumeCannotBePutOnTheWrongAvatar() throws Exception {
        var player = new RecordingPlayer();
        var amber = player.addAvatar(AMBER, 101);
        amber.setCostume(200200);
        var costume =
                new Gson()
                        .fromJson(
                                """
                                {"skinId":200201,"characterId":10000002}
                                """,
                                AvatarCostumeData.class);
        var map = GameData.getAvatarCostumeDataMap();
        var old = map.put(costume.getId(), costume);
        player.getCostumeList().add(costume.getId());
        try {
            assertFalse(player.avatars.changeCostume(amber.getGuid(), costume.getId()));
            assertEquals(200200, amber.getCostume());
            assertEquals(0, amber.saves);
        } finally {
            if (old == null) map.remove(costume.getId());
            else map.put(costume.getId(), old);
        }
    }

    @Test
    void staleWeaponSkinAvatarRejectsTheWholeSelectionBeforeAcknowledgement() throws Exception {
        var player = new RecordingPlayer();
        var amber = player.addAvatar(AMBER, 101);
        int skinId = 380001;
        player.getWeaponSkinList().add(skinId);
        var handler = new HandlerAvatarChangeWeaponSkinReq();
        var request =
                _AvatarChangeWeaponSkinReq.newBuilder()
                        .setWeaponSkinId(skinId)
                        .addAllAvatarGuidList(List.of(amber.getGuid(), 111L))
                        .build();

        handler.handle(session(player), new byte[0], request.toByteArray());

        assertEquals(1, player.packets.size());
        assertEquals(
                PacketOpcodes._AvatarChangeWeaponSkinRsp, player.packets.getFirst().getOpcode());
        assertNotEquals(
                0,
                _AvatarChangeWeaponSkinRsp.parseFrom(player.packets.getFirst().getData())
                        .getRetcode());
        assertEquals(0, amber.getWeaponSkinId());
        assertEquals(0, amber.saves);

        player.packets.clear();
        var lisa = player.addAvatar(10000006, 102);
        List<Long> guids = List.of(amber.getGuid(), lisa.getGuid());
        request = request.toBuilder().clearAvatarGuidList().addAllAvatarGuidList(guids).build();
        handler.handle(session(player), new byte[0], request.toByteArray());
        var rsp = _AvatarChangeWeaponSkinRsp.parseFrom(player.packets.getFirst().getData());
        assertEquals(0, rsp.getRetcode());
        assertEquals(guids, rsp.getAvatarGuidListList());
        assertEquals(skinId, amber.getWeaponSkinId());
        assertEquals(skinId, lisa.getWeaponSkinId());
    }

    @Test
    void benchAvatarTraceEffectSavesWithoutAWorldEntityAndInvalidChangeGetsAReply()
            throws Exception {
        var player = new RecordingPlayer();
        var amber = player.addAvatar(AMBER, 101);
        int effect = 215001;
        player.getTraceEffectList().add(effect);
        var handler = new HandlerAvatarChangeTraceEffectReq();
        var request =
                _AvatarChangeTraceEffectReq.newBuilder()
                        .setAvatarGuid(amber.getGuid())
                        .setTraceEffectId(effect)
                        .build();

        handler.handle(session(player), new byte[0], request.toByteArray());
        assertEquals(1, player.packets.size());
        var reply = _AvatarChangeTraceEffectRsp.parseFrom(player.packets.getLast().getData());
        assertEquals(0, reply.getRetcode());
        assertEquals(effect, reply.getTraceEffectId());
        assertEquals(effect, amber.getTraceEffect());
        assertEquals(1, amber.saves);

        handler.handle(session(player), new byte[0], request.toByteArray());
        assertEquals(1, amber.saves);
        handler.handle(
                session(player),
                new byte[0],
                request.toBuilder().setAvatarGuid(991350L).build().toByteArray());
        assertEquals(3, player.packets.size());
        assertNotEquals(
                0,
                _AvatarChangeTraceEffectRsp.parseFrom(player.packets.getLast().getData())
                        .getRetcode());
    }

    @Test
    void coopSlotLimitChangeSendsErrorAndKeepsTheCurrentRoster() throws Exception {
        var player = new RecordingPlayer();
        var world = allocate(PartyWorld.class);
        world.host = player;
        player.setWorld(world);
        player.team.getMpTeam().getAvatars().add(AMBER);
        var guids = LongStream.rangeClosed(1, player.team.getMaxTeamSize() + 1L).boxed().toList();
        var request = ChangeMpTeamAvatarReq.newBuilder().addAllAvatarGuidList(guids).build();

        new HandlerChangeMpTeamAvatarReq()
                .handle(session(player), new byte[0], request.toByteArray());

        assertEquals(List.of(AMBER), player.team.getMpTeam().getAvatars());
        assertEquals(1, player.packets.size());
        assertEquals(PacketOpcodes.ChangeMpTeamAvatarRsp, player.packets.getFirst().getOpcode());
        var rsp = ChangeMpTeamAvatarRsp.parseFrom(player.packets.getFirst().getData());
        assertEquals(Retcode.RET_TEAM_COST_EXCEED_LIMIT_VALUE, rsp.getRetcode());
    }

    private static GameSession session(RecordingPlayer player) {
        return new GameSession(null) {
            @Override
            public Player getPlayer() {
                return player;
            }

            @Override
            public void send(BasePacket packet) {
                player.sendPacket(packet);
            }
        };
    }

    private static void setAvatarField(Avatar avatar, String name, Object value) throws Exception {
        var field = Avatar.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(avatar, value);
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }

    private static final class RecordingPlayer extends Player {
        final ArrayList<BasePacket> packets = new ArrayList<>();
        final TeamManager team = new TeamManager(this);
        final AvatarStorage avatars =
                new AvatarStorage(this) {
                    @Override
                    public Avatar getAvatarByGuid(long guid) {
                        return getAvatars().values().stream()
                                .filter(a -> guid == a.getGuid())
                                .findFirst()
                                .orElse(null);
                    }
                };

        RecordingAvatar addAvatar(int id, long guid) throws Exception {
            var avatar = new RecordingAvatar();
            setAvatarField(avatar, "avatarId", id);
            setAvatarField(avatar, "guid", guid);
            avatars.getAvatars().put(id, avatar);
            return avatar;
        }

        @Override
        public AvatarStorage getAvatars() {
            return avatars;
        }

        @Override
        public TeamManager getTeamManager() {
            return team;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }
    }

    private static final class RecordingAvatar extends Avatar {
        int saves;

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class PartyWorld extends World {
        Player host;

        private PartyWorld() {
            super((Player) null);
        }

        @Override
        public Player getHost() {
            return host;
        }

        @Override
        public boolean isMultiplayer() {
            return true;
        }

        @Override
        public int getPlayerCount() {
            return 3;
        }
    }
}
