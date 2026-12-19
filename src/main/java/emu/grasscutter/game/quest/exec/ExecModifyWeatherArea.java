package emu.grasscutter.game.quest.exec;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.world.WeatherData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.props.ClimateType;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestValueExec;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.handlers.QuestExecHandler;
import java.util.ArrayList;
import java.util.List;

/**
 * Enables or clears quest-driven weather areas from WeatherExcelConfigData (#253).
 *
 * <p>Supports both single entries ({@code ["7043", "1"]}) and semicolon-delimited batches
 * ({@code ["9016;9001;9002", "0;1;1"]}). All pairs are validated before applying any change.
 */
@QuestValueExec(QuestExec.QUEST_EXEC_MODIFY_WEATHER_AREA)
public final class ExecModifyWeatherArea extends QuestExecHandler {
    record Entry(int areaId, boolean enabled, WeatherData data) {}

    static List<Entry> parseEntries(String areaSpec, String stateSpec) {
        if (areaSpec == null || stateSpec == null || areaSpec.isBlank() || stateSpec.isBlank()) {
            return null;
        }
        String[] areaTokens = areaSpec.split(";");
        String[] stateTokens = stateSpec.split(";");
        if (areaTokens.length != stateTokens.length) return null;

        var entries = new ArrayList<Entry>(areaTokens.length);
        for (int i = 0; i < areaTokens.length; i++) {
            final int areaId;
            final int activation;
            try {
                areaId = Integer.parseInt(areaTokens[i].trim());
                activation = Integer.parseInt(stateTokens[i].trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
            if (activation != 0 && activation != 1) return null;
            var data = GameData.getWeatherDataMap().get(areaId);
            if (data == null) return null;
            entries.add(new Entry(areaId, activation == 1, data));
        }
        return entries;
    }

    @Override
    public boolean execute(GameQuest quest, QuestData.QuestExecParam condition, String... args) {
        if (args.length < 2) {
            Grasscutter.getLogger()
                    .warn(
                            "[quest-weather] main={} sub={} expected weather area(s) and 0/1 state(s)",
                            quest.getMainQuestId(),
                            quest.getSubQuestId());
            return false;
        }

        var entries = parseEntries(args[0], args[1]);
        if (entries == null || entries.isEmpty()) {
            Grasscutter.getLogger()
                    .warn(
                            "[quest-weather] invalid MODIFY_WEATHER_AREA params for sub={}: {}",
                            quest.getSubQuestId(),
                            java.util.Arrays.toString(args));
            return false;
        }

        var player = quest.getOwner();
        int current = player.getWeatherId();
        int next = current;
        boolean appliedAny = false;

        // Clear entries first so batch transitions (e.g. "9016;9001", "0;1") leave the activated
        // area in place regardless of token order.
        for (var entry : entries) {
            if (!entry.enabled()) {
                if (next == entry.areaId()) {
                    next = 0;
                }
                appliedAny = true;
            }
        }
        for (var entry : entries) {
            if (entry.enabled() && entry.data().getSceneID() == player.getSceneId()) {
                next = entry.areaId();
                appliedAny = true;
            }
        }

        if (!appliedAny) return false;
        if (next == current) return true;

        if (next == 0) {
            player.setWeather(0, ClimateType.CLIMATE_SUNNY);
        } else {
            player.setWeather(next);
        }
        return true;
    }
}
