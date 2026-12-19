package emu.grasscutter.data.excels.leyline;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.*;
import lombok.Getter;

@ResourceType(name = "LeyLineLevelExcelConfigData.json")
@Getter
public class LeyLineLevelData extends GameResource {
    private int id;

    @SerializedName(value = "difficulty", alternate = "AOGHKCFKBBC")
    private int difficulty;

    @Override
    public int getId() {
        return this.id;
    }
}
