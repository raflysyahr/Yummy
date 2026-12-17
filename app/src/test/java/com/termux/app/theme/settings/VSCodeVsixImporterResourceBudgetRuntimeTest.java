package com.termux.app.theme.settings;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Runtime validation for VSIX compressed, expanded, JSON, file, and entry-count budgets. */
public class VSCodeVsixImporterResourceBudgetRuntimeTest {

    private static final int MAX_JSON_BYTES = 2 * 1024 * 1024;
    private static final int MAX_FILE_BYTES = 4 * 1024 * 1024;

    @Test
    public void rejectsCompressedArchiveLargerThanSixteenMiBAndCleansStaging() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-compressed-limit-").toFile();
        try {
            expectRejected(new OversizedInputStream(16L * 1024L * 1024L + 1L), cache);
            assertEmpty(cache);
        } finally {
            deleteTree(cache);
        }
    }

    @Test
    public void rejectsManifestLargerThanTwoMiBAndCleansStaging() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-manifest-limit-").toFile();
        try {
            byte[] oversizedManifest = bytes(packageJson(
                java.util.Collections.singletonList("themes/dark.json"),
                repeat('x', MAX_JSON_BYTES)));
            expectRejected(new ByteArrayInputStream(zip(
                entry("extension/package.json", oversizedManifest))), cache);
            assertEmpty(cache);
        } finally {
            deleteTree(cache);
        }
    }

    @Test
    public void rejectsThemeDocumentLargerThanTwoMiBAndCleansStaging() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-theme-json-limit-").toFile();
        try {
            byte[] oversizedTheme = bytes(themeJson() + repeat(' ', MAX_JSON_BYTES));
            expectRejected(new ByteArrayInputStream(zip(
                entry("extension/package.json", bytes(packageJson(
                    java.util.Collections.singletonList("themes/dark.json"), ""))),
                entry("extension/themes/dark.json", oversizedTheme))), cache);
            assertEmpty(cache);
        } finally {
            deleteTree(cache);
        }
    }

    @Test
    public void rejectsSelectedLicenseLargerThanFourMiBAndCleansStaging() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-file-limit-").toFile();
        try {
            byte[] oversizedLicense = bytes(repeat('L', MAX_FILE_BYTES + 1));
            expectRejected(new ByteArrayInputStream(zip(
                entry("extension/package.json", bytes(packageJson(
                    java.util.Collections.singletonList("themes/dark.json"), ""))),
                entry("extension/themes/dark.json", bytes(themeJson())),
                entry("extension/LICENSE", oversizedLicense))), cache);
            assertEmpty(cache);
        } finally {
            deleteTree(cache);
        }
    }

    @Test
    public void rejectsExpandedSelectedResourcesLargerThanThirtyTwoMiB() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-expanded-limit-").toFile();
        try {
            java.util.List<String> paths = new java.util.ArrayList<>();
            for (int i = 0; i < 17; i++) paths.add("themes/theme-" + i + ".json");

            // One shared fixture array keeps test memory bounded while ZIP repeats the same
            // valid, sub-2-MiB JSON document across enough required entries to exceed 32 MiB.
            byte[] largeTheme = bytes(themeJson() + repeat(' ', 1_950_000));
            ZipPart[] entries = new ZipPart[paths.size() + 1];
            entries[0] = entry("extension/package.json", bytes(packageJson(paths, "")));
            for (int i = 0; i < paths.size(); i++) {
                entries[i + 1] = entry("extension/" + paths.get(i), largeTheme);
            }

            expectRejected(new ByteArrayInputStream(zip(entries)), cache);
            assertEmpty(cache);
        } finally {
            deleteTree(cache);
        }
    }

    @Test
    public void rejectsArchiveWithMoreThanTwentyThousandEntriesAndCleansStaging() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-entry-count-").toFile();
        try {
            ZipPart[] entries = new ZipPart[20_001];
            entries[0] = entry("extension/package.json", bytes(packageJson(
                java.util.Collections.singletonList("themes/dark.json"), "")));
            for (int i = 1; i < entries.length; i++) {
                entries[i] = entry(String.format(java.util.Locale.ROOT,
                    "unselected/entry-%05d.bin", i), new byte[0]);
            }

            expectRejected(new ByteArrayInputStream(zip(entries)), cache);
            assertEmpty(cache);
        } finally {
            deleteTree(cache);
        }
    }

    @Test
    public void rejectsMoreThanSixtyFourColorThemeContributions() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-theme-count-").toFile();
        try {
            java.util.List<String> paths = new java.util.ArrayList<>();
            for (int i = 0; i < 65; i++) paths.add("themes/theme-" + i + ".json");
            expectRejected(new ByteArrayInputStream(zip(
                entry("extension/package.json", bytes(packageJson(paths, ""))))), cache);
            assertEmpty(cache);
        } finally {
            deleteTree(cache);
        }
    }

    private static String packageJson(java.util.List<String> themePaths, String padding) {
        StringBuilder json = new StringBuilder();
        json.append("{\"name\":\"example-theme\",\"publisher\":\"yummy-tests\",")
            .append("\"displayName\":\"Resource Budget Fixture\",\"version\":\"1.0.0\",")
            .append("\"license\":\"MIT\",\"contributes\":{\"themes\":[");
        for (int i = 0; i < themePaths.size(); i++) {
            if (i > 0) json.append(',');
            json.append("{\"label\":\"Theme ").append(i)
                .append("\",\"uiTheme\":\"vs-dark\",\"path\":\"")
                .append(themePaths.get(i)).append("\"}");
        }
        json.append("]},\"padding\":\"").append(padding).append("\"}");
        return json.toString();
    }

    private static String themeJson() {
        return "{\"name\":\"Example Dark\",\"type\":\"dark\","
            + "\"colors\":{\"editor.background\":\"#101010\"}}";
    }

    private static String repeat(char value, int count) {
        char[] chars = new char[count];
        Arrays.fill(chars, value);
        return new String(chars);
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

    private static void expectRejected(InputStream source, File cache) throws Exception {
        try {
            new VSCodeVsixImporter().inspect(source, cache);
            fail("Expected oversized or over-budget VSIX to be rejected");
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

    private static void deleteTree(File root) throws Exception {
        if (root == null || !root.exists()) return;
        try (java.util.stream.Stream<java.nio.file.Path> paths = Files.walk(root.toPath())) {
            java.nio.file.Path[] ordered = paths
                .sorted(java.util.Comparator.reverseOrder())
                .toArray(java.nio.file.Path[]::new);
            for (java.nio.file.Path path : ordered) Files.deleteIfExists(path);
        }
    }

    private static final class ZipPart {
        final String name;
        final byte[] content;

        ZipPart(String name, byte[] content) {
            this.name = name;
            this.content = content;
        }
    }

    private static final class OversizedInputStream extends InputStream {
        private long remaining;

        OversizedInputStream(long size) {
            remaining = size;
        }

        @Override
        public int read() {
            if (remaining <= 0L) return -1;
            remaining--;
            return 0;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) {
            if (remaining <= 0L) return -1;
            int count = (int) Math.min((long) length, remaining);
            Arrays.fill(buffer, offset, offset + count, (byte) 0);
            remaining -= count;
            return count;
        }
    }
}
