package emu.grasscutter.game.activity.leylinechallenge;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class StygianRoundsTest {
    @Test
    void requiresThreeDistinctBossDefeatsAndSupportsArbitraryRoundOrder() {
        var rounds = new StygianRounds();
        assertEquals(StygianRounds.Phase.PREPARE, rounds.phase());
        assertEquals(1, rounds.round());
        assertFalse(rounds.start(0));

        // 7.2 official flow supports arbitrary unfinished round order (2 -> 3 -> 1).
        assertTrue(rounds.selectRound(2));
        assertEquals(2, rounds.round());
        assertTrue(rounds.start(202));
        assertFalse(rounds.start(203));
        assertFalse(rounds.defeated(999));
        assertTrue(rounds.defeated(202));
        assertTrue(rounds.isRoundCleared(2));
        assertFalse(rounds.selectRound(2));

        assertTrue(rounds.selectRound(3));
        assertTrue(rounds.start(303));
        assertTrue(rounds.abortBattle()); // Terminate / Retry preserves cleared rounds.
        assertEquals(StygianRounds.Phase.PREPARE, rounds.phase());
        assertEquals(3, rounds.round());
        assertEquals(1, rounds.cleared());

        assertTrue(rounds.start(304));
        assertTrue(rounds.defeated(304));
        assertEquals(1, rounds.round()); // Advances to remaining unfinished round 1.
        assertEquals(StygianRounds.Phase.PREPARE, rounds.phase());

        assertTrue(rounds.start(101));
        assertTrue(rounds.defeated(101));
        assertEquals(StygianRounds.Phase.COMPLETE, rounds.phase());
        assertEquals(3, rounds.cleared());
        assertFalse(rounds.start(104));

        var cancelled = new StygianRounds();
        assertTrue(cancelled.start(201));
        cancelled.exit();
        assertFalse(cancelled.defeated(201));
        assertFalse(cancelled.start(202));
        assertEquals(StygianRounds.Phase.EXITED, cancelled.phase());
    }
}
