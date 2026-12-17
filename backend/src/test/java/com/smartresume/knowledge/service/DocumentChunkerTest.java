package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentChunkerTest {

    private final DocumentChunker chunker = new DocumentChunker();

    @Test
    void splitsByHeadingAndKeepsHeadingPathInMetadata() {
        String markdown = """
            # Project Guide

            Intro paragraph.

            ## Cache Design

            The cache uses Redis and an in-memory LRU.

            ### Eviction

            Eviction happens on write.

            ## Deployment

            Deploy with Docker Compose.
            """;

        List<ChunkDraft> chunks = chunker.chunk("doc-1", "guide.md", markdown);

        assertThat(chunks).isNotEmpty();
        assertThat(chunks).allSatisfy(chunk -> {
            assertThat(chunk.sourceType()).isEqualTo("DOCUMENT");
            assertThat(chunk.sourceRef()).isEqualTo("guide.md");
            assertThat(chunk.metadata().get("documentId")).isEqualTo("doc-1");
            assertThat(chunk.lexicalText()).isNotBlank();
            assertThat(chunk.tokenCount()).isPositive();
        });
        assertThat(chunks).anySatisfy(chunk ->
            assertThat(chunk.metadata().get("headingPath")).isEqualTo("Project Guide > Cache Design"));
        assertThat(chunks).anySatisfy(chunk ->
            assertThat(chunk.metadata().get("headingPath")).isEqualTo("Project Guide > Cache Design > Eviction"));
        assertThat(chunks).anySatisfy(chunk ->
            assertThat(chunk.metadata().get("headingPath")).isEqualTo("Project Guide > Deployment"));
        for (int i = 0; i < chunks.size(); i++) {
            assertThat(chunks.get(i).chunkIndex()).isEqualTo(i);
        }
    }

    @Test
    void longContentIsSplitIntoBoundedChunks() {
        String huge = "缓存设计与实现细节。".repeat(250);
        List<ChunkDraft> chunks = chunker.chunk("doc-2", "long.md", "# 长文档\n\n" + huge);

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(chunk -> assertThat(chunk.content().length()).isLessThan(1100));
    }

    @Test
    void blankDocumentProducesNoChunks() {
        assertThat(chunker.chunk("doc-3", "empty.txt", "   \n\n ")).isEmpty();
    }
}
