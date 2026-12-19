package emu.grasscutter.game.activity.leylinechallenge;

import emu.grasscutter.game.player.Player;

/**
 * LeyLineChallenge entry flow.
 *
 * <p>Delegates to {@link StygianNativeEntry} so both the native activity-page {@code EnterReq}
 * (CmdId 20391) and any worktop fallback share the same validated 7.2 entry pipeline.
 */
public final class LeyLineChallengeEnterFlow {

    private LeyLineChallengeEnterFlow() {}

    /**
     * Enter the challenge.
     *
     * @param player the entering player
     * @param difficulty 1-based difficulty tier chosen on the activity page
     * @param fromWorktop {@code true} when invoked from the worktop fallback
     */
    public static void enter(Player player, int difficulty, boolean fromWorktop) {
        if (player == null) return;
        int tier = difficulty > 0 ? difficulty : 1;
        StygianNativeEntry.enter(player, tier);
    }
}
