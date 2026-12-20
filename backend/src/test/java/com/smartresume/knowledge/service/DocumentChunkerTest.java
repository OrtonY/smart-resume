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

    @Test
    void fencedCodeBlocksDoNotCreateHeadingsOrSplitOnBlankLines() {
        String markdown = """
            # Guide

            ## Example

            ```bash
            # not a heading
            echo hi

            echo bye
            ```

            After code.
            """;

        List<ChunkDraft> chunks = chunker.chunk("doc-fence", "guide.md", markdown);

        assertThat(chunks).isNotEmpty();
        assertThat(chunks).allSatisfy(chunk ->
            assertThat(chunk.metadata().get("headingPath")).isEqualTo("Guide > Example"));
        assertThat(chunks).anySatisfy(chunk -> {
            assertThat(chunk.content()).contains("# not a heading");
            assertThat(chunk.content()).contains("echo hi");
            assertThat(chunk.content()).contains("echo bye");
            assertThat(chunk.content()).contains("After code.");
        });
    }

    @Test
    void longBlockSplitsAtSentenceBoundary() {
        StringBuilder prose = new StringBuilder();
        for (int i = 1; i <= 120; i++) {
            prose.append("这是第").append(i).append("句用于验证切分边界的完整句子。");
        }

        List<ChunkDraft> chunks = chunker.chunk("doc-sentence", "prose.md", "# 长文\n\n" + prose);

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(chunk -> {
            assertThat(chunk.content().length()).isLessThan(1100);
            assertThat(chunk.content().strip()).endsWith("。");
        });
    }

    @Test
    void longBlockWithoutPunctuationStillProducesBoundedChunks() {
        String giant = "缓存设计与实现细节".repeat(300);

        List<ChunkDraft> chunks = chunker.chunk("doc-no-punct", "giant.txt", giant);

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(chunk -> assertThat(chunk.content().length()).isLessThan(1100));
    }
}
