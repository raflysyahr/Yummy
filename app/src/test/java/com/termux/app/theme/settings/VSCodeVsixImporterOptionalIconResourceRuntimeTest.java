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

/** Runtime validation for optional VSIX File Icon Theme resources. */
public class VSCodeVsixImporterOptionalIconResourceRuntimeTest {

    @Test
    public void extractsValidOptionalIconThemeAndItsImageAsset() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-icon-valid-").toFile();
        VSCodeVsixImporter.Preview preview = inspect(validIconThemeVsix(
            bytes("{\"iconDefinitions\":{\"file\":{\"iconPath\":\"icons/file.svg\"}},\"file\":\"file\"}"),
            bytes("<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>")), cache);
        try {
            assertEquals(1, preview.getThemes().size());
            assertEquals(1, preview.getIconThemes().size());
            File extension = new File(preview.getStagingRoot(), "extension");
            assertTrue(new File(extension, "file-icons.json").isFile());
            assertTrue(new File(extension, "icons/file.svg").isFile());
            assertTrue(preview.getIconThemes().get(0).getWarnings().isEmpty());
        } finally {
            new VSCodeVsixImporter().cleanup(preview);
            deleteTree(cache);
        }
    }

    @Test
    public void skipsOversizedOptionalIconAssetWithoutRejectingColorTheme() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-icon-oversized-").toFile();
        byte[] oversized = new byte[4 * 1024 * 1024 + 1];
        byte[] iconJson = bytes(
            "{\"iconDefinitions\":{\"file\":{\"iconPath\":\"icons/large.svg\"}},\"file\":\"file\"}");
        VSCodeVsixImporter.Preview preview = inspect(
            validIconThemeVsix(iconJson, oversized), cache);
        try {
            assertEquals("Valid Color Theme must survive an oversized optional asset",
                1, preview.getThemes().size());
            assertEquals(1, preview.getIconThemes().size());
            File extension = new File(preview.getStagingRoot(), "extension");
            assertFalse(new File(extension, "icons/large.svg").exists());
            assertTrue("Unavailable optional asset should be reported",
                !preview.getIconThemes().get(0).getWarnings().isEmpty());
        } finally {
            new VSCodeVsixImporter().cleanup(preview);
            deleteTree(cache);
        }
    }

    @Test
    public void skipsMissingOptionalIconAssetWithoutRejectingColorTheme() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-icon-missing-").toFile();
        byte[] iconJson = bytes(
            "{\"iconDefinitions\":{\"file\":{\"iconPath\":\"icons/missing.svg\"}},\"file\":\"file\"}");
        VSCodeVsixImporter.Preview preview = inspect(
            validIconThemeVsix(iconJson, null), cache);
        try {
            assertEquals(1, preview.getThemes().size());
            assertEquals(1, preview.getIconThemes().size());
            assertTrue("Missing optional asset should produce a warning",
                !preview.getIconThemes().get(0).getWarnings().isEmpty());
        } finally {
            new VSCodeVsixImporter().cleanup(preview);
            deleteTree(cache);
        }
    }

    @Test
    public void skipsMalformedOptionalIconThemeWithoutRejectingColorTheme() throws Exception {
        File cache = Files.createTempDirectory("yummy-vsix-icon-malformed-").toFile();
        byte[] malformed = bytes("{ invalid icon theme json");
        VSCodeVsixImporter.Preview preview = inspect(
            validIconThemeVsix(malformed, null), cache);
        try {
            assertEquals("Malformed optional icon contribution must not block Color Theme",
                1, preview.getThemes().size());
            assertTrue(preview.getIconThemes().isEmpty());
            assertTrue("Skipped optional contribution should be reported",
                !preview.getIconThemeWarnings().isEmpty());
        } finally {
            new VSCodeVsixImporter().cleanup(preview);
            deleteTree(cache);
        }
    }

    private static VSCodeVsixImporter.Preview inspect(byte[] archive, File cache)
        throws Exception {
        VSCodeVsixImporter.Preview preview = new VSCodeVsixImporter().inspect(
            new ByteArrayInputStream(archive), cache);
        assertNotNull(preview);
        return preview;
    }

    private static byte[] validIconThemeVsix(byte[] iconJson, byte[] iconAsset)
        throws Exception {
        String manifest = "{\"name\":\"example-theme\",\"publisher\":\"yummy-tests\","
            + "\"displayName\":\"Example Theme Extension\",\"version\":\"1.0.0\","
            + "\"contributes\":{\"themes\":[{\"label\":\"Example Dark\","
            + "\"uiTheme\":\"vs-dark\",\"path\":\"themes/dark.json\"}],"
            + "\"iconThemes\":[{\"id\":\"example-icons\",\"label\":\"Example Icons\","
            + "\"path\":\"file-icons.json\"}]}}";
        if (iconAsset == null) {
            return zip(
                entry("extension/package.json", bytes(manifest)),
                entry("extension/themes/dark.json", bytes(themeJson())),
                entry("extension/file-icons.json", iconJson)
            );
        }
        return zip(
            entry("extension/package.json", bytes(manifest)),
            entry("extension/themes/dark.json", bytes(themeJson())),
            entry("extension/file-icons.json", iconJson),
            entry(iconAsset.length > 4 * 1024 * 1024
                ? "extension/icons/large.svg" : "extension/icons/file.svg", iconAsset)
        );
    }

    private static String themeJson() {
        return "{\"name\":\"Example Dark\",\"type\":\"dark\","
            + "\"colors\":{\"editor.background\":\"#101010\"}}";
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
}
