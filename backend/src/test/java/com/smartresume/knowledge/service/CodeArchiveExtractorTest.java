package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.smartresume.common.exception.AppException;
import com.smartresume.knowledge.config.KnowledgeProperties;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CodeArchiveExtractorTest {

    @TempDir
    Path tempDir;

    private KnowledgeProperties properties;
    private KnowledgeStorage storage;
    private CodeArchiveExtractor extractor;

    @BeforeEach
    void setUp() {
        properties = new KnowledgeProperties();
        properties.setRootDir(tempDir.resolve("knowledge").toString());
        properties.setMaxIndexableFileBytes(1024);
        storage = new KnowledgeStorage(properties);
        extractor = new CodeArchiveExtractor(properties, storage);
    }

    @Test
    void extractsAllowListedTextAndSkipsIgnoredOrSensitiveFiles() throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("repo/README.md", "hello".getBytes(StandardCharsets.UTF_8));
        entries.put("repo/src/Main.java", "class Main {}".getBytes(StandardCharsets.UTF_8));
        entries.put("repo/node_modules/pkg/index.js", "evil()".getBytes(StandardCharsets.UTF_8));
        entries.put("repo/.env", "SECRET=1".getBytes(StandardCharsets.UTF_8));
        entries.put("repo/cert.key", "private".getBytes(StandardCharsets.UTF_8));
        entries.put("repo/image.png", new byte[] {1, 2, 3});
        Path zip = writeZip("valid.zip", entries);

        Path repoRoot = tempDir.resolve("workspace/repo");
        CodeArchiveExtractor.ExtractionResult result = extractor.extract(zip, repoRoot);

        assertThat(result.extractedFiles()).isEqualTo(2);
        assertThat(result.skippedFiles()).isGreaterThanOrEqualTo(4);
        assertThat(repoRoot.resolve("repo/README.md")).exists();
        assertThat(repoRoot.resolve("repo/src/Main.java")).exists();
        assertThat(repoRoot.resolve("repo/node_modules")).doesNotExist();
        assertThat(repoRoot.resolve("repo/.env")).doesNotExist();
        assertThat(repoRoot.resolve("repo/cert.key")).doesNotExist();
    }

    @Test
    void rejectsPathTraversalEntries() throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("../evil.txt", "oops".getBytes(StandardCharsets.UTF_8));
        Path zip = writeZip("evil.zip", entries);

        assertThatThrownBy(() -> extractor.extract(zip, tempDir.resolve("repo")))
            .isInstanceOfSatisfying(AppException.class,
                e -> assertThat(e.getMessageKey()).isEqualTo("error.knowledge.archiveUnsafe"));
        assertThat(tempDir.resolve("evil.txt")).doesNotExist();
    }

    @Test
    void rejectsArchiveWithNoIndexableFiles() throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("repo/image.png", new byte[] {1, 2, 3});
        Path zip = writeZip("images.zip", entries);

        assertThatThrownBy(() -> extractor.extract(zip, tempDir.resolve("repo")))
            .isInstanceOfSatisfying(AppException.class,
                e -> assertThat(e.getMessageKey()).isEqualTo("error.knowledge.noIndexableFiles"));
    }

    @Test
    void enforcesFileCountAndArchiveSizeLimits() throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("a.md", "a".getBytes(StandardCharsets.UTF_8));
        entries.put("b.md", "b".getBytes(StandardCharsets.UTF_8));
        Path zip = writeZip("two.zip", entries);
        properties.setMaxFileCount(1);

        assertThatThrownBy(() -> extractor.extract(zip, tempDir.resolve("repo")))
            .isInstanceOfSatisfying(AppException.class,
                e -> assertThat(e.getMessageKey()).isEqualTo("error.knowledge.tooManyFiles"));

        properties.setMaxFileCount(100);
        properties.setMaxArchiveBytes(5);
        assertThatThrownBy(() -> extractor.extract(zip, tempDir.resolve("repo")))
            .isInstanceOfSatisfying(AppException.class,
                e -> assertThat(e.getMessageKey()).isEqualTo("error.knowledge.archiveTooLarge"));
    }

    @Test
    void rejectsNonZipArchiveName() {
        assertThatThrownBy(() -> extractor.validateArchiveName("repo.jar"))
            .isInstanceOfSatisfying(AppException.class,
                e -> assertThat(e.getMessageKey()).isEqualTo("error.knowledge.zipRequired"));
    }

    @Test
    void oversizedIndexableFilesAreSkipped() throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("small.md", "ok".getBytes(StandardCharsets.UTF_8));
        entries.put("huge.md", "x".repeat(2000).getBytes(StandardCharsets.UTF_8));
        Path zip = writeZip("sizes.zip", entries);

        CodeArchiveExtractor.ExtractionResult result = extractor.extract(zip, tempDir.resolve("repo"));

        assertThat(result.extractedFiles()).isEqualTo(1);
        assertThat(result.warnings()).isNotEmpty();
        assertThat(tempDir.resolve("repo/huge.md")).doesNotExist();
    }

    private Path writeZip(String name, Map<String, byte[]> entries) throws IOException {
        Path zip = tempDir.resolve(name);
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                output.putNextEntry(new ZipEntry(entry.getKey()));
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return zip;
    }
}
