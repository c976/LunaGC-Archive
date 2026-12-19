package emu.grasscutter.game.activity.leylinechallenge;

import emu.grasscutter.GameConstants;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.dungeons.challenge.DungeonChallenge;
import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.dungeons.challenge.trigger.ChallengeTrigger;
import emu.grasscutter.game.dungeons.challenge.trigger.InTimeTrigger;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.EnterReason;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.game.world.data.TeleportProperties;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.EnterTypeOuterClass.EnterType;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.event.player.PlayerTeleportEvent.TeleportType;
import emu.grasscutter.server.packet.send.PacketChallengeDataNotify;
import emu.grasscutter.server.packet.send.PacketMonsterForceAlertNotify;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 7.2.0 Stygian Onslaught (幽境危战) combat coordinator: preparation phase, three independent boss
 * rounds (in any unfinished order), native 7.2 Gallery / Stage / Settle notifications, retry, and
 * termination.
 */
public final class LeyLineChallengeCombat {
    private static final int GROUP = 5269001;
    private static final int STOP_REASON_CLIENT_INTERRUPT = 2;
    private static final int STOP_REASON_FINISHED = 9;
    private static final ConcurrentHashMap<Scene, Run> RUNS = new ConcurrentHashMap<>();

    private LeyLineChallengeCombat() {}

    private static final class Run {
        final Scene scene;
        final Player owner;
        final int difficulty;
        final int level;
        final Position origin;
        final String transaction;
        final StygianRounds rounds = new StygianRounds();
        final List<List<Integer>> savedTeams = new ArrayList<>(List.of(List.of(), List.of(), List.of()));
        final StygianNativeState.RoundRecord[] completedRecords = new StygianNativeState.RoundRecord[3];
        EntityGadget blossom;
        DungeonChallenge challenge;
        boolean prepared;
        boolean pendingStart;
        long stageBeginMillis = System.currentTimeMillis();
        int battleSceneBeginSeconds;
        int activeGallery;
        int wait = 90;

        Run(Player p, int difficulty, int level, List<List<Integer>> initialTeams) {
            this.owner = p;
            this.scene = p.getScene();
            this.difficulty = difficulty;
            this.level = level;
            this.origin = new Position(p.getPosition());
            this.transaction = p.getUid() + "-" + System.currentTimeMillis();
            this.activeGallery = StygianGalleryPackets.gallery(scene.getId(), false);
            applySavedTeams(initialTeams);
        }

        void applySavedTeams(List<List<Integer>> teams) {
            if (teams == null) return;
            for (int i = 0; i < Math.min(3, teams.size()); i++) {
                var slot = teams.get(i);
                if (slot != null) savedTeams.set(i, List.copyOf(slot));
            }
        }

        int gallery() {
            return activeGallery;
        }

        int timeLimit() {
            return LeyLineChallengeData.timeLimitSeconds(difficulty, LeyLineChallengeData.level(level));
        }

        byte[] currentGalleryInfo() {
            boolean battle = rounds.phase() == StygianRounds.Phase.BATTLE;
            int id = StygianGalleryPackets.gallery(scene.getId(), battle);
            int stage = battle ? StygianGalleryPackets.STAGE_START : StygianGalleryPackets.STAGE_PRESTART;
            int start = battle ? battleSceneBeginSeconds : (int) (stageBeginMillis / 1000);
            int end = battle ? battleSceneBeginSeconds + timeLimit() : 0;
            return StygianGalleryPackets.info(
                    id, owner.getUid(), scene.getPlayers().size(), stage, start, end);
        }

        void stopGallery(int reason) {
            scene.broadcastPacket(StygianGalleryPackets.stop(gallery(), reason));
        }

        List<Integer> currentAvatarIds() {
            var team = owner.getTeamManager().getCurrentTeamInfo();
            return team == null ? List.of() : List.copyOf(team.getAvatars());
        }

        List<StygianNativeState.RoundRecord> buildRecords() {
            var records = new ArrayList<StygianNativeState.RoundRecord>(3);
            var activeAvatars = currentAvatarIds();
            for (int i = 0; i < 3; i++) {
                int roundNum = i + 1;
                if (completedRecords[i] != null) {
                    records.add(completedRecords[i]);
                } else if (rounds.phase() == StygianRounds.Phase.BATTLE
                        && rounds.round() == roundNum) {
                    records.add(
                            new StygianNativeState.RoundRecord(
                                    0, false, roundNum, owner.getUid(), activeAvatars));
                } else {
                    records.add(
                            new StygianNativeState.RoundRecord(
                                    0, false, roundNum, 0, List.of()));
                }
            }
            return records;
        }

        void sync() {
            boolean battle = rounds.phase() == StygianRounds.Phase.BATTLE;
            int id = StygianGalleryPackets.gallery(scene.getId(), battle);
            activeGallery = id;
            int stage = battle ? StygianGalleryPackets.STAGE_START : StygianGalleryPackets.STAGE_PRESTART;
            int start = battle ? battleSceneBeginSeconds : (int) (stageBeginMillis / 1000);
            int end = battle ? battleSceneBeginSeconds + timeLimit() : 0;

            var galleryBytes =
                    StygianGalleryPackets.info(
                            id, owner.getUid(), scene.getPlayers().size(), stage, start, end);
            scene.broadcastPacket(
                    StygianNativeState.packet(
                            transaction,
                            owner.getUid(),
                            difficulty,
                            rounds.round(),
                            battle,
                            stageBeginMillis,
                            galleryBytes,
                            scene.getPlayers(),
                            buildRecords()));
            if (battle) {
                scene.broadcastPacket(StygianGalleryPackets.init(id));
                scene.broadcastPacket(
                        StygianGalleryPackets.start(
                                id, owner.getUid(), scene.getPlayers().size(), start, end));
            }
            scene.broadcastPacket(
                    StygianGalleryPackets.notify(
                            id, owner.getUid(), scene.getPlayers().size(), stage, start, end));
        }

        synchronized void prepare() {
            if (rounds.phase() != StygianRounds.Phase.PREPARE || blossom != null) return;
            stageBeginMillis = System.currentTimeMillis();
            sync();
            var pos = new Position(origin.getX(), origin.getY(), origin.getZ() + 3);
            blossom = new EntityGadget(scene, 73051002, pos, new Position(0, 0, 0));
            blossom.setGroupId(GROUP);
            blossom.setConfigId(1000 + rounds.round());
            var worktop = new GadgetWorktop(blossom);
            worktop.addWorktopOptions(new int[] {7});
            worktop.setOnSelectWorktopOptionEvent(
                    (g, option) -> {
                        if (option == 7) begin();
                        return false;
                    });
            blossom.replaceContent(worktop);
            scene.addEntity(blossom);
            Grasscutter.getLogger()
                    .info(
                            "Stygian prepare uid={} round={} scene={} (no monsters)",
                            owner.getUid(),
                            rounds.round(),
                            scene.getId());
        }

        synchronized void begin() {
            if (RUNS.get(scene) != this
                    || rounds.phase() != StygianRounds.Phase.PREPARE
                    || scene.getPlayers().isEmpty()
                    || !loaded()) return;
            var levelData = LeyLineChallengeData.level(level);
            int roundNum = rounds.round();
            int index = roundNum - 1;
            if (levelData == null
                    || index < 0
                    || index >= levelData.levelConfigIds().size()) return;
            int levelConfigId = levelData.levelConfigIds().get(index);
            var bossConfig = LeyLineChallengeData.bossConfig(levelConfigId);
            int monsterId =
                    StygianBossRoster.monsterForConfig(
                            difficulty,
                            levelConfigId,
                            LeyLineChallengeData.levelConfigIcon(levelConfigId));
            var data = GameData.getMonsterDataMap().get(monsterId);
            if (data == null) return;

            var pos =
                    bossConfig != null && bossConfig.pos() != null
                            ? new Position(bossConfig.pos())
                            : new Position(origin.getX(), origin.getY(), origin.getZ() + 10);
            var rot =
                    bossConfig != null && bossConfig.rot() != null
                            ? new Position(bossConfig.rot())
                            : new Position(0, 180, 0);
            int monsterLevel = StygianBossRoster.level(difficulty, levelData);
            var monster = new StygianBossMonster(scene, data, pos, rot, monsterLevel, bossConfig);
            monster.setGroupId(GROUP);
            monster.setConfigId(roundNum);
            if (!rounds.start(monster.getId())) return;
            pendingStart = false;
            stageBeginMillis = System.currentTimeMillis();
            battleSceneBeginSeconds = scene.getSceneTimeSeconds();

            // Stop prepare gallery, announce BATTLE stage & gallery, then remove worktop and spawn boss.
            scene.broadcastPacket(
                    StygianGalleryPackets.stop(
                            StygianGalleryPackets.gallery(scene.getId(), false),
                            STOP_REASON_FINISHED));
            sync();
            if (blossom != null) {
                scene.removeEntity(blossom);
                blossom = null;
            }

            var group = new SceneGroup();
            group.id = GROUP;
            int limit = timeLimit();
            challenge =
                    new DungeonChallenge(
                            scene,
                            group,
                            1,
                            1,
                            List.of(3, limit),
                            limit,
                            3,
                            List.of(new BossTrigger(this), new InTimeTrigger()));
            scene.setChallenge(challenge);
            challenge.start();
            scene.addEntity(monster);
            scene.broadcastPacket(new PacketMonsterForceAlertNotify(monster.getId()));
            Grasscutter.getLogger()
                    .info(
                            "Stygian round started uid={} difficulty={} round={} monster={} level={} entity={}",
                            owner.getUid(),
                            difficulty,
                            roundNum,
                            monsterId,
                            monsterLevel,
                            monster.getId());
        }

        private List<Long> resolveAvatarGuids(Player p, List<Integer> avatarIds) {
            if (avatarIds == null || avatarIds.isEmpty()) return null;
            var guids = new ArrayList<Long>(avatarIds.size());
            for (int id : avatarIds) {
                var avatar = p.getAvatars().getAvatarById(id);
                if (avatar == null) return null;
                guids.add(avatar.getGuid());
            }
            return guids;
        }

        private int reloadForRoundStart(Player p, List<Long> guids) {
            // Only the temporary party changes; saved world parties remain intact.
            p.getTeamManager().setupTemporaryTeam(List.of(guids));
            p.getTeamManager().useTemporaryTeam(0);
            pendingStart = true;
            wait = 90;
            int dungeon = scene.getDungeonManager().getDungeonData().getId();
            boolean moved =
                    p.getWorld()
                            .transferPlayerToScene(
                                    p,
                                    TeleportProperties.builder()
                                            .sceneId(scene.getId())
                                            .dungeonId(dungeon)
                                            .teleportType(TeleportType.INTERNAL)
                                            .enterType(EnterType.EnterType_ENTER_DUNGEON)
                                            .enterReason(EnterReason.DungeonEnter)
                                            .teleportTo(new Position(origin))
                                            .build());
            if (!moved) {
                pendingStart = false;
                return 14289;
            }
            p.getWorld().setPaused(false);
            return 0;
        }

        synchronized int setTeams(Player p, int reqDifficulty, List<List<Integer>> teams) {
            if (p != owner) return 14279;
            if (reqDifficulty != difficulty
                    || rounds.phase() != StygianRounds.Phase.PREPARE
                    || pendingStart) return 14277;
            for (var slot : teams) {
                for (int avatarId : slot) {
                    if (p.getAvatars().getAvatarById(avatarId) == null) return 14276;
                }
            }
            applySavedTeams(teams);
            sync();
            return 0;
        }

        synchronized int confirm(Player p, StygianRoundRequest request) {
            if (p != owner) return 14279;
            if (pendingStart || rounds.phase() != StygianRounds.Phase.PREPARE || !loaded()) {
                return 14277;
            }
            if (rounds.isRoundCleared(request.round())) return 14278;

            List<Integer> chosen =
                    request.hasTeam()
                            ? request.avatars()
                            : savedTeams.get(request.round() - 1);
            if (chosen == null || chosen.isEmpty()) {
                chosen = currentAvatarIds();
            }
            var guids = resolveAvatarGuids(p, chosen);
            if (guids == null || guids.isEmpty()) return 14276;

            if (!rounds.selectRound(request.round())) return 14278;
            savedTeams.set(request.round() - 1, List.copyOf(chosen));
            return reloadForRoundStart(p, guids);
        }

        synchronized int startFromRequest(Player p, List<List<Integer>> teams) {
            if (p != owner) return 14279;
            if (rounds.phase() == StygianRounds.Phase.BATTLE) {
                sync();
                return 0;
            }
            if (pendingStart || rounds.phase() != StygianRounds.Phase.PREPARE || !loaded()) {
                return 14277;
            }
            if (teams != null && !teams.isEmpty()) {
                for (var slot : teams) {
                    for (int avatarId : slot) {
                        if (p.getAvatars().getAvatarById(avatarId) == null) return 14276;
                    }
                }
                applySavedTeams(teams);
            }
            var chosen = savedTeams.get(rounds.round() - 1);
            if (chosen != null && !chosen.isEmpty()) {
                var guids = resolveAvatarGuids(p, chosen);
                if (guids == null) return 14276;
                p.getTeamManager().setupTemporaryTeam(List.of(guids));
                p.getTeamManager().useTemporaryTeam(0);
            }
            begin();
            return 0;
        }

        synchronized int terminate(Player p) {
            if (p != owner) return 14279;
            if (rounds.phase() != StygianRounds.Phase.BATTLE) return 14277;
            clearBattleEntities(STOP_REASON_CLIENT_INTERRUPT);
            rounds.abortBattle();
            prepare();
            return 0;
        }

        synchronized int retry(Player p) {
            if (p != owner) return 14279;
            if (rounds.phase() == StygianRounds.Phase.COMPLETE
                    || rounds.phase() == StygianRounds.Phase.EXITED) return 14277;
            if (rounds.phase() == StygianRounds.Phase.BATTLE) {
                clearBattleEntities(STOP_REASON_CLIENT_INTERRUPT);
                rounds.abortBattle();
            }
            var chosen = savedTeams.get(rounds.round() - 1);
            if (chosen == null || chosen.isEmpty()) chosen = currentAvatarIds();
            var guids = resolveAvatarGuids(p, chosen);
            if (guids == null || guids.isEmpty()) return 14276;
            return reloadForRoundStart(p, guids);
        }

        private void clearBattleEntities(int stopReason) {
            stopGallery(stopReason);
            if (scene.getChallenge() != null) scene.getChallenge().abortQuiet();
            scene.setChallenge(null);
            for (var entity : List.copyOf(scene.getEntities().values())) {
                if (entity.getGroupId() == GROUP && entity != blossom) {
                    scene.removeEntity(entity);
                }
            }
        }

        boolean loaded() {
            var members = prepared ? scene.getPlayers() : scene.getWorld().getPlayers();
            return members.stream()
                    .allMatch(
                            p ->
                                    p.isOnline()
                                            && p.getScene() == scene
                                            && p.getSceneLoadState()
                                                    == Player.SceneLoadState.LOADED);
        }

        synchronized void defeated(WorldChallenge c, EntityMonster monster) {
            int finishedRound = rounds.round();
            if (!rounds.defeated(monster.getId())) return;
            long elapsedMs = Math.max(1000L, System.currentTimeMillis() - stageBeginMillis);
            int costSeconds = (int) ((elapsedMs + 999L) / 1000L);
            var avatars = currentAvatarIds();
            var record =
                    new StygianNativeState.RoundRecord(
                            costSeconds, true, finishedRound, owner.getUid(), avatars);
            completedRecords[finishedRound - 1] = record;

            stopGallery(STOP_REASON_FINISHED);
            scene.broadcastPacket(new PacketChallengeDataNotify(c, 1, rounds.cleared()));
            scene.broadcastPacket(
                    StygianNativeState.settle(
                            difficulty,
                            finishedRound,
                            true,
                            true,
                            record,
                            buildRecords(),
                            avatars));

            if (rounds.phase() == StygianRounds.Phase.COMPLETE) {
                c.done();
                if (scene.getDungeonManager() != null
                        && !scene.getDungeonManager().isFinishedSuccessfully()) {
                    scene.getDungeonManager().finishDungeon();
                }
                Grasscutter.getLogger().info("Stygian three rounds complete uid={}", owner.getUid());
            } else {
                // Finish this round's HUD without settling the whole dungeon yet.
                c.finishSuccessQuiet();
                scene.setChallenge(null);
                prepare();
            }
        }

        synchronized void cancel() {
            if (rounds.phase() == StygianRounds.Phase.EXITED) return;
            stopGallery(STOP_REASON_CLIENT_INTERRUPT);
            rounds.exit();
            if (scene.getChallenge() != null) scene.getChallenge().abortQuiet();
            scene.setChallenge(null);
            if (blossom != null) {
                scene.removeEntity(blossom);
                blossom = null;
            }
            for (var entity : List.copyOf(scene.getEntities().values())) {
                if (entity.getGroupId() == GROUP) scene.removeEntity(entity);
            }
            RUNS.remove(scene, this);
        }

        void tick() {
            synchronized (this) {
                if (RUNS.get(scene) != this) return;
                if (scene.getPlayers().isEmpty()
                        || rounds.phase() == StygianRounds.Phase.EXITED) {
                    cancel();
                    return;
                }
                if (!prepared) {
                    if (loaded()) {
                        prepared = true;
                        prepare();
                    } else if (--wait == 0) {
                        cancel();
                        return;
                    }
                } else if (pendingStart) {
                    if (loaded()) begin();
                    else if (--wait == 0) {
                        pendingStart = false;
                        exit(owner);
                        return;
                    }
                }
            }
            owner.getServer().getScheduler().scheduleDelayedTask(this::tick, 1);
        }
    }

    private static final class BossTrigger extends ChallengeTrigger {
        final Run run;

        BossTrigger(Run run) {
            this.run = run;
        }

        @Override
        public void onBegin(WorldChallenge c) {
            c.getScene().broadcastPacket(new PacketChallengeDataNotify(c, 1, run.rounds.cleared()));
        }

        @Override
        public void onMonsterDeath(WorldChallenge c, EntityMonster monster) {
            run.defeated(c, monster);
        }

        @Override
        public void onFinish(WorldChallenge c) {
            if (!c.isSuccess() && run.rounds.phase() == StygianRounds.Phase.BATTLE) {
                run.terminate(run.owner);
            }
        }
    }

    public static void scheduleStart(Player player, int difficulty, int levelId) {
        scheduleStart(player, difficulty, levelId, List.of());
    }

    public static void scheduleStart(
            Player player, int difficulty, int levelId, List<List<Integer>> initialTeams) {
        if (player.getScene() == null) return;
        Run run = new Run(player, difficulty, levelId, initialTeams);
        Run old = RUNS.put(player.getScene(), run);
        if (old != null) old.cancel();
        player.getServer().getScheduler().scheduleDelayedTask(run::tick, 1);
    }

    public static boolean active(Player p) {
        return p != null && p.getScene() != null && RUNS.containsKey(p.getScene());
    }

    public static int setTeams(Player p, int difficulty, List<List<Integer>> teams) {
        Run run = p == null || p.getScene() == null ? null : RUNS.get(p.getScene());
        return run == null ? 14272 : run.setTeams(p, difficulty, teams);
    }

    public static int confirmRound(Player p, StygianRoundRequest request) {
        Run run = p == null || p.getScene() == null ? null : RUNS.get(p.getScene());
        return run == null ? 14272 : run.confirm(p, request);
    }

    public static int startBattle(Player p, List<List<Integer>> teams) {
        Run run = p == null || p.getScene() == null ? null : RUNS.get(p.getScene());
        return run == null ? 14272 : run.startFromRequest(p, teams);
    }

    public static int retryRound(Player p) {
        Run run = p == null || p.getScene() == null ? null : RUNS.get(p.getScene());
        return run == null ? 14272 : run.retry(p);
    }

    public static int terminateRound(Player p) {
        Run run = p == null || p.getScene() == null ? null : RUNS.get(p.getScene());
        return run == null ? 14272 : run.terminate(p);
    }

    public static BasePacket galleries(Player p) {
        Run run = p == null || p.getScene() == null ? null : RUNS.get(p.getScene());
        if (run == null || run.rounds.phase() == StygianRounds.Phase.COMPLETE) {
            return new BasePacket(PacketOpcodes.GetAllSceneGalleryInfoRsp);
        }
        return StygianGalleryPackets.nested(
                PacketOpcodes.GetAllSceneGalleryInfoRsp, 10, run.currentGalleryInfo());
    }

    public static boolean exit(Player p) {
        Run run = p == null || p.getScene() == null ? null : RUNS.get(p.getScene());
        if (run == null) return false;
        // A guest may leave without cancelling the host's ongoing encounter.
        boolean closeRoom = p == run.scene.getWorld().getHost();
        if (closeRoom) run.cancel();
        var participants = closeRoom ? List.copyOf(run.scene.getPlayers()) : List.of(p);
        for (var member : participants) {
            if (run.scene.getDungeonManager() != null) {
                run.scene.getDungeonManager().unsetTrialTeam(member);
            }
            member.getTeamManager().cleanTemporaryTeam();
            int previous = member.getPrevSceneForDungeon() > 0 ? member.getPrevSceneForDungeon() : 3;
            Position position = member.getPrevPosForDungeon();
            if (position == null) position = new Position(GameConstants.START_POSITION);
            boolean moved =
                    member.getWorld()
                            .transferPlayerToScene(member, previous, new Position(position));
            Grasscutter.getLogger()
                    .info(
                            "Stygian exit uid={} scene={} restoredScene={} result={}",
                            member.getUid(),
                            run.scene.getId(),
                            previous,
                            moved);
        }
        return true;
    }

    public static boolean interrupt(Player p, int gallery) {
        Run run = p == null || p.getScene() == null ? null : RUNS.get(p.getScene());
        if (run == null || gallery != run.gallery()) return false;
        return exit(p);
    }
}
