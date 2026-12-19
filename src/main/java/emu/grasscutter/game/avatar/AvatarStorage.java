package emu.grasscutter.game.avatar;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.inventory.EquipType;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.player.BasePlayerManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.event.entity.EntityCreationEvent;
import emu.grasscutter.server.packet.send.PacketAvatarChangeCostumeNotify;
import emu.grasscutter.server.packet.send.PacketAvatarEquipChangeNotify;
import emu.grasscutter.server.packet.send.PacketAvatarFlycloakChangeNotify;
import emu.grasscutter.server.packet.send.PacketAvatarTraceEffectChangeNotify;
import emu.grasscutter.server.packet.send.PacketAvatarWeaponSkinDataNotify;
import emu.grasscutter.server.packet.send.PacketSceneEntityUpdateNotify;
import emu.grasscutter.server.packet.send.PacketSceneTeamUpdateNotify;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class AvatarStorage extends BasePlayerManager implements Iterable<Avatar> {
    private final Int2ObjectMap<Avatar> avatars;
    private final Long2ObjectMap<Avatar> avatarsGuid;

    public AvatarStorage(Player player) {
        super(player);
        this.avatars = new Int2ObjectOpenHashMap<>();
        this.avatarsGuid = new Long2ObjectOpenHashMap<>();
    }

    public Int2ObjectMap<Avatar> getAvatars() {
        return avatars;
    }

    public int getAvatarCount() {
        return this.avatars.size();
    }

    public Avatar getAvatarById(int id) {
        return getAvatars().get(id);
    }

    public Avatar getAvatarByGuid(long id) {
        return avatarsGuid.get(id);
    }

    public boolean hasAvatar(int id) {
        return getAvatars().containsKey(id);
    }

    public boolean addAvatar(Avatar avatar) {
        if (avatar.getAvatarData() == null || this.hasAvatar(avatar.getAvatarId())) {
            return false;
        }

        // Set owner first
        avatar.setOwner(getPlayer());

        // Put into maps
        this.avatars.put(avatar.getAvatarId(), avatar);
        this.avatarsGuid.put(avatar.getGuid(), avatar);

        avatar.save();

        return true;
    }

    public void addStartingWeapon(Avatar avatar) {
        // Make sure avatar owner is this player
        if (avatar.getPlayer() != this.getPlayer()) {
            return;
        }

        // Create weapon
        GameItem weapon = new GameItem(avatar.getAvatarData().getInitialWeapon());

        // Skip weapons the avatar can't hold (10000134/10000135 are crossbow avatars whose
        // initialWeapon is a sword). Otherwise the unequipped weapon is left in the inventory
        // and postLoad creates another one on every login.
        if (weapon.getItemData() != null && avatar.acceptsWeaponType(weapon.getItemData())) {
            this.getPlayer().getInventory().addItem(weapon);

            avatar.equipItem(weapon, true);
        }
    }

    public boolean wearFlycloak(List<Long> avatarGuids, int flycloakId) {
        if (avatarGuids.isEmpty() || !getPlayer().getFlyCloakList().contains(flycloakId))
            return false;

        var targets = new java.util.LinkedHashSet<Avatar>();
        for (long guid : avatarGuids) {
            var avatar = this.getAvatarByGuid(guid);
            if (avatar == null) return false;
            targets.add(avatar);
        }
        for (var avatar : targets) {
            avatar.setFlyCloak(flycloakId);
            avatar.save();
            getPlayer().sendPacket(new PacketAvatarFlycloakChangeNotify(avatar));
        }
        return true;
    }

    public boolean changeCostume(long avatarGuid, int costumeId) {
        Avatar avatar = this.getAvatarByGuid(avatarGuid);

        if (avatar == null) {
            return false;
        }

        if (costumeId != 0) {
            var costume = GameData.getAvatarCostumeDataMap().get(costumeId);
            if (costume == null
                    || costume.getCharacterId() != avatar.getAvatarId()
                    || !getPlayer().getCostumeList().contains(costumeId)) return false;
        }

        avatar.setCostume(costumeId);
        avatar.save();

        // Update entity
        EntityAvatar entity = avatar.getAsEntity();
        if (entity == null) {
            entity =
                    EntityCreationEvent.call(
                            EntityAvatar.class,
                            new Class<?>[] {Avatar.class},
                            new Object[] {avatar});
            getPlayer().getWorld().broadcastPacket(new PacketAvatarChangeCostumeNotify(entity));
        } else {
            getPlayer().getWorld().broadcastPacket(new PacketAvatarChangeCostumeNotify(entity));
        }

        // Notify costume change to HomeWorld
        this.getPlayer().getHome().onPlayerChangedAvatarCostume(avatar);

        // Done
        return true;
    }

    public boolean canChangeWeaponSkin(List<Long> avatarGuids, int weaponSkinId) {
        return avatarGuids != null
                && !avatarGuids.isEmpty()
                && weaponSkinId >= 0
                && this.getPlayer().hasWeaponSkin(weaponSkinId)
                && avatarGuids.stream()
                        .allMatch(guid -> guid != null && this.getAvatarByGuid(guid) != null);
    }

    public boolean changeWeaponSkin(List<Long> avatarGuids, int weaponSkinId) {
        if (!this.canChangeWeaponSkin(avatarGuids, weaponSkinId)) return false;
        Player player = this.getPlayer();

        List<Long> changed = new ArrayList<>();
        for (long guid : avatarGuids) {
            Avatar avatar = this.getAvatarByGuid(guid);
            if (avatar.getWeaponSkinId() == weaponSkinId) continue;

            avatar.setWeaponSkinId(weaponSkinId);
            avatar.save();
            changed.add(guid);
        }

        player.sendPacket(new PacketAvatarWeaponSkinDataNotify(player));
        if (!changed.isEmpty()) {
            // Team update alone does not rebuild the weapon model. Send a REPLACE
            // disappear/appear pair per affected on-field avatar - the exact sequence
            // used when switching characters - so the client re-creates the entity
            // from fresh SceneAvatarInfo (new weapon skin).
            var scene = player.getScene();
            if (scene != null) {
                player.sendPacket(new PacketSceneTeamUpdateNotify(player));
                for (var entity : player.getTeamManager().getActiveTeam()) {
                    if (!changed.contains(entity.getAvatar().getGuid())) continue;
                    if (!scene.getEntities().containsKey(entity.getId())) continue;
                    scene.replaceEntity(entity, entity);
                    // In-place entity refresh (7.1 SceneEntityUpdateNotify) with the
                    // costume-change vision; clients rebuild skin meshes without respawning.
                    scene.broadcastPacket(
                            new PacketSceneEntityUpdateNotify(
                                    entity, VisionType.VisionType_VISION_CHANGE_COSTUME, 0));
                }
            }
            // Flash a different weapon and switch back: the client re-reads the skin on
            // each equip change. Best fake is the avatar's default weapon (initialWeapon,
            // same type by definition), else any same-type spare, prefer one not equipped
            // on another avatar; last resort any other weapon. Notify-only - the server's
            // real equipment state is never touched.
            for (long guid : changed) {
                Avatar avatar = this.getAvatarByGuid(guid);
                if (avatar == null) continue;
                GameItem weapon = avatar.getWeapon();
                if (weapon == null) continue;

                int wantDigit = (weapon.getItemId() / 1000) % 10;
                int initialId = avatar.getAvatarData().getInitialWeapon();

                GameItem other = null;
                int bestScore = Integer.MAX_VALUE;
                for (GameItem item : player.getInventory().getItems().values()) {
                    if (item.getItemData() == null) continue;
                    if (item.getItemData().getEquipType() != EquipType.EQUIP_WEAPON) continue;
                    if (item.getGuid() == weapon.getGuid()) continue;
                    int tier =
                            item.getItemId() == initialId
                                    ? 0
                                    : ((item.getItemId() / 1000) % 10 == wantDigit ? 1 : 2);
                    boolean inUse =
                            this.avatars.values().stream()
                                    .anyMatch(a -> a.getEquips().containsValue(item));
                    int score = tier * 2 + (inUse ? 1 : 0);
                    if (score < bestScore) {
                        bestScore = score;
                        other = item;
                    }
                    if (bestScore == 0) break;
                }
                if (other == null) continue;
                player.sendPacket(new PacketAvatarEquipChangeNotify(avatar, other));
                player.sendPacket(new PacketAvatarEquipChangeNotify(avatar, weapon));
            }
        }
        return true;
    }

    public boolean changeTraceEffect(long avatarGuid, int traceEffectId) {
        Avatar avatar = this.getAvatarByGuid(avatarGuid);
        if (avatar == null
                || (traceEffectId != 0
                        && !getPlayer().getTraceEffectList().contains(traceEffectId))) {
            return false;
        }
        if (avatar.getTraceEffect() == traceEffectId) return true;

        avatar.setTraceEffect(traceEffectId);
        avatar.save();
        var scene = getPlayer().getScene();
        EntityAvatar entity = avatar.getAsEntity();
        if (scene != null && entity != null && scene.getEntities().get(entity.getId()) == entity) {
            scene.broadcastPacket(new PacketAvatarTraceEffectChangeNotify(entity));
        }
        return true;
    }

    public void loadFromDatabase() {
        if (this.isLoaded()) return;

        List<Avatar> avatars = DatabaseHelper.getAvatars(getPlayer());

        for (Avatar avatar : avatars) {
            // Should never happen
            if (avatar.getObjectId() == null || avatar.isTrialAvatar()) {
                continue;
            }

            AvatarData avatarData = GameData.getAvatarDataMap().get(avatar.getAvatarId());
            AvatarSkillDepotData skillDepot =
                    GameData.getAvatarSkillDepotDataMap().get(avatar.getSkillDepotId());
            if (avatarData == null || skillDepot == null) {
                continue;
            }

            // Set ownerships
            avatar.setAvatarData(avatarData);
            avatar.setSkillDepot(skillDepot);
            avatar.setOwner(getPlayer());

            // Force recalc of const boosted skills
            avatar.recalcConstellations();

            // Add to avatar storage
            this.avatars.put(avatar.getAvatarId(), avatar);
            this.avatarsGuid.put(avatar.getGuid(), avatar);

            // Set main character skill depot data, fixes loading with no element every login
            if ((avatar.getAvatarId() == 10000007) || (avatar.getAvatarId() == 10000005)) {
                avatar.setSkillDepot(skillDepot);
                avatar.setSkillDepotData(skillDepot);
                avatar.save();
            }
        }

        this.setLoaded(true);
    }

    public void postLoad() {
        for (Avatar avatar : this) {
            // Weapon check
            if (avatar.getWeapon() == null) {
                this.addStartingWeapon(avatar);
            }
            // Recalc stats
            avatar.recalcStats();
        }
    }

    @Override
    public Iterator<Avatar> iterator() {
        return getAvatars().values().iterator();
    }
}
