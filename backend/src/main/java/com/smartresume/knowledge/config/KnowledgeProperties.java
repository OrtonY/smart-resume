package com.smartresume.knowledge.config;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.knowledge")
public class KnowledgeProperties {

    private String rootDir = "./data/knowledge";
    private long maxArchiveBytes = 300L * 1024 * 1024;
    private long maxExtractedBytes = 800L * 1024 * 1024;
    private int maxFileCount = 20000;
    private int maxFilesPerUser = 20;
    private long maxIndexableFileBytes = 2L * 1024 * 1024;
    private long maxDocumentBytes = 300L * 1024 * 1024;
    private int fullMaxFiles = 3000;
    private long fullMaxTextBytes = 30L * 1024 * 1024;
    private int embeddingBatchSize = 16;
    private int maxChunksPerKb = 60000;
    private double minVectorSimilarity = 0.2;
    private int maxHitsPerSource = 3;
    private int vectorEfSearch = 80;
    private String mineruBaseUrl = "";
    private String mineruBackend = "pipeline";
    private int mineruTimeoutSeconds = 300;

    public Path rootPath() {
        return Path.of(rootDir).toAbsolutePath().normalize();
    }

    public String getRootDir() { return rootDir; }
    public void setRootDir(String rootDir) { this.rootDir = rootDir; }
    public long getMaxArchiveBytes() { return maxArchiveBytes; }
    public void setMaxArchiveBytes(long maxArchiveBytes) { this.maxArchiveBytes = maxArchiveBytes; }
    public long getMaxExtractedBytes() { return maxExtractedBytes; }
    public void setMaxExtractedBytes(long maxExtractedBytes) { this.maxExtractedBytes = maxExtractedBytes; }
    public int getMaxFileCount() { return maxFileCount; }
    public void setMaxFileCount(int maxFileCount) { this.maxFileCount = maxFileCount; }
    public int getMaxFilesPerUser() { return maxFilesPerUser; }
    public void setMaxFilesPerUser(int maxFilesPerUser) { this.maxFilesPerUser = maxFilesPerUser; }
    public long getMaxIndexableFileBytes() { return maxIndexableFileBytes; }
    public void setMaxIndexableFileBytes(long maxIndexableFileBytes) { this.maxIndexableFileBytes = maxIndexableFileBytes; }
    public long getMaxDocumentBytes() { return maxDocumentBytes; }
    public void setMaxDocumentBytes(long maxDocumentBytes) { this.maxDocumentBytes = maxDocumentBytes; }
    public int getFullMaxFiles() { return fullMaxFiles; }
    public void setFullMaxFiles(int fullMaxFiles) { this.fullMaxFiles = fullMaxFiles; }
    public long getFullMaxTextBytes() { return fullMaxTextBytes; }
    public void setFullMaxTextBytes(long fullMaxTextBytes) { this.fullMaxTextBytes = fullMaxTextBytes; }
    public int getEmbeddingBatchSize() { return embeddingBatchSize; }
    public void setEmbeddingBatchSize(int embeddingBatchSize) { this.embeddingBatchSize = embeddingBatchSize; }
    public int getMaxChunksPerKb() { return maxChunksPerKb; }
    public void setMaxChunksPerKb(int maxChunksPerKb) { this.maxChunksPerKb = maxChunksPerKb; }
    public double getMinVectorSimilarity() { return minVectorSimilarity; }
    public void setMinVectorSimilarity(double minVectorSimilarity) { this.minVectorSimilarity = minVectorSimilarity; }
    public int getMaxHitsPerSource() { return maxHitsPerSource; }
    public void setMaxHitsPerSource(int maxHitsPerSource) { this.maxHitsPerSource = maxHitsPerSource; }
    public int getVectorEfSearch() { return vectorEfSearch; }
    public void setVectorEfSearch(int vectorEfSearch) { this.vectorEfSearch = vectorEfSearch; }
    public String getMineruBaseUrl() { return mineruBaseUrl; }
    public void setMineruBaseUrl(String mineruBaseUrl) { this.mineruBaseUrl = mineruBaseUrl; }
    public String getMineruBackend() { return mineruBackend; }
    public void setMineruBackend(String mineruBackend) { this.mineruBackend = mineruBackend; }
    public int getMineruTimeoutSeconds() { return mineruTimeoutSeconds; }
    public void setMineruTimeoutSeconds(int mineruTimeoutSeconds) { this.mineruTimeoutSeconds = mineruTimeoutSeconds; }
}
