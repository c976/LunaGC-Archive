package emu.grasscutter.game.activity.leylinechallenge;

/**
 * Tracks Stygian Onslaught three-round progression.
 *
 * <p>Supports selecting any unfinished round (1..3, e.g. 2→3→1) as in official 7.2, plus
 * aborting/retrying an active round without corrupting cleared round progress.
 */
public final class StygianRounds {
    public enum Phase {
        PREPARE,
        BATTLE,
        COMPLETE,
        EXITED
    }

    private volatile Phase phase = Phase.PREPARE;
    private final boolean[] clearedRounds = new boolean[3];
    private volatile int cleared;
    private volatile int activeRound = 1;
    private volatile int boss;

    public Phase phase() {
        return phase;
    }

    public int cleared() {
        return cleared;
    }

    public int round() {
        return activeRound;
    }

    public int boss() {
        return boss;
    }

    public synchronized boolean isRoundCleared(int round) {
        return round >= 1 && round <= 3 && clearedRounds[round - 1];
    }

    public synchronized boolean selectRound(int round) {
        if (phase != Phase.PREPARE || round < 1 || round > 3 || clearedRounds[round - 1]) {
            return false;
        }
        activeRound = round;
        return true;
    }

    public synchronized boolean start(int entityId) {
        if (phase != Phase.PREPARE || entityId <= 0 || clearedRounds[activeRound - 1]) {
            return false;
        }
        boss = entityId;
        phase = Phase.BATTLE;
        return true;
    }

    public synchronized boolean defeated(int entityId) {
        if (phase != Phase.BATTLE || entityId != boss) return false;
        boss = 0;
        if (!clearedRounds[activeRound - 1]) {
            clearedRounds[activeRound - 1] = true;
            cleared++;
        }
        if (cleared == 3) {
            phase = Phase.COMPLETE;
        } else {
            phase = Phase.PREPARE;
            activeRound = nextUnfinishedRound();
        }
        return true;
    }

    /** Aborts the active battle and returns to PREPARE on the same round (for Terminate / Retry). */
    public synchronized boolean abortBattle() {
        if (phase != Phase.BATTLE) return false;
        boss = 0;
        phase = Phase.PREPARE;
        return true;
    }

    public synchronized void exit() {
        phase = Phase.EXITED;
        boss = 0;
    }

    private int nextUnfinishedRound() {
        for (int i = 0; i < 3; i++) {
            if (!clearedRounds[i]) return i + 1;
        }
        return 3;
    }
}
