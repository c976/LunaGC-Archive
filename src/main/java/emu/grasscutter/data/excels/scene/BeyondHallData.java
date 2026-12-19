package emu.grasscutter.data.excels.scene;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import lombok.Getter;

/** Hall definitions from the 7.2 resources; private halls are not public entry destinations. */
@ResourceType(name = "BeyondHallExcelConfigData.json", optional = true)
@Getter
public final class BeyondHallData extends GameResource {
    @SerializedName(
            value = "id",
            alternate = {"OANKFNDIFGE"})
    @Getter(onMethod_ = @Override)
    private int id;

    private int mainSceneId;

    @SerializedName(
            value = "hallType",
            alternate = {"DFIKEPIFLPG"})
    private String hallType;

    public boolean isPublic() {
        return "BEYOND_HALL_PUBLIC".equals(hallType);
    }
}
