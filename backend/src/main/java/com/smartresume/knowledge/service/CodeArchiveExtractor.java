package com.smartresume.knowledge.service;

import com.smartresume.common.exception.AppException;
import com.smartresume.knowledge.config.KnowledgeProperties;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Safe zip extraction for code repositories. Nothing is executed; only allow-listed text files are
 * written below the knowledge-base workspace. Path traversal, absolute paths, symlink entries
 * (stored as plain files and never followed), oversized entries and archive bombs are rejected or skipped.
 */
@Component
public class CodeArchiveExtractor {

    private final KnowledgeProperties properties;
    private final KnowledgeStorage storage;

    public CodeArchiveExtractor(KnowledgeProperties properties, KnowledgeStorage storage) {
        this.properties = properties;
        this.storage = storage;
    }

    public ExtractionResult extract(Path zipFile, Path repoRoot) {
        long compressedSize;
        try {
            compressedSize = Files.size(zipFile);
        } catch (IOException e) {
            throw new IllegalStateException("Uploaded archive is not readable", e);
        }
        if (compressedSize > properties.getMaxArchiveBytes()) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.archiveTooLarge");
        }
        if (Files.exists(repoRoot)) {
            storage.deleteRecursively(repoRoot);
        }
        storage.ensureDirectory(repoRoot);

        int entryCount = 0;
        int extractedFiles = 0;
        int skippedFiles = 0;
        long extractedBytes = 0;
        List<String> warnings = new ArrayList<>();
        try (ZipFile zip = new ZipFile(zipFile.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String rawName = entry.getName().replace('\\', '/');
                validateEntryPath(rawName);
                if (entry.isDirectory()) {
                    continue;
                }
                entryCount++;
                if (entryCount > properties.getMaxFileCount()) {
                    throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.tooManyFiles");
                }
                String relativePath = normalizeRelative(rawName);
                if (!CodeLanguageRules.isSupportedPath(relativePath)) {
                    skippedFiles++;
                    continue;
                }
                long declaredSize = entry.getSize();
                if (declaredSize > properties.getMaxIndexableFileBytes()) {
                    skippedFiles++;
                    warnings.add("Skipped large file: " + relativePath);
                    continue;
                }
                byte[] bytes;
                try (InputStream input = zip.getInputStream(entry)) {
                    bytes = readLimited(input, properties.getMaxIndexableFileBytes());
                }
                if (bytes == null) {
                    skippedFiles++;
                    warnings.add("Skipped file exceeding index size limit: " + relativePath);
                    continue;
                }
                extractedBytes += bytes.length;
                if (extractedBytes > properties.getMaxExtractedBytes()) {
                    throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.extractedTooLarge");
                }
                if (isBinary(bytes)) {
                    skippedFiles++;
                    continue;
                }
                Path target = storage.resolveUnder(repoRoot, relativePath);
                Files.createDirectories(target.getParent());
                Files.write(target, bytes);
                extractedFiles++;
            }
        } catch (AppException e) {
            throw e;
        } catch (IOException e) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.invalidArchive");
        }
        if (extractedFiles == 0) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.noIndexableFiles");
        }
        return new ExtractionResult(extractedFiles, extractedBytes, skippedFiles, warnings);
    }

    public void validateArchiveName(String filename) {
        if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.zipRequired");
        }
    }

    private void validateEntryPath(String rawName) {
        if (rawName == null || rawName.isBlank() || rawName.indexOf('\u0000') >= 0) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.archiveUnsafe");
        }
        if (rawName.startsWith("/") || rawName.matches("^[A-Za-z]:.*")) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.archiveUnsafe");
        }
        for (String segment : rawName.split("/")) {
            if ("..".equals(segment) || ".".equals(segment)) {
                throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.archiveUnsafe");
            }
        }
    }

    private String normalizeRelative(String rawName) {
        String normalized = rawName.replace('\\', '/');
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        return normalized;
    }

    private byte[] readLimited(InputStream input, long limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long total = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > limit) {
                return null;
            }
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private boolean isBinary(byte[] bytes) {
        int limit = Math.min(bytes.length, 8192);
        for (int i = 0; i < limit; i++) {
            if (bytes[i] == 0) {
                return true;
            }
        }
        return false;
    }

    public record ExtractionResult(int extractedFiles, long extractedBytes, int skippedFiles, List<String> warnings) {
    }
}
