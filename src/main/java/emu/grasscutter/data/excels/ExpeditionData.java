package emu.grasscutter.data.excels;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import java.util.List;
import lombok.Getter;

@ResourceType(name = "ExpeditionDataExcelConfigData.json", optional = true)
public class ExpeditionData extends GameResource {
    @Getter(onMethod_ = @Override)
    @SerializedName(value = "ID", alternate = "id")
    private int id;

    private List<TimedReward> timeRewardVec;

    public int rewardDropId(int hours) {
        if (timeRewardVec == null) return 0;
        for (var reward : timeRewardVec) {
            if (reward.hours == hours) return reward.dropId;
        }
        return 0;
    }

    private static class TimedReward {
        @SerializedName("htime")
        private int hours;

        @SerializedName("reward_drop_id")
        private int dropId;
    }
}
