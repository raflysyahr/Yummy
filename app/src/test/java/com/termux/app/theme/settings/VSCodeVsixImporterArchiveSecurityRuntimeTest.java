package com.termux.app.theme.settings;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Runtime validation for VSIX archive boundaries, selected extraction, and failure cleanup. */
public class VSCodeVsixImporterArchiveSecurityRuntimeTest {

    @Test
    public void inspectsValidVsixAndExtractsOnlyDeclaredThemeResources() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-valid-").toFile();
        VSCodeVsixImporter.Preview preview = new VSCodeVsixImporter().inspect(
            new ByteArrayInputStream(validVsix()), cache);
        try {
            assertNotNull(preview);
            assertEquals("Example Theme Extension", preview.getDisplayName());
            assertEquals(1, preview.getThemes().size());
            File extension = new File(preview.getStagingRoot(), "extension");
            assertTrue(new File(extension, "package.json").isFile());
            assertTrue(new File(extension, "themes/dark.json").isFile());
            assertFalse("Unreferenced archive entries must not be extracted",
                new File(extension, "unselected/payload.txt").exists());
        } finally {
            deleteTree(preview.getStagingRoot());
            deleteTree(cache);
        }
    }

    @Test
    public void rejectsArchivePathTraversalAndCleansStagingDirectory() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-slip-").toFile();
        try {
            byte[] archive = zip(
                entry("extension/package.json", bytes(packageJson("themes/dark.json"))),
                entry("extension/themes/dark.json", bytes(themeJson())),
                entry("extension/../../escape.txt", bytes("outside"))
            );
            expectRejected(archive, cache);
            assertEmpty(cache);
            assertFalse(new File(cache.getParentFile(), "escape.txt").exists());
        } finally {
            deleteTree(cache);
        }
    }

    @Test
    public void rejectsTraversalInDeclaredThemeContributionPath() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-theme-path-").toFile();
        try {
            byte[] archive = zip(
                entry("extension/package.json", bytes(packageJson("../../outside.json"))),
                entry("extension/outside.json", bytes(themeJson()))
            );
            expectRejected(archive, cache);
            assertEmpty(cache);
        } finally {
            deleteTree(cache);
        }
    }

    @Test
    public void rejectsMalformedUtf8ThemeJsonAndCleansStagingDirectory() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-utf8-").toFile();
        try {
            byte[] invalidUtf8 = new byte[] {(byte) 0xC3, (byte) 0x28};
            byte[] archive = zip(
                entry("extension/package.json", bytes(packageJson("themes/dark.json"))),
                entry("extension/themes/dark.json", invalidUtf8)
            );
            expectRejected(archive, cache);
            assertEmpty(cache);
        } finally {
            deleteTree(cache);
        }
    }

    @Test
    public void rejectsMissingDeclaredThemeResourceAndCleansStagingDirectory() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-missing-").toFile();
        try {
            byte[] archive = zip(
                entry("extension/package.json", bytes(packageJson("themes/missing.json")))
            );
            expectRejected(archive, cache);
            assertEmpty(cache);
        } finally {
            deleteTree(cache);
        }
    }

    private static void deleteTree(File root) throws Exception {
        if (root == null || !root.exists()) return;
        try (java.util.stream.Stream<java.nio.file.Path> paths = Files.walk(root.toPath())) {
            java.nio.file.Path[] ordered = paths
                .sorted(java.util.Comparator.reverseOrder())
                .toArray(java.nio.file.Path[]::new);
            for (java.nio.file.Path path : ordered) Files.deleteIfExists(path);
        }
    }

    private static void expectRejected(byte[] archive, File cache) throws Exception {
        try {
            new VSCodeVsixImporter().inspect(new ByteArrayInputStream(archive), cache);
            fail("Expected unsafe or invalid VSIX to be rejected");
        } catch (ThemeImportException expected) {
            assertNotNull(expected.getMessage());
            assertFalse(expected.getMessage().trim().isEmpty());
        }
    }

    private static void assertEmpty(File directory) {
        File[] children = directory.listFiles();
        assertTrue("Failed inspection must remove its temporary staging directory",
            children == null || children.length == 0);
    }

    private static byte[] validVsix() throws Exception {
        return zip(
            entry("extension/package.json", bytes(packageJson("themes/dark.json"))),
            entry("extension/themes/dark.json", bytes(themeJson())),
            entry("extension/unselected/payload.txt", bytes("must not be extracted")),
            entry("outside/README.txt", bytes("outside extension root"))
        );
    }

    private static String packageJson(String themePath) {
        return "{\"name\":\"example-theme\",\"publisher\":\"yummy-tests\","
            + "\"displayName\":\"Example Theme Extension\",\"version\":\"1.0.0\","
            + "\"license\":\"MIT\",\"contributes\":{\"themes\":[{"
            + "\"label\":\"Example Dark\",\"uiTheme\":\"vs-dark\",\"path\":\""
            + themePath + "\"}]}}";
    }

    private static String themeJson() {
        return "{\"name\":\"Example Dark\",\"type\":\"dark\","
            + "\"colors\":{\"editor.background\":\"#101010\"},"
            + "\"tokenColors\":[{\"scope\":\"comment\","
            + "\"settings\":{\"foreground\":\"#808080\"}}]}";
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static ZipPart entry(String name, byte[] content) {
        return new ZipPart(name, content);
    }

    private static byte[] zip(ZipPart... entries) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream archive = new ZipOutputStream(output)) {
            for (ZipPart item : entries) {
                archive.putNextEntry(new ZipEntry(item.name));
                archive.write(item.content);
                archive.closeEntry();
            }
        }
        return output.toByteArray();
    }

    private static final class ZipPart {
        final String name;
        final byte[] content;

        ZipPart(String name, byte[] content) {
            this.name = name;
            this.content = content;
        }
    }
}
