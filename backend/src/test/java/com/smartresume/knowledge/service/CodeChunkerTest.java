package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CodeChunkerTest {

    private final CodeChunker chunker = new CodeChunker(new JsonMapper());

    @Test
    void javaChunksUseSymbolsAndLineRanges() {
        String source = """
            package demo;

            public class Demo {
                private int count;

                public Demo() {
                    this.count = 0;
                }

                public int add(int a, int b) {
                    return a + b;
                }
            }
            """;

        CodeChunker.CodeChunkResult result = chunker.chunk("src/main/java/demo/Demo.java", "java", source);

        assertThat(result.chunks()).isNotEmpty();
        assertThat(result.chunks()).allSatisfy(chunk -> {
            assertThat(chunk.sourceType()).isEqualTo("CODE");
            assertThat(chunk.sourceRef()).isEqualTo("src/main/java/demo/Demo.java");
            assertThat(chunk.metadata().get("path")).isEqualTo("src/main/java/demo/Demo.java");
            assertThat(chunk.metadata().get("language")).isEqualTo("java");
            assertThat(chunk.lexicalText()).contains("src/main/java/demo/Demo.java");
        });
        assertThat(result.chunks()).anySatisfy(chunk -> {
            assertThat(chunk.metadata().get("symbol")).isEqualTo("Demo.add");
            assertThat(chunk.metadata().get("startLine")).isEqualTo(10);
            assertThat(chunk.metadata().get("endLine")).isEqualTo(12);
            assertThat(chunk.lexicalText()).contains("Demo.add");
        });
        assertThat(result.outlineJson()).contains("\"name\":\"Demo\"")
            .contains("\"name\":\"add\"")
            .contains("\"kind\":\"method\"");
        assertThat(result.chunks().get(0).chunkIndex()).isZero();
    }

    @Test
    void pythonAndTypeScriptUseHeuristicSymbols() {
        String python = """
            class Cache:
                pass

            def evict(key):
                return key
            """;
        CodeChunker.CodeChunkResult py = chunker.chunk("cache.py", "python", python);
        assertThat(py.chunks()).anySatisfy(chunk ->
            assertThat(chunk.metadata().get("symbol")).isEqualTo("Cache"));
        assertThat(py.chunks()).anySatisfy(chunk ->
            assertThat(chunk.metadata().get("symbol")).isEqualTo("evict"));
        assertThat(py.outlineJson()).contains("\"name\":\"evict\"");

        String ts = """
            export function loadRepo() {
              return [];
            }

            export class CacheStore {
              clear() {}
            }
            """;
        CodeChunker.CodeChunkResult js = chunker.chunk("cache.ts", "typescript", ts);
        assertThat(js.chunks()).anySatisfy(chunk ->
            assertThat(chunk.metadata().get("symbol")).isEqualTo("loadRepo"));
        assertThat(js.chunks()).anySatisfy(chunk ->
            assertThat(chunk.metadata().get("symbol")).isEqualTo("CacheStore"));
    }

    @Test
    void otherLanguagesFallBackToOverlappingLineWindows() {
        StringBuilder source = new StringBuilder();
        for (int i = 1; i <= 125; i++) {
            source.append("line ").append(i).append('\n');
        }
        CodeChunker.CodeChunkResult result = chunker.chunk("config.sql", "sql", source.toString());

        assertThat(result.chunks()).hasSizeGreaterThanOrEqualTo(3);
        assertThat(result.chunks().get(0).metadata().get("startLine")).isEqualTo(1);
        assertThat(result.chunks().get(0).metadata().get("endLine")).isEqualTo(60);
        assertThat(result.chunks().get(1).metadata().get("startLine")).isEqualTo(51);
    }

    @Test
    void emptySourceProducesNoChunks() {
        assertThat(chunker.chunk("empty.java", "java", "  \n").chunks()).isEmpty();
    }
}
