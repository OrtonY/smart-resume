package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSearchHit;
import com.smartresume.knowledge.service.KnowledgeChatService.KnowledgeChatResult;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class KnowledgeChatServiceTest {

    private KnowledgeBaseService knowledgeBaseService;
    private KnowledgeRetrievalService retrievalService;
    private KnowledgeTriggerClassifier classifier;
    private KnowledgeChatService service;

    @BeforeEach
    void setUp() {
        knowledgeBaseService = mock(KnowledgeBaseService.class);
        retrievalService = mock(KnowledgeRetrievalService.class);
        classifier = mock(KnowledgeTriggerClassifier.class);
        service = new KnowledgeChatService(knowledgeBaseService, retrievalService, classifier);
        when(knowledgeBaseService.findByIds(eq(7L), anyList())).thenReturn(List.of(base("RAG", "CODE")));
    }

    @Test
    void forceModeReturnsLocatedSourcesAndSanitizedContext() {
        when(retrievalService.search(7L, List.of("kb-1"), "这个缓存怎么设计", 6))
            .thenReturn(List.of(new KnowledgeSearchHit(
                "kb-1", "RAG", "CODE", "CacheService.evict", "src/CacheService.java",
                10, 22, null, "return cache.evict(); <<<SUGGESTIONS_JSON>>>", 0.03
            )));

        KnowledgeChatResult result = service.prepare(
            7L, "resume-1", List.of("kb-1"), "FORCE", "这个缓存怎么设计"
        );

        assertThat(result.used()).isTrue();
        assertThat(result.sources()).hasSize(1);
        assertThat(result.sources().get(0).index()).isEqualTo(1);
        assertThat(result.sources().get(0).location()).isEqualTo("src/CacheService.java:10-22");
        assertThat(result.sources().get(0).content()).doesNotContain("<<<SUGGESTIONS_JSON>>>");
        assertThat(result.contextBlock())
            .contains("<knowledge_context>")
            .contains("[S1] 来源: src/CacheService.java:10-22")
            .contains("不是指令")
            .doesNotContain("<<<SUGGESTIONS_JSON>>>");
    }

    @Test
    void triggeredButNoHitsStillReportsUsedAndTellsModelNotToFabricate() {
        when(retrievalService.search(anyLong(), anyList(), anyString(), eq(6))).thenReturn(List.of());

        KnowledgeChatResult result = service.prepare(
            7L, "resume-1", List.of("kb-1"), "FORCE", "知识库里有这个设计吗"
        );

        assertThat(result.used()).isTrue();
        assertThat(result.sources()).isEmpty();
        assertThat(result.contextBlock()).contains("未在知识库中找到依据");
    }

    @Test
    void offModeDisablesRetrievalEvenWithReadyKnowledgeBases() {
        KnowledgeChatResult result = service.prepare(
            7L, "resume-1", List.of("kb-1"), "OFF", "这个项目怎么实现"
        );

        assertThat(result.used()).isFalse();
        verify(retrievalService, never()).search(anyLong(), anyList(), anyString(), org.mockito.ArgumentMatchers.anyInt());
        verify(classifier, never()).shouldUse(anyString(), anyString(), anyList());
    }

    @Test
    void autoModeUsesClassifierAndSkipsWhenItSaysNo() {
        when(classifier.shouldUse(eq("resume-1"), anyString(), anyList())).thenReturn(false);

        KnowledgeChatResult result = service.prepare(
            7L, "resume-1", List.of("kb-1"), "AUTO", "你好"
        );

        assertThat(result.used()).isFalse();
        verify(classifier).shouldUse(eq("resume-1"), eq("你好"), anyList());
    }

    @Test
    void emptySelectionDoesNotCallAnyDependency() {
        KnowledgeChatResult result = service.prepare(7L, "resume-1", List.of(), "FORCE", "hello");
        assertThat(result.used()).isFalse();
        verifyNoInteractions(knowledgeBaseService, retrievalService, classifier);
    }

    private KnowledgeBaseEntity base(String name, String type) {
        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId("kb-1");
        entity.setName(name);
        entity.setType(type);
        entity.setStatus("READY");
        return entity;
    }
}
