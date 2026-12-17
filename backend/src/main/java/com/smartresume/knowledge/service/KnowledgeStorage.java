package com.smartresume.knowledge.service;

import com.smartresume.common.exception.AppException;
import com.smartresume.knowledge.config.KnowledgeProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Locale;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class KnowledgeStorage {

    private final KnowledgeProperties properties;

    public KnowledgeStorage(KnowledgeProperties properties) {
        this.properties = properties;
    }

    public Path kbRoot(long userId, String kbId) {
        Path root = properties.rootPath();
        Path target = root.resolve(String.valueOf(userId)).resolve(kbId).normalize();
        ensureUnder(root, target);
        return target;
    }

    public Path documentDir(long userId, String kbId) {
        return kbRoot(userId, kbId).resolve("documents");
    }

    public Path repositoryRoot(long userId, String kbId) {
        return kbRoot(userId, kbId).resolve("repo");
    }

    public Path documentFile(long userId, String kbId, String documentId, String filename) {
        Path dir = documentDir(userId, kbId);
        Path target = dir.resolve(documentId + "_" + sanitizeFilename(filename)).normalize();
        ensureUnder(dir, target);
        return target;
    }

    public Path resolveUnder(Path base, String relative) {
        Path baseNormalized = base.toAbsolutePath().normalize();
        Path target = baseNormalized.resolve(relative).normalize();
        ensureUnder(baseNormalized, target);
        return target;
    }

    public void ensureDirectory(Path path) {
        try {
            Files.createDirectories(path);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create knowledge directory: " + path, e);
        }
    }

    public void deleteKbWorkspace(long userId, String kbId) {
        Path root = properties.rootPath();
        Path target = kbRoot(userId, kbId);
        ensureUnder(root, target);
        deleteRecursively(target);
    }

    public void deleteRecursively(Path target) {
        if (target == null || !Files.exists(target)) {
            return;
        }
        Path normalized = target.toAbsolutePath().normalize();
        ensureUnder(properties.rootPath(), normalized);
        try (Stream<Path> walk = Files.walk(normalized)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // best effort; leftovers will be overwritten by a later reindex/upload
                }
            });
        } catch (IOException e) {
            throw new IllegalStateException("Failed to clean knowledge workspace: " + normalized, e);
        }
    }

    public void ensureUnder(Path root, Path target) {
        Path normalizedRoot = root.toAbsolutePath().normalize();
        Path normalizedTarget = target.toAbsolutePath().normalize();
        if (!normalizedTarget.startsWith(normalizedRoot)) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.pathEscape");
        }
    }

    public String sanitizeFilename(String original) {
        String name = original == null ? "" : original.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (name.isBlank() || ".".equals(name) || "..".equals(name)) {
            name = "file";
        }
        if (name.length() > 150) {
            int dot = name.lastIndexOf('.');
            String extension = dot > 0 && name.length() - dot <= 16 ? name.substring(dot) : "";
            name = name.substring(0, 150 - extension.length()) + extension;
        }
        return name;
    }

    public String extension(String filename) {
        if (filename == null) {
            return "";
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        return dot >= 0 ? lower.substring(dot) : "";
    }
}
