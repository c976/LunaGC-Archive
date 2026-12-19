package emu.grasscutter.game.avatar;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ProudSkillData;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarPromoteData;
import emu.grasscutter.data.excels.avatar.AvatarSkillData;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData;
import emu.grasscutter.data.excels.avatar.AvatarTalentData;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.systems.InventorySystem;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarPromoteRspOuterClass.AvatarPromoteRsp;
import emu.grasscutter.net.proto.AvatarSkillUpgradeReqOuterClass.AvatarSkillUpgradeReq;
import emu.grasscutter.net.proto.AvatarSkillUpgradeRspOuterClass.AvatarSkillUpgradeRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerAvatarSkillUpgradeReq;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class AvatarProgressionGuardTest {
    private static final Gson GSON = new Gson();

    @Test
    void repeatedAndOutOfOrderConstellationRequestsDoNotSpendMaterials() throws Exception {
        var player = new RecordingPlayer();
        set(player.avatar, "talentIdList", new HashSet<>(Set.of(7651)));
        var talent =
                GSON.fromJson(
                        """
                        {"talentId":7651,"mainCostItemId":104765,"mainCostItemCount":1,"openConfig":"Test"}
                        """,
                        AvatarTalentData.class);
        var map = GameData.getAvatarTalentDataMap();
        var old = map.put(talent.getId(), talent);
        try {
            assertFalse(player.avatar.unlockConstellation(7651));
            assertFalse(player.avatar.unlockConstellation(7653));
            assertEquals(1, player.avatar.getCoreProudSkillLevel());
            assertEquals(0, player.inventory.payments);
        } finally {
            restore(map, talent.getId(), old);
        }
    }

    @Test
    void staleSkillUpgradeRepliesWithoutBuyingTheOldDepotsTalent() throws Exception {
        var player = new RecordingPlayer();
        int staleSkill = 87652;
        set(player.avatar, "skillLevelMap", new java.util.HashMap<>(Map.of(staleSkill, 1)));
        var skill =
                GSON.fromJson(
                        """
                        {"id":87652,"proudSkillGroupId":8765}
                        """,
                        AvatarSkillData.class);
        var proud =
                GSON.fromJson(
                        """
                        {"proudSkillId":876502,"breakLevel":0,"costItems":[{"id":104001,"count":1}]}
                        """,
                        ProudSkillData.class);
        var skills = GameData.getAvatarSkillDataMap();
        var proudSkills = GameData.getProudSkillDataMap();
        var oldSkill = skills.put(staleSkill, skill);
        var oldProud = proudSkills.put(876502, proud);
        try {
            var session =
                    new GameSession(null) {
                        @Override
                        public Player getPlayer() {
                            return player;
                        }

                        @Override
                        public void send(BasePacket packet) {
                            player.sendPacket(packet);
                        }
                    };
            var request =
                    AvatarSkillUpgradeReq.newBuilder()
                            .setAvatarGuid(player.avatar.getGuid())
                            .setAvatarSkillId(staleSkill)
                            .build();
            new HandlerAvatarSkillUpgradeReq().handle(session, new byte[0], request.toByteArray());

            assertEquals(0, player.inventory.payments);
            assertEquals(1, player.packets.size());
            assertEquals(
                    PacketOpcodes.AvatarSkillUpgradeRsp, player.packets.getFirst().getOpcode());
            var response = AvatarSkillUpgradeRsp.parseFrom(player.packets.getFirst().getData());
            assertEquals(player.avatar.getGuid(), response.getAvatarGuid());
            assertEquals(staleSkill, response.getAvatarSkillId());
            assertEquals(Retcode.RET_FAIL_VALUE, response.getRetcode());
        } finally {
            restore(skills, staleSkill, oldSkill);
            restore(proudSkills, 876502, oldProud);
        }
    }

    @Test
    void ascensionChecksTheNextStagesAdventureRankBeforePayment() throws Exception {
        var player = new RecordingPlayer();
        player.avatar.setLevel(40);
        player.avatar.setPromoteLevel(1);
        var current = promoteData(1, 40, 15);
        var next = promoteData(2, 50, 25);
        var map = GameData.getAvatarPromoteDataMap();
        var oldCurrent = map.put(current.getId(), current);
        var oldNext = map.put(next.getId(), next);
        try {
            new InventorySystem(null).promoteAvatar(player, player.avatar.getGuid());

            assertEquals(1, player.avatar.getPromoteLevel());
            assertEquals(0, player.inventory.payments);
            assertEquals(PacketOpcodes.AvatarPromoteRsp, player.packets.getFirst().getOpcode());
            assertEquals(
                    Retcode.RET_PLAYER_LEVEL_LESS_THAN_VALUE,
                    AvatarPromoteRsp.parseFrom(player.packets.getFirst().getData()).getRetcode());
        } finally {
            restore(map, current.getId(), oldCurrent);
            restore(map, next.getId(), oldNext);
        }
    }

    private static AvatarPromoteData promoteData(int promote, int cap, int adventureRank) {
        return GSON.fromJson(
                """
                {"avatarPromoteId":4321,"promoteLevel":%d,"unlockMaxLevel":%d,"requiredPlayerLevel":%d,
                "costItems":[{"id":104001,"count":1}]}
                """
                        .formatted(promote, cap, adventureRank),
                AvatarPromoteData.class);
    }

    private static void set(Avatar avatar, String field, Object value) throws Exception {
        var declared = Avatar.class.getDeclaredField(field);
        declared.setAccessible(true);
        declared.set(avatar, value);
    }

    private static <T> void restore(Int2ObjectMap<T> map, int id, T old) {
        if (old == null) map.remove(id);
        else map.put(id, old);
    }

    private static final class RecordingPlayer extends Player {
        final ArrayList<BasePacket> packets = new ArrayList<>();
        final CountingInventory inventory = new CountingInventory(this);
        final Avatar avatar;
        final AvatarStorage avatars =
                new AvatarStorage(this) {
                    @Override
                    public Avatar getAvatarByGuid(long id) {
                        return id == avatar.getGuid() ? avatar : null;
                    }
                };

        RecordingPlayer() throws Exception {
            var data =
                    GSON.fromJson("{\"id\":10000021,\"avatarPromoteId\":4321}", AvatarData.class);
            avatar =
                    new Avatar() {
                        {
                            setAvatarData(data);
                        }
                    };
            set(avatar, "avatarId", data.getId());
            set(
                    avatar,
                    "skillDepot",
                    GSON.fromJson(
                            """
                            {"id":4321,"skills":[87651],"talents":[7651,7652,7653]}
                            """,
                            AvatarSkillDepotData.class));
            avatar.setOwner(this);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public AvatarStorage getAvatars() {
            return avatars;
        }

        @Override
        public int getLevel() {
            return 15;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }
    }

    private static final class CountingInventory extends Inventory {
        int payments;

        CountingInventory(Player player) {
            super(player);
        }

        @Override
        public boolean payItem(int id, int count) {
            payments++;
            return false;
        }

        @Override
        public boolean payItems(ItemParamData[] items) {
            payments++;
            return false;
        }

        @Override
        public boolean payItems(Iterable<ItemParamData> items) {
            payments++;
            return false;
        }
    }
}
