package emu.grasscutter.data.excels.achievement;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AchievementStageGroupingTest {
    @Test
    void gappedStagesFollowTheirAuthoredIdAndLeaveAdjacentAchievementsAlone() {
        var first = stage(10, 0);
        var unrelated = stage(16, 0);
        var second = stage(17, 10);
        var last = stage(31, 17);

        AchievementData.linkStages(List.of(last, unrelated, second, first));

        assertEquals(Set.of(10, 17, 31), first.getGroupAchievementIdList());
        assertEquals(Set.of(10, 17, 31), second.getGroupAchievementIdList());
        assertEquals(Set.of(10, 17, 31), last.getGroupAchievementIdList());
        assertTrue(unrelated.getGroupAchievementIdList().isEmpty());
        assertFalse(first.isParent());
        assertFalse(second.isParent());
        assertTrue(last.isParent());
        assertTrue(unrelated.isParent());
    }

    private static AchievementData stage(int id, int previousId) {
        return new Gson()
                .fromJson(
                        """
                        {"id":%d,"preStageAchievementId":%d}
                        """
                                .formatted(id, previousId),
                        AchievementData.class);
    }
}
