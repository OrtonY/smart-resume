package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class KnowledgeRetrievalServiceSqlTest {

    @Test
    void indexedDimensionUsesMatchingCastAndVectorDimsPredicate() {
        String sql = KnowledgeRetrievalService.buildVectorSearchSql(2, 1024);

        assertThat(sql)
            .contains("c.embedding::vector(1024) <=> ?::vector(1024)")
            .contains("AND vector_dims(c.embedding) = 1024")
            .contains("ORDER BY c.embedding::vector(1024) <=> ?::vector(1024) LIMIT ?");
        assertThat(sql.chars().filter(ch -> ch == '?').count()).isEqualTo(7);
    }

    @Test
    void threeThousandSeventyTwoDimsUseHalfvecExpressionIndex() {
        String sql = KnowledgeRetrievalService.buildVectorSearchSql(1, 3072);

        assertThat(sql)
            .contains("c.embedding::halfvec(3072) <=> ?::halfvec(3072)")
            .contains("AND vector_dims(c.embedding) = 3072");
    }

    @Test
    void nonIndexedDimensionFallsBackToUntypedVectorExpression() {
        String sql = KnowledgeRetrievalService.buildVectorSearchSql(1, 512);

        assertThat(sql)
            .contains("c.embedding <=> ?::vector")
            .doesNotContain("vector_dims")
            .doesNotContain("::vector(512)");
        assertThat(KnowledgeRetrievalService.vectorIndexCastType(512)).isNull();
        assertThat(KnowledgeRetrievalService.vectorIndexCastType(768)).isEqualTo("vector(768)");
        assertThat(KnowledgeRetrievalService.vectorIndexCastType(1536)).isEqualTo("vector(1536)");
        assertThat(KnowledgeRetrievalService.vectorIndexCastType(3072)).isEqualTo("halfvec(3072)");
    }
}
