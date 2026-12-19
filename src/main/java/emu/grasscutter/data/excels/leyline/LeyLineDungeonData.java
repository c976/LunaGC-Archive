package emu.grasscutter.data.excels.leyline;

import emu.grasscutter.data.*;
import lombok.Getter;

@ResourceType(name = "LeyLineDungeonExcelConfigData.json")
@Getter
public class LeyLineDungeonData extends GameResource {
    private int id;
    private int dungeonId;

    @Override
    public int getId() {
        return this.id;
    }
}
