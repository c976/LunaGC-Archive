package emu.grasscutter.utils;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class FileUtilsScriptsPathTest {
    @Test
    void prefersExactConfiguredScriptsDirectory(@TempDir Path tempDir) throws Exception {
        Path exact = Files.createDirectories(tempDir.resolve("Scripts/Scene"));
        Files.createDirectories(tempDir.resolve("scripts/Scene"));

        assertEquals(
                exact.getParent(), FileUtils.resolveScriptsPath(tempDir, "resources:Scripts/"));
    }

    @Test
    void fallsBackToCaseInsensitiveDirectoryContainingScene(@TempDir Path tempDir)
            throws Exception {
        Path lower = Files.createDirectories(tempDir.resolve("scripts/Scene"));

        assertEquals(
                lower.getParent(), FileUtils.resolveScriptsPath(tempDir, "resources:Scripts/"));
    }

    @Test
    void ignoresLowercaseHelperDirectoryWithoutSceneSubdirectory(@TempDir Path tempDir)
            throws Exception {
        Files.createDirectories(tempDir.resolve("scripts"));

        assertEquals(
                tempDir.resolve("Scripts/"),
                FileUtils.resolveScriptsPath(tempDir, "resources:Scripts/"));
    }
}
