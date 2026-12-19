package emu.grasscutter.game.quest.content;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_OBTAIN_MATERIAL_WITH_SUBTYPE;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestValueContent;

@QuestValueContent(QUEST_CONTENT_OBTAIN_MATERIAL_WITH_SUBTYPE)
public final class ContentObtainMaterialWithSubtype extends BaseContent {
    @Override
    public boolean execute(
            GameQuest quest,
            QuestData.QuestContentCondition condition,
            String paramStr,
            int... params) {
        int[] expected = condition.getParam();
        if (expected == null || expected.length == 0 || expected[0] <= 0 || params.length == 0) {
            return false;
        }
        var item = GameData.getItemDataMap().get(params[0]);
        return item != null
                && item.getItemType() == ItemType.ITEM_MATERIAL
                && item.getMaterialType() != null
                && item.getMaterialType().getValue() == expected[0];
    }
}
