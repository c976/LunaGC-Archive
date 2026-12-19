package emu.grasscutter.game.quest.content;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_FINISH_ANY_FOOD_COOK;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestValueContent;
import java.util.Arrays;

@QuestValueContent(QUEST_CONTENT_FINISH_ANY_FOOD_COOK)
public final class ContentFinishAnyFoodCook extends BaseContent {
    @Override
    public boolean execute(
            GameQuest quest,
            QuestData.QuestContentCondition condition,
            String paramStr,
            int... params) {
        var expected = condition.getParam();
        if (expected == null
                || expected.length < 2
                || params.length < 3
                || params[2] <= 0
                || expected[0] != params[0]
                || expected[1] != params[1]) {
            return false;
        }
        var itemIds = condition.getParamStr();
        return itemIds == null
                || itemIds.isBlank()
                || Arrays.stream(ContentCurrentState.parseIds(itemIds))
                        .anyMatch(id -> id == params[2]);
    }
}
