package emu.grasscutter.game.ability.actions;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.ByteString;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.binout.AbilityData;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.data.common.DynamicFloat;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarDieAnimationEndReqOuterClass.AvatarDieAnimationEndReq;
import emu.grasscutter.net.proto.AvatarDieAnimationEndRspOuterClass.AvatarDieAnimationEndRsp;
import emu.grasscutter.net.proto.PlayerDieTypeOuterClass.PlayerDieType;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import emu.grasscutter.net.proto.ServerGlobalValueChangeNotifyOuterClass.ServerGlobalValueChangeNotify;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerAvatarDieAnimationEndReq;
import it.unimi.dsi.fastutil.ints.Int2FloatMap;
import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import sun.misc.Unsafe;

@ExtendWith(ServerResourceFixture.class)
class CombatActionProtocolRegressionTest {
    @Test
    void omittedOverrideValueResetsToZeroWhileExplicitOneRemainsOne() throws Exception {
        var owner = new TestEntity(1, null);
        var ability = ability(owner, null);
        var action = new AbilityModifierAction();
        action.overrideMapKey = "ShieldChargeLevel";
        ability.getAbilitySpecials().put(action.overrideMapKey, 3f);

        assertTrue(
                new ActionSetOverrideMapValue().execute(ability, action, ByteString.EMPTY, owner));
        assertEquals(0f, ability.getAbilitySpecials().getFloat(action.overrideMapKey));
        action.ratio = new DynamicFloat(1f);
        assertTrue(
                new ActionSetOverrideMapValue().execute(ability, action, ByteString.EMPTY, owner));
        assertEquals(1f, ability.getAbilitySpecials().getFloat(action.overrideMapKey));
    }

    @Test
    void casterOriginOwnerFindsTheGadgetsOffFieldSummoner() throws Exception {
        var player = new RecordingPlayer();
        var active = new AvatarEntity(71, 1001);
        var caster = new AvatarEntity(72, 1002);
        player.team.getActiveTeam().addAll(List.of(active, caster));
        var intermediate = allocate(EntityClientGadget.class);
        intermediate.setId(73);
        field(EntityClientGadget.class, intermediate, "originalOwnerEntityId", caster.getId());
        var scene = allocate(RecordingScene.class);
        scene.entities = Map.of(intermediate.getId(), intermediate);
        var gadget = allocate(EntityClientGadget.class);
        field(EntityClientGadget.class, gadget, "ownerEntityId", intermediate.getId());
        field(GameEntity.class, gadget, "scene", scene);

        assertSame(
                caster,
                AbilityActionHandler.resolveTarget(
                        ability(gadget, player), active, "CasterOriginOwner"));
    }

    @Test
    void copyValueBroadcastsTheDestinationEntityAndValue() throws Exception {
        var scene = allocate(RecordingScene.class);
        scene.packets = new ArrayList<>();
        var source = new TestEntity(7, scene);
        var destination = new TestEntity(8, scene);
        source.getGlobalAbilityValues().put("from", 23f);
        var action = new AbilityModifierAction();
        action.srcTarget = "Self";
        action.dstTarget = "Owner";
        action.srcKey = "from";
        action.dstKey = "to";

        assertTrue(
                new ActionCopyGlobalValue()
                        .execute(ability(destination, null), action, ByteString.EMPTY, source));
        assertEquals(23f, destination.getGlobalAbilityValues().get("to").floatValue());
        assertEquals(1, scene.packets.size());
        var notice = ServerGlobalValueChangeNotify.parseFrom(scene.packets.getFirst().getData());
        assertEquals(8, notice.getEntityId());
        assertEquals(23f, notice.getValue());
    }

    @Test
    void zeroElementalMasteryDoesNotBecomeSpecialEnergy() throws Exception {
        var owner = new TestEntity(1, null);
        owner.getFightProperties().put(FightProperty.FIGHT_PROP_ELEMENT_MASTERY.getId(), 0f);
        owner.getFightProperties().put(FightProperty.FIGHT_PROP_CUR_SPECIAL_ENERGY.getId(), 37f);
        var action = new AbilityModifierAction();
        action.fightProp = new DynamicFloat(FightProperty.FIGHT_PROP_ELEMENT_MASTERY.name());
        action.globalValueKey = "_Aino_Cur_Mastery";

        assertTrue(
                new ActionGetFightProperty()
                        .execute(ability(owner, null), action, ByteString.EMPTY, owner));
        assertEquals(0f, owner.getGlobalAbilityValues().get(action.globalValueKey).floatValue());
    }

    @Test
    void avatarDeathAnimationAcceptsRosterGuidAndEchoesItsSkill() throws Exception {
        var player = new RecordingPlayer();
        var drowned = new AvatarEntity(24, (1L << 32) + 9);
        drowned.getFightProperties().put(FightProperty.FIGHT_PROP_CUR_HP.getId(), 0f);
        field(
                EntityAvatar.class,
                drowned,
                "killedType",
                PlayerDieType.PlayerDieType_PLAYER_DIE_DRAWN);
        player.team.getActiveTeam().add(drowned);
        var session =
                new GameSession(null) {
                    @Override
                    public Player getPlayer() {
                        return player;
                    }
                };
        var request =
                AvatarDieAnimationEndReq.newBuilder()
                        .setDieGuid(drowned.getAvatar().getGuid())
                        .setSkillId(123)
                        .build();

        new HandlerAvatarDieAnimationEndReq().handle(session, new byte[0], request.toByteArray());

        assertEquals(
                List.of(PacketOpcodes.WorldPlayerDieNotify, PacketOpcodes.AvatarDieAnimationEndRsp),
                player.packets.stream().map(BasePacket::getOpcode).toList());
        var response = AvatarDieAnimationEndRsp.parseFrom(player.packets.getLast().getData());
        assertEquals(request.getDieGuid(), response.getDieGuid());
        assertEquals(123, response.getSkillId());
    }

    private static Ability ability(GameEntity owner, Player player) throws Exception {
        var ability = allocate(Ability.class);
        var data = new AbilityData();
        data.abilityName = "Avatar_Aino_Test";
        field(Ability.class, ability, "owner", owner);
        field(Ability.class, ability, "playerOwner", player);
        field(Ability.class, ability, "data", data);
        field(Ability.class, ability, "abilitySpecials", new Object2FloatOpenHashMap<String>());
        return ability;
    }

    private static void field(Class<?> type, Object target, String name, Object value)
            throws Exception {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }

    private static final class AvatarEntity extends EntityAvatar {
        AvatarEntity(int entityId, long guid) throws Exception {
            super(new Avatar());
            setId(entityId);
            field(Avatar.class, getAvatar(), "guid", guid);
        }

        @Override
        public void initAbilities() {}

        @Override
        public void checkIfDead() {}
    }

    private static final class TestEntity extends GameEntity {
        private final Int2FloatMap properties = new Int2FloatOpenHashMap();

        TestEntity(int id, Scene scene) {
            super(scene);
            setId(id);
        }

        @Override
        public void initAbilities() {}

        @Override
        public int getEntityTypeId() {
            return 0;
        }

        @Override
        public Int2FloatMap getFightProperties() {
            return properties;
        }

        @Override
        public Position getPosition() {
            return new Position();
        }

        @Override
        public Position getRotation() {
            return new Position();
        }

        @Override
        public SceneEntityInfo toProto() {
            return SceneEntityInfo.getDefaultInstance();
        }
    }

    private static final class RecordingScene extends Scene {
        private ArrayList<BasePacket> packets;
        private Map<Integer, GameEntity> entities;

        private RecordingScene() {
            super(null, null);
        }

        @Override
        public void broadcastPacket(BasePacket packet) {
            packets.add(packet);
        }

        @Override
        public GameEntity getEntityById(int id) {
            return entities.get(id);
        }

        @Override
        public Player getHost() {
            return null;
        }
    }

    private static final class RecordingPlayer extends Player {
        final TeamManager team = new TeamManager(this);
        final ArrayList<BasePacket> packets = new ArrayList<>();

        @Override
        public TeamManager getTeamManager() {
            return team;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }
    }
}
