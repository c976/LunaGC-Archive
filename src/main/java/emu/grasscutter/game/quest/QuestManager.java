package emu.grasscutter.game.quest;

import static emu.grasscutter.GameConstants.DEBUG;
import static emu.grasscutter.config.Configuration.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.*;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.GivingRecordOuterClass.GivingRecord;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.ConversionUtils;
import io.netty.util.concurrent.FastThreadLocalThread;
import it.unimi.dsi.fastutil.ints.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.annotation.Nonnull;
import lombok.*;

public final class QuestManager extends BasePlayerManager {
    @Getter private final Player player;

    @Getter private final Int2ObjectMap<GameMainQuest> mainQuests;
    @Getter private Int2ObjectMap<int[]> acceptProgressLists;
    @Getter private final List<Integer> loggedQuests;

    private long lastTimeVarCheck = -1;
    private long lastGameTimeWindowHour = Long.MIN_VALUE;
    private transient long nextRangeCheckTime;
    private int lastReadySceneId;

    // One thread, not four: quest events mutate shared quest state and racing them corrupted it.
    public static final ExecutorService eventExecutor =
            new ThreadPoolExecutor(
                    1,
                    1,
                    60,
                    TimeUnit.SECONDS,
                    new LinkedBlockingDeque<>(1000),
                    FastThreadLocalThread::new,
                    new ThreadPoolExecutor.CallerRunsPolicy());

    public static long getQuestKey(int mainQuestId) {
        QuestEncryptionKey questEncryptionKey =
                GameData.getMainQuestEncryptionMap().get(mainQuestId);
        return questEncryptionKey != null ? questEncryptionKey.getEncryptionKey() : 0L;
    }

    public QuestManager(Player player) {
        super(player);

        this.player = player;
        this.mainQuests = new Int2ObjectOpenHashMap<>();
        this.loggedQuests = new ArrayList<>();
        this.acceptProgressLists = new Int2ObjectOpenHashMap<>();

        if (DEBUG) {
            this.loggedQuests.addAll(
                    List.of(
                            31101, // Quest which holds talks 30902 and 30904.
                            35001, // Quest which unlocks world border and starts act 2.
                            30901, // Quest which is completed upon finishing all 3 initial
                            // dungeons.
                            30903, // Quest which is finished when re-entering scene 3. (home world)
                            30904, // Quest which unlocks the Adventurers' Guild
                            46904, // Quest which is required to be started, but not completed for
                            // 31101's talks
                            // to begin.
                            // This quest is related to obtaining your first Anemoculus.

                            35104, // Quest which is required to be finished for 46904 to begin.
                            // This quest requires 31101 not be finished.
                            // This quest should be accepted when the account is created.

                            // These quests currently have bugged triggers.
                            30700, // Quest which is responsible for unlocking Crash Course.
                            30800, // Quest which is responsible for unlocking Sparks Amongst the
                            // Pages.
                            47001,
                            47002,
                            47003,
                            47004,
                            2010103,
                            2010144, // Prologue Act 2: Chasing Shadows,
                            2012 // This is the main quest ID for Chapter 2 Act 1.
                            // Used for debugging giving items.
                            ));
        }
    }

    /**
     * Whether quests actually run: questing on and big-world scripts on. What the client is shown
     * has to follow this too - an unfinished quest sent while quests cannot progress sits in the
     * tracker forever, with a "return to quest point" button for its far-away step.
     */
    public static boolean isQuestingActive() {
        return SERVER.game.enableScriptInBigWorld && GAME_OPTIONS.questing.enabled;
    }

    /**
     * Whether this quest is shown to the client: questing is on, or its line was added by command.
     */
    public static boolean isQuestVisible(GameQuest quest) {
        return isQuestingActive()
                || (quest != null
                        && quest.getMainQuest() != null
                        && quest.getMainQuest().isAddedByCommand());
    }

    /** Checks if questing can be enabled. */
    public boolean isQuestingEnabled() {
        // Check if scripts are enabled.
        if (!SERVER.game.enableScriptInBigWorld) {
            Grasscutter.getLogger().warn("Questing is disabled without scripts enabled.");
            return false;
        }

        return GAME_OPTIONS.questing.enabled;
    }

    /**
     * Attempts to add the giving action.
     *
     * @param givingId The giving action ID.
     */
    public void addGiveItemAction(int givingId) throws IllegalStateException {
        var progress = this.player.getPlayerProgress();
        var givings = progress.getItemGivings();

        // Check if the action is not present.
        if (!givings.containsKey(givingId)) {
            givings.put(givingId, ItemGiveRecord.resolve(givingId));
            player.save();
        }

        this.sendGivingRecords();
    }

    /**
     * Completes an exact hand-in during quest event processing. Validate the active authored
     * objective before accepting payment, including objectives without an activation exec.
     */
    public synchronized boolean tryCompleteExactItemGiving(
            int givingId, BooleanSupplier submitItems) {
        var pending =
                getActiveMainQuests().stream()
                        .flatMap(main -> main.getActiveQuests().stream())
                        .filter(QuestManager::isQuestVisible)
                        .filter(quest -> hasPendingExactGiving(quest, givingId))
                        .toList();
        if (pending.isEmpty() || !submitItems.getAsBoolean()) return false;

        // Record progress before another request can charge for this objective.
        triggerEvent(QuestContent.QUEST_CONTENT_FINISH_ITEM_GIVING, "", givingId, 0);
        pending.stream()
                .filter(quest -> quest.getState() == QuestState.QUEST_STATE_UNFINISHED)
                .forEach(GameQuest::save);
        var givings = player.getPlayerProgress().getItemGivings();
        if (givings != null && givings.containsKey(givingId)) {
            removeGivingItemAction(givingId);
        }
        triggerEvent(QuestCond.QUEST_COND_ITEM_GIVING_FINISHED, "", givingId, 0);
        return true;
    }

    private static boolean hasPendingExactGiving(GameQuest quest, int givingId) {
        var data = quest.getQuestData();
        if (data == null || data.getFinishCond() == null) return false;
        var conditions = data.getFinishCond();
        var progress = quest.getFinishProgressList();
        if (progress == null || progress.length != conditions.size()) return false;
        for (int i = 0; i < conditions.size(); i++) {
            var condition = conditions.get(i);
            if (condition == null
                    || condition.getType() != QuestContent.QUEST_CONTENT_FINISH_ITEM_GIVING
                    || progress[i] != 0) continue;
            var params = condition.getParam();
            if (params != null && params.length >= 2 && params[0] == givingId && params[1] == 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Marks a giving action as completed.
     *
     * @param givingId The giving action ID.
     */
    public void markCompleted(int givingId) {
        var progress = this.player.getPlayerProgress();
        var givings = progress.getItemGivings();

        // Check if the action is already present.
        if (!givings.containsKey(givingId)) {
            throw new IllegalStateException("Giving action " + givingId + " is not active.");
        }

        // Mark the action as finished.
        givings.get(givingId).setFinished(true);
        // Save the givings.
        player.save();

        this.sendGivingRecords();
    }

    /**
     * Attempts to remove the giving action.
     *
     * @param givingId The giving action ID.
     */
    public void removeGivingItemAction(int givingId) {
        var progress = this.player.getPlayerProgress();
        var givings = progress.getItemGivings();

        // Check if the action is already present.
        if (!givings.containsKey(givingId)) {
            throw new IllegalStateException("Giving action " + givingId + " is not active.");
        }

        // Remove the action.
        givings.remove(givingId);
        // Save the givings.
        player.save();

        this.sendGivingRecords();
    }

    /**
     * @return Serialized giving records to be used in a packet.
     */
    public Collection<GivingRecord> getGivingRecords() {
        return this.getPlayer().getPlayerProgress().getItemGivings().values().stream()
                .map(ItemGiveRecord::toProto)
                .toList();
    }

    /**
     * Attempts to start the bargain.
     *
     * @param bargainId The bargain ID.
     */
    public void startBargain(int bargainId) {
        var progress = this.player.getPlayerProgress();
        var bargains = progress.getBargains();

        // Check if the bargain is already present.
        if (bargains.containsKey(bargainId)) {
            throw new IllegalStateException("Bargain " + bargainId + " is already active.");
        }

        // Add the action.
        var bargain = BargainRecord.resolve(bargainId);
        bargains.put(bargainId, bargain);
        // Save the bargains.
        this.player.save();

        // Send the player the start packet.
        this.player.sendPacket(new PacketBargainStartNotify(bargain));
    }

    /**
     * Attempts to stop the bargain.
     *
     * @param bargainId The bargain ID.
     */
    public void stopBargain(int bargainId) {
        var progress = this.player.getPlayerProgress();
        var bargains = progress.getBargains();

        // Check if the bargain is already present.
        if (!bargains.containsKey(bargainId)) {
            throw new IllegalStateException("Bargain " + bargainId + " is not active.");
        }

        // Remove the action.
        bargains.remove(bargainId);
        // Save the bargains.
        this.player.save();

        // Send the player the stop packet.
        this.player.sendPacket(new PacketBargainTerminateNotify(bargainId));
    }

    /** Sends the giving records to the player. */
    public void sendGivingRecords() {
        // Send the record to the player.
        this.player.sendPacket(new PacketGivingRecordNotify(this.getGivingRecords()));
    }

    /** The prologue, where the Archon Quest chain begins. */
    private static final int FIRST_MAIN_QUEST = 351;

    /**
     * Hands a player created just now the quests that have no prerequisite, and the prologue.
     * Nothing else starts either: with triggerAllOnLogin off, a new account otherwise arrives with
     * an empty quest log. Called once, before the first onLogin.
     */
    public void onPlayerBorn() {
        if (this.isQuestingEnabled()) {
            this.enableQuests();
            this.startMainQuestIfUnlinked(FIRST_MAIN_QUEST);
        }
    }

    /**
     * Whether a main quest's opening sub quest waits only on "quest 0 is finished".
     *
     * <p>The 7.1 resources carry that where the real prerequisite between main quests was lost:
     * inside a main quest every sub quest waits on the one before it, but the first waits on quest
     * 0, which no player can finish. Such a main quest has to be started by hand, from the quest
     * that suggests it next.
     */
    static boolean opensUnlinked(int mainQuestId) {
        var mainQuestData = GameData.getMainQuestDataMap().get(mainQuestId);
        if (mainQuestData == null || mainQuestData.getSubQuests() == null) return false;

        var first =
                Arrays.stream(mainQuestData.getSubQuests())
                        .min(Comparator.comparingInt(MainQuestData.SubQuestData::getOrder))
                        .map(sub -> GameData.getQuestDataMap().get(sub.getSubId()))
                        .orElse(null);
        if (first == null || first.getAcceptCond() == null || first.getAcceptCond().size() != 1) {
            return false;
        }

        var cond = first.getAcceptCond().get(0);
        return cond.getType() == QuestCond.QUEST_COND_STATE_EQUAL
                && cond.getParam() != null
                && cond.getParam().length >= 2
                && cond.getParam()[0] == 0
                && cond.getParam()[1] == QuestState.QUEST_STATE_FINISHED.getValue();
    }

    static boolean canResumeUnlinkedParent(GameMainQuest existing) {
        if (existing == null) return true;
        if (existing.isFinished()
                || existing.getState() == ParentQuestState.PARENT_QUEST_STATE_FINISHED) {
            return false;
        }

        return existing.getChildQuests().values().stream()
                .allMatch(q -> q.getState() == QuestState.QUEST_STATE_UNSTARTED);
    }

    boolean canStartMainQuestIfUnlinked(int mainQuestId) {
        return opensUnlinked(mainQuestId)
                && canResumeUnlinkedParent(this.getMainQuestById(mainQuestId));
    }

    /** Starts a main quest whose opening can never be met on its own, unless it already began. */
    public void startMainQuestIfUnlinked(int mainQuestId) {
        if (!canStartMainQuestIfUnlinked(mainQuestId)) return;

        Grasscutter.getLogger()
                .debug("Starting main quest {} for uid {}", mainQuestId, player.getUid());
        this.startMainQuest(mainQuestId);
    }

    void resumeMainQuestHandoffs() {
        this.getMainQuests().values().stream()
                .filter(q ->
                        q.isFinished()
                                || q.getState() == ParentQuestState.PARENT_QUEST_STATE_FINISHED)
                .toList()
                .forEach(q -> {
                    try {
                        q.tryStartFollowingQuests();
                    } catch (RuntimeException e) {
                        Grasscutter.getLogger()
                                .error(
                                        "Could not resume main quest handoff: uid={} main={}",
                                        player.getUid(),
                                        q.getParentQuestId(),
                                        e);
                    }
                });
    }

    /**
     * Called once the player's activity manager exists, after {@link #onLogin}: the next chapter's
     * entry after Liyue Act IV is gated on an activity having ended, and checking it earlier hit a
     * null activity manager.
     */
    public void onActivitiesReady() {
        if (isQuestingActive())
            eventExecutor.submit(() -> LiyueActFourEntrySupport.resumeNextChapter(this));
    }

    public void onLogin() {
        this.retryPendingCompletionRewards();
        if (this.isQuestingEnabled()) {
            // The sweep is what fills a fresh quest log at login; see questing.triggerAllOnLogin.
            if (GAME_OPTIONS.questing.triggerAllOnLogin) {
                this.enableQuests();
            }
            this.sendGivingRecords();
        }

        List<GameMainQuest> activeQuests = getActiveMainQuests();
        List<GameQuest> activeSubs = new ArrayList<>(activeQuests.size());
        for (GameMainQuest quest : activeQuests) {
            try {
                List<Position> rewindPos = quest.resumeOnLogin(); // <pos, rotation>
                var activeQuest = quest.getActiveQuests();
                if (rewindPos != null) {
                    getPlayer().getPosition().set(rewindPos.get(0));
                    getPlayer().getRotation().set(rewindPos.get(1));
                }
                if (activeQuest != null && rewindPos != null) {
                    // activeSubs.add(activeQuest);
                    // player.sendPacket(new PacketQuestProgressUpdateNotify(activeQuest));
                }
                quest.checkProgress();
            } catch (RuntimeException e) {
                Grasscutter.getLogger()
                        .error(
                                "Failed to resume main quest {} on login for uid {}",
                                quest.getParentQuestId(),
                                this.player.getUid(),
                                e);
            }
        }

        if (isQuestingActive()) {
            this.resumeMainQuestHandoffs();
            eventExecutor.submit(() -> LiyueDainsleifEntrySupport.resumeOnLogin(this));
            eventExecutor.submit(() -> MondstadtStoryQuestSupport.resumeOnLogin(this));
            // The next chapter after Liyue Act IV waits for onActivitiesReady.
        }

        if (this.player.getActivityManager() != null)
            this.player.getActivityManager().triggerActivityConditions();
    }

    public void onTick() {
        var world = this.getPlayer().getWorld();
        if (world == null) return;

        this.checkTimeVars(world.getTotalGameTimeMinutes());
        checkGameTimeWindow(world.getTotalGameTimeHours());
        long now = System.currentTimeMillis();
        var scene = this.getPlayer().getScene();
        if (scene != null && now >= nextRangeCheckTime) {
            nextRangeCheckTime = now + 1000;
            this.queueEvent(QuestContent.QUEST_CONTENT_LEAVE_SCENE_RANGE, scene.getId());
        }
    }

    void checkGameTimeWindow(long currentHour) {
        // Authored game-time conditions compare the total day and the hour of day.
        if (currentHour == lastGameTimeWindowHour) return;
        lastGameTimeWindowHour = currentHour;
        queueEvent(QuestContent.QUEST_CONTENT_GAME_TIME_TICK);
    }

    public void retryPendingCompletionRewards() {
        for (var quest : this.getMainQuests().values()) quest.tryGrantCompletionReward();
    }

    /** Scene.getPrevScene() is a dungeon return destination, not this player's origin. */
    public void onSceneReady(int sceneId) {
        if (sceneId <= 0) return;
        int previous = lastReadySceneId;
        lastReadySceneId = sceneId;
        if (previous == 0) {
            int windriseTalk = WindriseTalkRecovery.completedTalk(getMainQuestById(311));
            if (windriseTalk > 0)
                this.queueEvent(QuestContent.QUEST_CONTENT_COMPLETE_TALK, windriseTalk);
        } else if (previous != sceneId) {
            this.queueEvent(QuestContent.QUEST_CONTENT_LEAVE_SCENE, previous);
        }
    }

    void checkTimeVars(long currentMinute) {
        long previousMinute = lastTimeVarCheck;
        if (currentMinute == previousMinute) return;
        lastTimeVarCheck = currentMinute;
        boolean checkDays =
                previousMinute < 0
                        || ConversionUtils.gameTimeToDays(currentMinute)
                                != ConversionUtils.gameTimeToDays(previousMinute);

        var timers = player.getActiveQuestTimers();
        List<Integer> hourChecks = new ArrayList<>();
        List<Integer> dayChecks = List.of();
        synchronized (timers) {
            if (checkDays) dayChecks = List.copyOf(timers);
            for (int mainQuestId : timers) {
                var quest = getMainQuestById(mainQuestId);
                if (quest != null && quest.crossedTimeVarHour(previousMinute, currentMinute)) {
                    hourChecks.add(mainQuestId);
                }
            }
        }
        for (int mainQuestId : hourChecks) {
            this.queueEvent(QuestCond.QUEST_COND_TIME_VAR_GT_EQ, mainQuestId);
            this.queueEvent(QuestContent.QUEST_CONTENT_TIME_VAR_GT_EQ, mainQuestId);
        }
        for (int mainQuestId : dayChecks) {
            this.queueEvent(QuestCond.QUEST_COND_TIME_VAR_PASS_DAY, mainQuestId);
            this.queueEvent(QuestContent.QUEST_CONTENT_TIME_VAR_PASS_DAY, mainQuestId);
        }
    }

    private List<GameMainQuest> addMultMainQuests(Set<Integer> mainQuestIds) {
        List<GameMainQuest> newQuests = new ArrayList<>();
        for (Integer id : mainQuestIds) {
            getMainQuests().put(id.intValue(), new GameMainQuest(this.player, id));
            getMainQuestById(id).save();
            newQuests.add(getMainQuestById(id));
        }
        return newQuests;
    }

    public void enableQuests() {
        GameData.getBeginCondQuestMap()
                .keySet()
                .forEach(x -> {
                    if (x.contains("QUEST_COND_STATE_NOT_EQUAL"))
                        this.triggerEvent(
                                QuestCond.QUEST_COND_STATE_NOT_EQUAL,
                                null,
                                Integer.parseInt(x.substring(26)));
                    if (x.contains("QUEST_COND_STATE_EQUAL"))
                        this.triggerEvent(
                                QuestCond.QUEST_COND_STATE_EQUAL,
                                null,
                                Integer.parseInt(x.substring(22)));
                });
        this.triggerEvent(QuestCond.QUEST_COND_NONE, null, 0);
        this.triggerEvent(QuestCond.QUEST_COND_PLAYER_LEVEL_EQUAL_GREATER, null, player.getLevel());
    }

    static List<QuestData> questsAtOrBelowAdventureRank(int rank) {
        var candidates = new LinkedHashSet<QuestData>();
        var level = PlayerProperty.PROP_PLAYER_LEVEL;
        for (int threshold = level.getMin();
                threshold <= Math.min(rank, level.getMax());
                threshold++) {
            var quests =
                    GameData.getQuestDataByConditions(
                            QuestCond.QUEST_COND_PLAYER_LEVEL_EQUAL_GREATER, threshold, null);
            if (quests != null) candidates.addAll(quests);
        }
        return List.copyOf(candidates);
    }

    /**
     * Returns the default value of a global variable.
     *
     * @param variable The variable ID.
     * @return The default value.
     */
    public int getGlobalVarDefault(int variable) {
        var questGlobalVarData = GameData.getQuestGlobalVarDataMap().get(variable);
        return questGlobalVarData != null ? questGlobalVarData.getDefaultValue() : 0;
    }

    /*
     * Looking through mainQuests 72201-72208 and 72174, we can infer that a questGlobalVar's default value is 0
     */
    public Integer getQuestGlobalVarValue(Integer variable) {
        return getPlayer()
                .getQuestGlobalVariables()
                .computeIfAbsent(variable, k -> this.getGlobalVarDefault(variable));
    }

    public void setQuestGlobalVarValue(int variable, int setVal) {
        var prevVal = this.getPlayer().getQuestGlobalVariables().put(variable, setVal);
        if (prevVal == null) {
            prevVal = this.getGlobalVarDefault(variable);
        }
        var newVal = this.getQuestGlobalVarValue(variable);

        Grasscutter.getLogger()
                .debug("Changed questGlobalVar {} value from {} to {}", variable, prevVal, newVal);
        this.triggerQuestGlobalVarAction(variable, setVal);
    }

    public void incQuestGlobalVarValue(int variable, int inc) {
        var prevVal = getQuestGlobalVarValue(variable);
        var newVal =
                getPlayer().getQuestGlobalVariables().compute(variable, (k, v) -> prevVal + inc);

        Grasscutter.getLogger()
                .debug(
                        "Incremented questGlobalVar {} value from {} to {}",
                        variable,
                        prevVal,
                        newVal);
        this.triggerQuestGlobalVarAction(variable, newVal);
    }

    // In MainQuest 998, dec is passed as a positive integer
    public void decQuestGlobalVarValue(int variable, int dec) {
        var prevVal = getQuestGlobalVarValue(variable);
        this.getPlayer().getQuestGlobalVariables().put(variable, prevVal - dec);
        var newVal = getQuestGlobalVarValue(variable);

        Grasscutter.getLogger()
                .debug(
                        "Decremented questGlobalVar {} value from {} to {}",
                        variable,
                        prevVal,
                        newVal);
        this.triggerQuestGlobalVarAction(variable, newVal);
    }

    public void triggerQuestGlobalVarAction(int variable, int value) {
        this.queueEvent(QuestContent.QUEST_CONTENT_QUEST_GLOBAL_VAR_EQUAL, variable);
        this.queueEvent(QuestContent.QUEST_CONTENT_QUEST_GLOBAL_VAR_NOT_EQUAL, variable);
        this.queueEvent(QuestContent.QUEST_CONTENT_QUEST_GLOBAL_VAR_GREATER, variable);
        this.queueEvent(QuestContent.QUEST_CONTENT_QUEST_GLOBAL_VAR_LESS, variable);
        this.queueEvent(QuestCond.QUEST_COND_QUEST_GLOBAL_VAR_EQUAL, variable, value);
        this.queueEvent(QuestCond.QUEST_COND_QUEST_GLOBAL_VAR_GREATER, variable, value);
        this.queueEvent(QuestCond.QUEST_COND_QUEST_GLOBAL_VAR_LESS, variable, value);
        this.getPlayer().sendPacket(new PacketQuestGlobalVarNotify(getPlayer()));
    }

    public GameMainQuest getMainQuestById(int mainQuestId) {
        return getMainQuests().get(mainQuestId);
    }

    public GameMainQuest getMainQuestByTalkId(int talkId) {
        var mainQuestId = GameData.getQuestTalkMap().getOrDefault(talkId, 0);
        return getMainQuestById(mainQuestId);
    }

    public GameQuest getQuestById(int questId) {
        var questConfig = GameData.getQuestDataMap().get(questId);
        if (questConfig == null) {
            return null;
        }

        var mainQuest = getMainQuests().get(questConfig.getMainId());
        if (mainQuest == null) {
            return null;
        }

        return mainQuest.getChildQuests().get(questId);
    }

    public void forEachQuest(Consumer<GameQuest> callback) {
        for (var mainQuest : getMainQuests().values()) {
            for (var quest : mainQuest.getChildQuests().values()) {
                callback.accept(quest);
            }
        }
    }

    public void forEachMainQuest(Consumer<GameMainQuest> callback) {
        for (var mainQuest : getMainQuests().values()) {
            callback.accept(mainQuest);
        }
    }

    // TODO
    public void forEachActiveQuest(Consumer<GameQuest> callback) {
        for (var mainQuest : getMainQuests().values()) {
            for (var quest : mainQuest.getChildQuests().values()) {
                if (quest.getState() != QuestState.QUEST_STATE_FINISHED) {
                    callback.accept(quest);
                }
            }
        }
    }

    public GameMainQuest addMainQuest(QuestData questConfig) {
        return addMainQuest(questConfig, false);
    }

    private GameMainQuest addMainQuest(QuestData questConfig, boolean byCommand) {
        var mainQuest = new GameMainQuest(getPlayer(), questConfig.getMainId());
        mainQuest.setAddedByCommand(byCommand);
        this.getMainQuests().put(mainQuest.getParentQuestId(), mainQuest);
        if (byCommand) mainQuest.save();
        this.getPlayer().sendPacket(new PacketFinishedParentQuestUpdateNotify(mainQuest));

        return mainQuest;
    }

    public GameQuest addQuest(int questId) {
        var questConfig = GameData.getQuestDataMap().get(questId);
        if (questConfig == null) {
            return null;
        }

        return this.addQuest(questConfig);
    }

    public GameQuest addQuest(@Nonnull QuestData questConfig) {
        return this.addQuest(questConfig, false);
    }

    /** Adds a quest; {@code byCommand} keeps its quest line visible while questing is off. */
    public GameQuest addQuestByCommand(int questId) {
        var questConfig = GameData.getQuestDataMap().get(questId);
        return questConfig == null ? null : this.addQuest(questConfig, true);
    }

    private GameQuest addQuest(@Nonnull QuestData questConfig, boolean byCommand) {
        // Main quest
        var mainQuest = this.getMainQuestById(questConfig.getMainId());

        // Create main quest if it doesnt exist
        if (mainQuest == null) {
            var parentData = GameData.getMainQuestDataMap().get(questConfig.getMainId());
            if (parentData == null
                    || parentData.getSubQuests() == null
                    || Arrays.stream(parentData.getSubQuests())
                            .noneMatch(child -> child.getSubId() == questConfig.getSubId())) {
                Grasscutter.getLogger()
                        .warn("Missing parent quest data for subquest {}", questConfig.getSubId());
                return null;
            }
            mainQuest = addMainQuest(questConfig, byCommand);
        } else if (byCommand && !mainQuest.isAddedByCommand()) {
            mainQuest.setAddedByCommand(true);
            mainQuest.save();
            this.getPlayer().sendPacket(new PacketFinishedParentQuestUpdateNotify(mainQuest));
        }

        // Sub quest
        var quest = mainQuest.getChildQuestById(questConfig.getSubId());
        if (quest == null) return null;
        // Forcefully start
        quest.start();

        return quest;
    }

    public void startMainQuest(int mainQuestId) {
        var mainQuestData = GameData.getMainQuestDataMap().get(mainQuestId);

        if (mainQuestData == null) {
            return;
        }

        Arrays.stream(mainQuestData.getSubQuests())
                .min(Comparator.comparingInt(MainQuestData.SubQuestData::getOrder))
                .map(MainQuestData.SubQuestData::getSubId)
                .ifPresent(this::addQuest);
        // TODO find a better way then hardcoding to detect needed required quests
        // if (mainQuestId == 355){
        //     startMainQuest(361);
        //     startMainQuest(418);
        //     startMainQuest(423);
        //     startMainQuest(20509);
        // }
    }

    public void queueEvent(QuestCond condType, int... params) {
        queueEvent(condType, "", params);
    }

    public void queueEvent(QuestContent condType, int... params) {
        queueEvent(condType, "", params);
    }

    public void queueEvent(QuestContent condType, String paramStr, int... params) {
        eventExecutor.submit(() -> {
            try {
                triggerEvent(condType, paramStr, params);
            } catch (RuntimeException e) {
                Grasscutter.getLogger()
                        .error(
                                "Quest content event {} failed for uid {}",
                                condType,
                                this.player == null ? 0 : this.player.getUid(),
                                e);
            }
        });
    }

    public void queueEvent(QuestCond condType, String paramStr, int... params) {
        eventExecutor.submit(() -> {
            try {
                triggerEvent(condType, paramStr, params);
            } catch (RuntimeException e) {
                Grasscutter.getLogger()
                        .error(
                                "Quest condition event {} failed for uid {}",
                                condType,
                                this.player == null ? 0 : this.player.getUid(),
                                e);
            }
        });
    }

    public void triggerEvent(QuestCond condType, String paramStr, int... params) {
        Grasscutter.getLogger().trace("Trigger Event {}, {}, {}", condType, paramStr, params);
        MondstadtStoryQuestSupport.onConditionEvent(this, condType, params);
        LiyueActFourEntrySupport.onConditionEvent(this, condType, params);
        var potentialQuests =
                condType == QuestCond.QUEST_COND_PLAYER_LEVEL_EQUAL_GREATER
                        ? questsAtOrBelowAdventureRank(player.getLevel())
                        : GameData.getQuestDataByConditions(condType, params[0], paramStr);
        if (potentialQuests == null || potentialQuests.isEmpty()) {
            return;
        }

        var questSystem = getPlayer().getServer().getQuestSystem();
        var owner = getPlayer();

        potentialQuests.forEach(questData -> {
            if (this.wasSubQuestStarted(questData)) {
                return;
            }
            val acceptCond = questData.getAcceptCond();
            acceptProgressLists.putIfAbsent(questData.getId(), new int[acceptCond.size()]);
            for (int i = 0; i < acceptCond.size(); i++) {
                val condition = acceptCond.get(i);
                // Quest-state conditions are live gates. An earlier NOT_EQUAL
                // may become false before the other prerequisite finishes.
                boolean liveQuestState =
                        condition.getType() == QuestCond.QUEST_COND_STATE_EQUAL
                                || condition.getType() == QuestCond.QUEST_COND_STATE_NOT_EQUAL;
                if (condition.getType() == condType || liveQuestState) {
                    boolean result =
                            questSystem.triggerCondition(
                                    owner, questData, condition, paramStr, params);
                    int[] progress = acceptProgressLists.get(questData.getId());
                    if (liveQuestState) {
                        QuestProgress.recordCurrent(progress, i, result);
                    } else {
                        QuestProgress.recordMatch(progress, i, result);
                    }
                }
            }

            boolean shouldAccept =
                    LogicType.calculate(
                            questData.getAcceptCondComb(),
                            acceptProgressLists.get(questData.getId()));
            if (this.loggedQuests.contains(questData.getId())) {
                Grasscutter.getLogger()
                        .debug(
                                ">>> Quest {} will be {} as a result of event trigger {} ({}, {}).",
                                questData.getId(),
                                shouldAccept ? "accepted" : "not accepted",
                                condType.name(),
                                paramStr,
                                Arrays.stream(params)
                                        .mapToObj(String::valueOf)
                                        .collect(Collectors.joining(", ")));
                for (var i = 0; i < acceptCond.size(); i++) {
                    var condition = acceptCond.get(i);
                    Grasscutter.getLogger()
                            .debug(
                                    "^ Condition {} has params {} with result {}.",
                                    condition.getType().name(),
                                    Arrays.stream(condition.getParam())
                                            .filter(value -> value > 0)
                                            .mapToObj(String::valueOf)
                                            .collect(Collectors.joining(", ")),
                                    acceptProgressLists.get(questData.getId())[i] == 1
                                            ? "success"
                                            : "failure");
                }
            }

            if (shouldAccept) {
                GameQuest quest = owner.getQuestManager().addQuest(questData);
                Grasscutter.getLogger().debug("Added quest {}", questData.getSubId());
            }
        });
        LiyueDainsleifEntrySupport.onConditionEvent(this, condType, params);
    }

    public boolean wasSubQuestStarted(QuestData questData) {
        var quest = getQuestById(questData.getId());
        if (quest == null) return false;

        return quest.state != QuestState.QUEST_STATE_UNSTARTED;
    }

    public void triggerEvent(QuestContent condType, String paramStr, int... params) {
        Grasscutter.getLogger().trace("Trigger Event {}, {}, {}", condType, paramStr, params);
        if (isQuestingActive()) {
            LiyueRescuePlotRecovery.recordCompletionReport(this, condType, paramStr, params);
        }

        if (isQuestingActive()
                && condType == QuestContent.QUEST_CONTENT_ITEM_LESS_THAN
                && params.length > 0
                && params[0] == 100496) {
            LiyueBargainSupport.checkPurse(getPlayer());
        }

        List<GameMainQuest> checkMainQuests =
                this.getMainQuests().values().stream()
                        .filter(i -> i.getState() != ParentQuestState.PARENT_QUEST_STATE_FINISHED)
                        .toList();
        for (GameMainQuest mainQuest : checkMainQuests) {
            mainQuest.tryFailSubQuests(condType, paramStr, params);
            mainQuest.tryFinishSubQuests(condType, paramStr, params);
        }
    }

    /** Recheck conditions whose source is still available when a quest starts or resumes. */
    public void checkQuestAlreadyFulfilled(GameQuest quest) {
        var conditions =
                java.util.stream.Stream.concat(
                                quest.getQuestData().getFinishCond().stream(),
                                quest.getQuestData().getFailCond().stream())
                        .toList();
        conditions.stream()
                .map(QuestData.QuestContentCondition::getType)
                .filter(Objects::nonNull)
                .filter(QuestManager::recheckWithoutEventParams)
                .distinct()
                .forEach(type -> queueEvent(type));
        if (isQuestingActive()) LiyueRescuePlotRecovery.replayReportedCompletion(quest);
        // Keep replay checks on the quest event queue, after any queued begin actions.
        eventExecutor.submit(() -> conditions.forEach(this::recheckWithEventParams));
    }

    private static boolean recheckWithoutEventParams(QuestContent type) {
        return switch (type) {
            case QUEST_CONTENT_QUEST_STATE_EQUAL,
                    QUEST_CONTENT_QUEST_STATE_NOT_EQUAL,
                    QUEST_CONTENT_GAME_TIME_TICK,
                    QUEST_CONTENT_UNLOCK_ANY_TRANS_POINT ->
                    true;
            default -> emu.grasscutter.game.quest.content.ContentCurrentState.checkOnStart(type);
        };
    }

    private void recheckWithEventParams(QuestData.QuestContentCondition condition) {
        var type = condition.getType();
        if (type == null) return;
        int[] params = condition.getParam();
        switch (type) {
            case QUEST_CONTENT_ADD_QUEST_PROGRESS -> {
                int progressId = replayableProgressId(player, condition);
                if (progressId > 0) triggerEvent(type, "", progressId);
            }
            case QUEST_CONTENT_OBTAIN_ITEM, QUEST_CONTENT_ITEM_LESS_THAN -> {
                if (params != null && params.length > 0) triggerEvent(type, "", params[0]);
            }
            case QUEST_CONTENT_UNLOCK_TRANS_POINT, QUEST_CONTENT_UNLOCK_AREA -> {
                if (params == null || params.length < 2) return;
                var unlocked =
                        type == QuestContent.QUEST_CONTENT_UNLOCK_TRANS_POINT
                                ? player.getUnlockedScenePoints()
                                : player.getUnlockedSceneAreas();
                var entries = unlocked.get(params[0]);
                if (entries != null && entries.contains(params[1]))
                    triggerEvent(type, "", params[0], params[1]);
            }
            case QUEST_CONTENT_PLAYER_LEVEL_UP -> triggerEvent(type, "", player.getLevel());
        }
    }

    static int replayableProgressId(Player owner, QuestData.QuestContentCondition condition) {
        int[] params = condition.getParam();
        if (params == null || params.length == 0 || params[0] <= 0) return 0;
        int id = params[0];
        int count = owner.getPlayerProgress().getCurrentProgress(String.valueOf(id));
        return count >= Math.max(1, condition.getCount()) ? id : 0;
    }

    /**
     * Recover weather that belongs to a still-active quest when an account rejoins. Return true
     * when setWeather already sent the scene's initial weather packet.
     */
    public boolean restoreActiveQuestWeather(int sceneId) {
        if (sceneId <= 0 || player.getWeatherId() != 0) return false;
        var active =
                getActiveMainQuests().stream()
                        .flatMap(main -> main.getActiveQuests().stream())
                        .map(GameQuest::getQuestData)
                        .filter(Objects::nonNull)
                        .toList();
        int areaId =
                QuestWeatherRestore.selectArea(active, sceneId, GameData.getWeatherDataMap()::get);
        if (areaId <= 0) return false;
        player.setWeather(areaId);
        return true;
    }

    public List<QuestGroupSuite> getSceneGroupSuite(int sceneId) {
        return getMainQuests().values().stream()
                .filter(i -> i.getState() != ParentQuestState.PARENT_QUEST_STATE_FINISHED)
                .map(GameMainQuest::getQuestGroupSuites)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(i -> i.getScene() == sceneId)
                .toList();
    }

    public void loadFromDatabase() {
        List<GameMainQuest> quests = DatabaseHelper.getAllQuests(getPlayer());

        for (GameMainQuest mainQuest : quests) {
            mainQuest.setOwner(this.getPlayer());
            mainQuest.restoreChildQuests();
            this.getMainQuests().put(mainQuest.getParentQuestId(), mainQuest);
        }
        rebuildActiveQuestTimers();
    }

    void rebuildActiveQuestTimers() {
        var timers = player.getActiveQuestTimers();
        synchronized (timers) {
            timers.clear();
            this.getMainQuests().values().stream()
                    .filter(GameMainQuest::checkActiveTimers)
                    .map(GameMainQuest::getParentQuestId)
                    .forEach(timers::add);
        }
    }

    public List<GameMainQuest> getActiveMainQuests() {
        return getMainQuests().values().stream().filter(p -> !p.isFinished()).toList();
    }

    /**
     * Fetches dungeon IDs for quests which have a dungeon.
     *
     * @param point The associated scene point of the dungeon.
     * @return A list of dungeon IDs, or an empty list if none are found.
     */
    public List<Integer> questsForDungeon(ScenePointEntry point) {
        var pointId = point.getPointData().getId();
        // Get the active quests.
        return this.getActiveMainQuests().stream()
                // Get the sub-quests of the main quest.
                .map(GameMainQuest::getChildQuests)
                // Get the values of the sub-quests map.
                .map(Map::values)
                .map(quests ->
                        quests.stream()
                                // Get the dungeon IDs of each quest.
                                .map(GameQuest::getDungeonIds)
                                .map(ids ->
                                        ids.stream()
                                                // Find entry points which match this dungeon.
                                                .filter(id -> id.rightInt() == pointId)
                                                .toList())
                                .map(ids ->
                                        ids.stream()
                                                // Of the remaining dungeons, find the ID of the
                                                // quest dungeon.
                                                .map(IntIntImmutablePair::leftInt)
                                                .toList())
                                .flatMap(Collection::stream)
                                .toList())
                .flatMap(Collection::stream)
                .toList();
    }
}
