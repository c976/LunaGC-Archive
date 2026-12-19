package emu.grasscutter.scripts;

import emu.grasscutter.config.Configuration;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import lombok.Getter;

/** A Lua time axis uses scene ticks, with markers measured from the start of each cycle. */
final class SceneTimeAxis {
    private final SceneScriptManager handle;
    @Getter private final int groupId;
    @Getter private final String identifier;
    private final long[] markerTicks;
    private final boolean loop;
    private int taskId;
    private int nextMarker;
    private long elapsedTicks;

    SceneTimeAxis(
            SceneScriptManager handle,
            int groupId,
            String identifier,
            int[] offsets,
            boolean loop) {
        this.handle = handle;
        this.groupId = groupId;
        this.identifier = identifier;
        this.loop = loop;
        this.markerTicks = new long[offsets.length];
        int tickDuration = Math.max(1, Configuration.GAME_INFO.tickRateMs);
        for (int i = 0; i < offsets.length; i++) {
            markerTicks[i] = (offsets[i] * 1000L + tickDuration - 1) / tickDuration;
        }
    }

    void start(Runnable onTick) {
        taskId = handle.getScene().getScheduler().scheduleRepeatingTask(onTick, 1);
    }

    void stop() {
        handle.getScene().getScheduler().cancelTask(taskId);
    }

    /** Advances one tick and tells the manager when a one-shot axis has finished. */
    boolean tick() {
        elapsedTicks++;
        while (nextMarker < markerTicks.length && markerTicks[nextMarker] <= elapsedTicks) {
            handle.callEvent(
                    new ScriptArgs(groupId, EventType.EVENT_TIME_AXIS_PASS, ++nextMarker)
                            .setEventSource(identifier));
        }
        if (nextMarker < markerTicks.length) return false;
        if (!loop) return true;

        nextMarker = 0;
        elapsedTicks = 0;
        return false;
    }
}
