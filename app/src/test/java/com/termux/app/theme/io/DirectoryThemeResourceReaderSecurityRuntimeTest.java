package com.termux.app.theme.io;

import org.junit.Test;
import org.junit.Assume;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/** Runtime validation for package-root containment and bounded external theme reads. */
public class DirectoryThemeResourceReaderSecurityRuntimeTest {

    @Test
    public void readsNestedUnicodeAndSpacePathsAsUtf8() throws Exception {
        Path root = Files.createTempDirectory("yummy-theme-reader-");
        try {
            Path resource = root.resolve("themes/深色 themes/テーマ.json");
            Files.createDirectories(resource.getParent());
            String expected = "{\"name\":\"Tema Malam\",\"label\":\"café\"}";
            Files.write(resource, expected.getBytes(StandardCharsets.UTF_8));

            DirectoryThemeResourceReader reader = new DirectoryThemeResourceReader(root.toFile());
            assertEquals(expected, reader.readUtf8("themes/深色 themes/テーマ.json"));
        } finally {
            deleteTree(root);
        }
    }

    @Test
    public void rejectsTraversalBeforeReadingOutsidePackage() throws Exception {
        Path root = Files.createTempDirectory("yummy-theme-reader-");
        try {
            Path outside = Files.createTempFile("yummy-theme-reader-outside-", ".json");
            Files.write(outside, "outside".getBytes(StandardCharsets.UTF_8));
            DirectoryThemeResourceReader reader = new DirectoryThemeResourceReader(root.toFile());
            try {
                reader.readUtf8("../yummy-theme-reader-outside.json");
                fail("Directory reader must reject parent traversal");
            } catch (IllegalArgumentException expected) {
                // Rejected by shared package-relative path validation.
            } finally {
                Files.deleteIfExists(outside);
            }
        } finally {
            deleteTree(root);
        }
    }

    @Test
    public void rejectsSymbolicLinkThatEscapesPackageRoot() throws Exception {
        Path root = Files.createTempDirectory("yummy-theme-reader-");
        Path outside = Files.createTempFile("yummy-theme-reader-outside-", ".json");
        try {
            Files.write(outside, "outside".getBytes(StandardCharsets.UTF_8));
            Path link = root.resolve("linked-theme.json");
            try {
                Files.createSymbolicLink(link, outside);
            } catch (UnsupportedOperationException | IOException | SecurityException unavailable) {
                Assume.assumeNoException("Symbolic links are unavailable in this test environment", unavailable);
            }

            DirectoryThemeResourceReader reader = new DirectoryThemeResourceReader(root.toFile());
            try {
                reader.readUtf8("linked-theme.json");
                fail("Directory reader must reject a symlink outside the package root");
            } catch (IOException expected) {
                // Canonical target is outside the package root.
            }
        } finally {
            deleteTree(root);
            Files.deleteIfExists(outside);
        }
    }

    @Test
    public void rejectsMissingResource() throws Exception {
        Path root = Files.createTempDirectory("yummy-theme-reader-");
        try {
            DirectoryThemeResourceReader reader = new DirectoryThemeResourceReader(root.toFile());
            try {
                reader.readUtf8("themes/missing.json");
                fail("Missing resource must be rejected");
            } catch (IOException expected) {
                // Expected.
            }
        } finally {
            deleteTree(root);
        }
    }

    @Test
    public void rejectsResourceLargerThanTwoMiB() throws Exception {
        Path root = Files.createTempDirectory("yummy-theme-reader-");
        try {
            Path resource = root.resolve("oversized.json");
            byte[] oversized = new byte[(2 * 1024 * 1024) + 1];
            Files.write(resource, oversized);

            DirectoryThemeResourceReader reader = new DirectoryThemeResourceReader(root.toFile());
            try {
                reader.readUtf8("oversized.json");
                fail("Resource larger than 2 MiB must be rejected");
            } catch (IOException expected) {
                // Expected.
            }
        } finally {
            deleteTree(root);
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (root == null || !Files.exists(root)) return;
        try (java.util.stream.Stream<Path> paths = Files.walk(root)) {
            Path[] ordered = paths.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new);
            for (Path path : ordered) Files.deleteIfExists(path);
        }
    }
}
