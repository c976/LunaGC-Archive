package emu.grasscutter.game.entity;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.ChangeEnergyReasonOuterClass.ChangeEnergyReason;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import sun.misc.Unsafe;

@ExtendWith(ServerResourceFixture.class)
final class BurstlessAvatarEnergyTest {
    @Test
    void deathAndConsumptionWithNoBurstDoNotRequireAnEnergyBarOrSendPackets() throws Exception {
        for (String json : new String[] {"null", "{id:11701,elementType:'None'}"}) {
            var depot = JsonUtils.decode(json, AvatarSkillDepotData.class);
            var avatar =
                    new Avatar() {
                        @Override
                        public AvatarSkillDepotData getSkillDepot() {
                            return depot;
                        }
                    };
            var field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            var entity =
                    (EntityAvatar) ((Unsafe) field.get(null)).allocateInstance(EntityAvatar.class);
            var ownedAvatar = EntityAvatar.class.getDeclaredField("avatar");
            ownedAvatar.setAccessible(true);
            ownedAvatar.set(entity, avatar);
            assertNull(entity.GetEnergyProp(avatar));
            // The former code threw here during a Hall void respawn, before transfer could finish.
            assertDoesNotThrow(() ->
                    entity.clearEnergy(ChangeEnergyReason.ChangeEnergyReason_CHANGE_ENERGY_NONE));
            assertDoesNotThrow(() ->
                    entity.consumeEnergy(
                            30, ChangeEnergyReason.ChangeEnergyReason_CHANGE_ENERGY_SKILL_START));
        }
    }

    @Test
    void elementalAndSpecialEnergyKeepTheirExistingProperty() throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var entity = (EntityAvatar) ((Unsafe) field.get(null)).allocateInstance(EntityAvatar.class);
        for (boolean special : new boolean[] {false, true}) {
            var depot =
                    JsonUtils.decode(
                            "{elementType:'Fire',energySkillData:{specialEnergyCostMax:"
                                    + (special ? 200 : 0)
                                    + "}}",
                            AvatarSkillDepotData.class);
            var avatar =
                    new Avatar() {
                        @Override
                        public AvatarSkillDepotData getSkillDepot() {
                            return depot;
                        }
                    };
            assertEquals(
                    special
                            ? FightProperty.FIGHT_PROP_CUR_SPECIAL_ENERGY
                            : FightProperty.FIGHT_PROP_CUR_FIRE_ENERGY,
                    entity.GetEnergyProp(avatar));
        }
    }
}
