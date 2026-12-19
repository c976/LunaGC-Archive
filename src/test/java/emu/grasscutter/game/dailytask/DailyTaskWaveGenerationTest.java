package emu.grasscutter.game.dailytask;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class DailyTaskWaveGenerationTest {
    @Test
    void delayedRecoveryCannotUseANewBoardThatRerolledTheSameTask() throws Exception {
        var gson = new Gson();
        var manager =
                gson.fromJson(
                        """
                        {"generationSerial":6,"dailyTasks":[
                          {"taskId":10102,"finishProgress":8,"progress":4}]}
                        """,
                        DailyTaskManager.class);
        var original = manager.getDailyTask(10102);
        assertTrue(manager.isCurrentWaveRecoveryTask(original, 6));
        var newTask = gson.fromJson("{taskId:10102,finishProgress:8,progress:4}", DailyTask.class);
        manager.getDailyTasks().set(0, newTask);
        var generation = DailyTaskManager.class.getDeclaredField("generationSerial");
        generation.setAccessible(true);
        generation.setInt(manager, 7);

        assertFalse(manager.isCurrentWaveRecoveryTask(original, 6));
        assertFalse(manager.isCurrentWaveRecoveryTask(newTask, 6));
        assertTrue(manager.isCurrentWaveRecoveryTask(newTask, 7));
        newTask.finish();
        assertFalse(manager.isCurrentWaveRecoveryTask(newTask, 7));
    }
}
