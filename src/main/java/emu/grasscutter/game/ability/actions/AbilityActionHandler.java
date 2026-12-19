package emu.grasscutter.game.ability.actions;

import com.google.protobuf.ByteString;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.ability.AbilityManager;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import it.unimi.dsi.fastutil.objects.Object2FloatMap;
import it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap;
import java.util.ArrayList;
import java.util.HashSet;

public abstract class AbilityActionHandler {
    public abstract boolean execute(
            Ability ability,
            AbilityModifierAction action,
            ByteString abilityData,
            GameEntity target);

    protected AbilityManager abilityManager;

    public AbilityActionHandler setManager(AbilityManager mgr) {
        this.abilityManager = mgr;
        return this;
    }

    /**
     * Returns the target entity.
     *
     * @param ability The ability being invoked.
     * @param entity The entity invoking the ability.
     * @param target The target entity type.
     * @return The target entity.
     */
    /**
     * The names a dynamic value may be written in terms of.
     *
     * <p>The caster's fight properties and the ability's own constants were already here; the marks
     * the abilities keep on the caster were not, so a value written as {@code
     * %_ABILITY_Iansan_NyxCostRatio} - and 273 references across the corpus are of that shape -
     * resolved against nothing and came out as zero. Globals go in first so that a name defined in
     * both places still resolves the way it always did.
     */
    protected static Object2FloatMap<String> propertiesFor(Ability ability) {
        var properties = new Object2FloatOpenHashMap<String>();
        var owner = ability.getOwner();

        if (owner != null) {
            for (var property : FightProperty.values()) {
                properties.put(property.name(), owner.getFightProperty(property));
            }

            owner.getGlobalAbilityValues().forEach(properties::put);
        }

        properties.putAll(ability.getAbilitySpecials());
        return properties;
    }

    protected GameEntity getTarget(Ability ability, GameEntity entity, String target) {
        return resolveTarget(ability, entity, target);
    }

    /**
     * Resolves the entity an action's target name refers to. Shared with the mixin handlers so both
     * sides agree on what a name means.
     *
     * <p>25 distinct names appear across the ability configs and only some of them describe a
     * single entity, so anything unrecognised falls back to the entity the action is running on.
     * Throwing instead aborted the whole action, which is what left {@code Caster} and {@code
     * Target} - the two most common names in the corpus by a wide margin - failing on every
     * invocation.
     */
    public static GameEntity resolveTarget(Ability ability, GameEntity entity, String target) {
        // An action that names no target acts on whatever the modifier is attached to. Sandrone's
        // robot has several of those, and switching on the absent name threw before the action ran.
        if (target == null) return entity;

        var playerOwner = ability.getPlayerOwner();
        var teamManager = playerOwner != null ? playerOwner.getTeamManager() : null;

        return switch (target) {
            case "Self", "Target", "Applier" -> entity;
            case "Caster", "Owner" -> ability.getOwner();
            case "Team" -> teamManager != null ? teamManager.getEntity() : null;
            case "OriginOwner", "CurLocalAvatar" ->
                    teamManager != null ? teamManager.getCurrentAvatarEntity() : null;
            case "CasterOriginOwner" -> resolveCasterOriginOwner(ability, teamManager);
            default -> {
                Grasscutter.getLogger().debug("Unknown ability target type: {}", target);
                yield entity;
            }
        };
    }

    private static GameEntity resolveCasterOriginOwner(Ability ability, TeamManager team) {
        var caster = team != null ? ability.getCasterEntity() : null;
        if (caster != null) return caster;

        var owner = ability.getOwner();
        var seen = new HashSet<GameEntity>();
        while (owner instanceof EntityClientGadget || owner instanceof EntityGadget) {
            if (!seen.add(owner)) return null;
            if (owner instanceof EntityClientGadget gadget) {
                owner = findGadgetOwner(gadget, gadget.getOriginalOwnerEntityId(), team);
                if (owner == null) owner = findGadgetOwner(gadget, gadget.getOwnerEntityId(), team);
            } else {
                owner = ((EntityGadget) owner).getOwner();
            }
        }
        return owner;
    }

    private static GameEntity findGadgetOwner(
            EntityClientGadget gadget, int ownerId, TeamManager team) {
        if (ownerId == 0) return null;
        if (team != null) {
            // Switching characters can remove the summoner from the scene index.
            for (var member : new ArrayList<>(team.getActiveTeam())) {
                if (member != null && member.getId() == ownerId) return member;
            }
        }
        var scene = gadget.getScene();
        return scene != null ? scene.getEntityById(ownerId) : null;
    }

    protected static void notifyGlobalValue(
            Ability ability, GameEntity target, String key, float value) {
        var packet = new PacketServerGlobalValueChangeNotify(target, key, value);
        var scene = target.getScene();
        if (scene != null) {
            scene.broadcastPacket(packet);
        } else {
            var player =
                    target instanceof EntityAvatar avatar
                            ? avatar.getPlayer()
                            : ability.getPlayerOwner();
            if (player != null) player.sendPacket(packet);
        }
    }
}
