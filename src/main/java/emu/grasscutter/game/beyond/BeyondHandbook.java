package emu.grasscutter.game.beyond;

import com.google.gson.JsonParser;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.net.proto.BCNIPKAJKICOuterClass.BCNIPKAJKIC;
import emu.grasscutter.net.proto.JBGKGJKJJLMOuterClass.JBGKGJKJJLM;
import emu.grasscutter.net.proto.KPALKCLKHKNOuterClass.KPALKCLKHKN;
import emu.grasscutter.utils.FileUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.TreeMap;

/** Initial local handbook state. Level scoring, watcher updates and rewards are not implemented. */
public final class BeyondHandbook {
    private BeyondHandbook() {}

    private static final class InitialState {
        static final JBGKGJKJJLM DATA = load();

        private static JBGKGJKJJLM load() {
            try {
                var watchers = new HashSet<Integer>();
                try (var reader =
                        Files.newBufferedReader(
                                FileUtils.getExcelPath(
                                        "BeyondHandbookWatcherExcelConfigData.json"))) {
                    for (var element : JsonParser.parseReader(reader).getAsJsonArray()) {
                        watchers.add(element.getAsJsonObject().get("id").getAsInt());
                    }
                }
                var tasks = new TreeMap<Integer, BCNIPKAJKIC>();
                try (var reader =
                        Files.newBufferedReader(
                                FileUtils.getExcelPath("BeyondHandbookExcelConfigData.json"))) {
                    for (var element : JsonParser.parseReader(reader).getAsJsonArray()) {
                        var row = element.getAsJsonObject();
                        if (row.has("isDisuse") && row.get("isDisuse").getAsBoolean()) continue;
                        int id = row.get("KGEHGPFLIBH").getAsInt();
                        var task = BCNIPKAJKIC.newBuilder().setFNJNNGLACCH(id);
                        for (var watcher : row.getAsJsonArray("watcherIdList")) {
                            int watcherId = watcher.getAsInt();
                            if (!watchers.contains(watcherId))
                                throw new IllegalStateException(
                                        "Missing Beyond handbook watcher " + watcherId);
                            task.addWatcherInfoList(
                                    KPALKCLKHKN.newBuilder().setWatcherId(watcherId));
                        }
                        tasks.put(id, task.build());
                    }
                }
                return JBGKGJKJJLM.newBuilder().addAllMOACOEINDFA(tasks.values()).build();
            } catch (IOException | RuntimeException error) {
                Grasscutter.getLogger().warn("Cannot load Beyond handbook tasks", error);
                return JBGKGJKJJLM.getDefaultInstance();
            }
        }
    }

    public static JBGKGJKJJLM initialState() {
        return InitialState.DATA;
    }
}
