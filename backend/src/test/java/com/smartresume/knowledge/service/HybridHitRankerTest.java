package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.smartresume.knowledge.service.HybridHitRanker.Candidate;
import com.smartresume.knowledge.service.HybridHitRanker.Ranked;
import java.util.List;
import org.junit.jupiter.api.Test;

class HybridHitRankerTest {

    private final HybridHitRanker ranker = new HybridHitRanker(60, 0.8, 3);

    @Test
    void fusesVectorAndLexicalRanksWithRrfWeighting() {
        List<Candidate> vectors = List.of(candidate(1, "src/A.java", "vector-rank-1"), candidate(2, "src/B.java", "vector-rank-2"));
        List<Candidate> lexicals = List.of(candidate(3, "src/C.java", "lexical-rank-1"), candidate(1, "src/A.java", "vector-rank-1"));

        List<Ranked> ranked = ranker.rank(vectors, lexicals, 5);

        assertThat(ranked).extracting(r -> r.candidate().id()).containsExactly(1L, 2L, 3L);
        assertThat(ranked.get(0).score()).isCloseTo(1.0 / 61 + 0.8 / 62, within(1e-9));
        assertThat(ranked.get(1).score()).isCloseTo(1.0 / 62, within(1e-9));
        assertThat(ranked.get(2).score()).isCloseTo(0.8 / 61, within(1e-9));
    }

    @Test
    void lexicalOnlyRetrievalUsesFullWeight() {
        List<Ranked> ranked = ranker.rank(List.of(), List.of(
            candidate(10, "doc-1", "first"),
            candidate(11, "doc-2", "second")
        ), 5);

        assertThat(ranked).extracting(r -> r.candidate().id()).containsExactly(10L, 11L);
        assertThat(ranked.get(0).score()).isCloseTo(1.0 / 61, within(1e-9));
        assertThat(ranked.get(1).score()).isCloseTo(1.0 / 62, within(1e-9));
    }

    @Test
    void deduplicatesNormalizedContentKeepingHigherRankedCandidate() {
        Candidate first = candidate(1, "src/A.java", "hello   world");
        Candidate duplicate = candidate(2, "src/B.java", "  HELLO world\n");

        List<Ranked> ranked = ranker.rank(List.of(), List.of(first, duplicate), 5);

        assertThat(ranked).extracting(r -> r.candidate().id()).containsExactly(1L);
    }

    @Test
    void capsHitsPerSourceThenBackfillsWhenNotEnoughSources() {
        List<Candidate> lexicals = List.of(
            candidate(1, "src/A.java", "a1"),
            candidate(2, "src/A.java", "a2"),
            candidate(3, "src/A.java", "a3"),
            candidate(4, "src/A.java", "a4"),
            candidate(5, "src/B.java", "b1"),
            candidate(6, "src/B.java", "b2")
        );

        List<Ranked> ranked = new HybridHitRanker(60, 0.8, 2).rank(List.of(), lexicals, 5);

        assertThat(ranked).extracting(r -> r.candidate().id()).containsExactly(1L, 2L, 5L, 6L, 3L);
    }

    @Test
    void respectsLimitAndHandlesEmptyInputs() {
        assertThat(ranker.rank(List.of(), List.of(), 5)).isEmpty();
        assertThat(ranker.rank(null, null, 5)).isEmpty();

        List<Ranked> ranked = ranker.rank(List.of(), List.of(
            candidate(1, "src/A.java", "one"),
            candidate(2, "src/A.java", "two"),
            candidate(3, "src/A.java", "three")
        ), 2);
        assertThat(ranked).hasSize(2);
        assertThat(ranked).extracting(r -> r.candidate().id()).containsExactly(1L, 2L);
    }

    private Candidate candidate(long id, String sourceRef, String content) {
        return new Candidate(id, "kb-1", "CODE", sourceRef, content, "{}", 0.5);
    }
}
