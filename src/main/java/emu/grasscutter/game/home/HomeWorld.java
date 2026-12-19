package emu.grasscutter.game.home;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityTeam;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.SystemHintOuterClass;
import emu.grasscutter.net.proto.SystemHintTypeOuterClass;
import emu.grasscutter.server.born.BornIntroGate;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.packet.send.PacketDelTeamEntityNotify;
import emu.grasscutter.server.packet.send.PacketPlayerChatNotify;
import emu.grasscutter.server.packet.send.PacketPlayerGameTimeNotify;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import lombok.Getter;

@Getter
public class HomeWorld extends World {
    private final GameHome home;
    private HomeModuleManager moduleManager;

    public HomeWorld(GameServer server, Player owner) {
        super(server, owner);

        GameHome ownerHome = owner.getHome();
        boolean freshBorn = BornIntroGate.isAwaiting(owner.getSession());

        // A brand-new 7.1 player has no persisted Home yet. Avoid putting the synchronous database
        // miss/default-home save on the first scene-entry critical path.
        this.home =
                ownerHome != null
                        ? ownerHome
                        : freshBorn
                                ? GameHome.create(owner.getUid())
                                : GameHome.getByUid(owner.getUid());

        // Fresh players also have no realm selected yet. Build the module manager once a valid
        // realm
        // exists instead of creating unusable Home scenes during the native born handoff.
        if (!freshBorn || owner.getCurrentRealmId() > 0) {
            this.refreshModuleManager();
        }
    }

    @Override
    public boolean onTick() {
        if (this.getPlayerCount() == 0) {
            return true;
        }
        if (this.moduleManager == null) {
            return false;
        }
        this.moduleManager.tick();

        if (this.getTickCount() % 10 == 0) {
            this.getPlayers().forEach(p -> p.sendPacket(new PacketPlayerGameTimeNotify(p)));
        }

        if (this.isInHome(this.getHost()) && this.getTickCount() % 60 == 0) {
            this.getHost().updatePlayerGameTime(this.getCurrentWorldTime());
        }

        this.tickCount++;
        return false;
    }

    public void refreshModuleManager() {
        if (this.moduleManager != null) {
            this.moduleManager.onRemovedModule();
        }

        this.moduleManager = new HomeModuleManager(this);
        this.moduleManager.onSetModule();
    }

    public int getActiveOutdoorSceneId() {
        return this.getHost().getCurrentRealmId() + 2000;
    }

    public int getActiveIndoorSceneId() {
        return this.isRealmIdValid()
                ? this.getSceneById(this.getActiveOutdoorSceneId()).getSceneItem().getRoomSceneId()
                : -1;
    }

    public boolean isRealmIdValid() {
        return this.getSceneById(this.getHost().getCurrentRealmId() + 2000) != null;
    }

    @Override
    public synchronized void addPlayer(Player player) {
        this.addPlayer(player, player.getSceneId());
    }

    @Override
    public synchronized void addPlayer(Player player, int newSceneId) {
        if (this.getPlayers().contains(player)) {
            return;
        }

        if (player.getWorld() != null) {
            player.getWorld().removePlayer(player);
        }

        player.setWorld(this);
        player.setPeerId(0);
        this.getPlayers().add(player);

        if (this.getHost().equals(player)) {
            player.setPeerId(1);
        } else {
            player.setPeerId(this.getNextPeerId());
        }

        player.getTeamManager().setEntity(new EntityTeam(player));

        if (this.isMultiplayer()) {
            player.getTeamManager()
                    .getMpTeam()
                    .copyFrom(
                            player.getTeamManager().getCurrentSinglePlayerTeamInfo(),
                            player.getTeamManager().getMaxTeamSize());
            player.getTeamManager().setCurrentCharacterIndex(0);

            if (!player.equals(this.getHost())) {
                this.broadcastPacket(
                        new PacketPlayerChatNotify(
                                player,
                                0,
                                SystemHintOuterClass.SystemHint.newBuilder()
                                        .setType(
                                                SystemHintTypeOuterClass.SystemHintType
                                                        .SYSTEM_HINT_TYPE_CHAT_ENTER_WORLD
                                                        .getNumber())
                                        .build()));
            }
        }

        player.setSceneId(newSceneId);
        var scene = this.getSceneById(newSceneId);
        scene.addPlayer(player);

        if (this.getPlayers().size() > 1) {
            this.updatePlayerInfos(player);
        }
    }

    @Override
    public synchronized void removePlayer(Player player) {
        this.broadcastPacket(
                new PacketDelTeamEntityNotify(
                        player.getSceneId(),
                        this.getPlayers().stream()
                                .map(p ->
                                        p.getTeamManager().getEntity() == null
                                                ? 0
                                                : p.getTeamManager().getEntity().getId())
                                .toList()));

        this.getPlayers().remove(player);
        player.setWorld(null);

        var scene = this.getSceneById(player.getSceneId());
        if (scene != null) {
            scene.removePlayer(player);
        }

        if (!this.getPlayers().isEmpty()) {
            this.updatePlayerInfos(player);
        }

        this.broadcastPacket(
                new PacketPlayerChatNotify(
                        player,
                        0,
                        SystemHintOuterClass.SystemHint.newBuilder()
                                .setType(
                                        SystemHintTypeOuterClass.SystemHintType
                                                .SYSTEM_HINT_TYPE_CHAT_LEAVE_WORLD
                                                .getNumber())
                                .build()));
    }

    @Override
    @Nullable public HomeScene getSceneById(int sceneId) {
        var scene = this.getScenes().get(sceneId);
        if (scene instanceof HomeScene homeScene) {
            return homeScene;
        }

        var sceneData = GameData.getSceneDataMap().get(sceneId);
        if (sceneData != null) {
            scene = new HomeScene(this, sceneData);
            this.registerScene(scene);
            return (HomeScene) scene;
        }

        return null;
    }

    @Override
    public synchronized int getNextPeerId() {
        int candidate = 2; // Slot 1 belongs to the home owner, including while they are away.
        var occupied = this.getPlayers().stream().map(Player::getPeerId).toList();
        while (occupied.contains(candidate)) candidate++;
        return candidate;
    }

    @Override
    public int getHostPeerId() {
        return 1;
    }

    @Override
    public synchronized void setHost(Player host) {
        super.setHost(host);
    }

    @Override
    public final boolean isMultiplayer() {
        return true;
    }

    @Override
    public final boolean isPaused() {
        return false;
    }

    @Override
    public final boolean isTimeLocked() {
        return false;
    }

    public int getOwnerUid() {
        return this.getHost().getUid();
    }

    public List<Player> getGuests() {
        return this.getPlayers().stream().filter(player -> !player.equals(this.getHost())).toList();
    }

    public boolean isInHome(Player player) {
        return this.getPlayers().contains(player);
    }

    public void ifHost(Player hostOrGuest, Consumer<Player> ifHost) {
        if (this.getHost().equals(hostOrGuest)) {
            ifHost.accept(hostOrGuest);
        }
    }

    public void sendPacketToHostIfOnline(BasePacket basePacket) {
        if (this.getHost().isOnline()) {
            this.getHost().sendPacket(basePacket);
        }
    }
}
