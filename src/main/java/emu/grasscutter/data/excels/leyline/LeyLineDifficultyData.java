package emu.grasscutter.data.excels.leyline;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.*;
import lombok.Getter;

@ResourceType(name = "LeyLineDifficultyExcelConfigData.json")
@Getter
public class LeyLineDifficultyData extends GameResource {
    private int id;

    @SerializedName(value = "requiredClearedDifficulty", alternate = "BIHODGKAKBP")
    private int requiredClearedDifficulty;

    @Override
    public int getId() {
        return this.id;
    }
}
