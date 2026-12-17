package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.smartresume.ai.dto.AiInvocationRequest;
import com.smartresume.ai.memory.AiConversationIdGenerator;
import com.smartresume.ai.memory.AiFeatureType;
import com.smartresume.ai.service.AiChatService;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class KnowledgeTriggerClassifierTest {

    @Test
    void usesLightweightLlmClassificationAndDedicatedConversationNamespace() {
        AiChatService aiChatService = mock(AiChatService.class);
        when(aiChatService.call(any(AiInvocationRequest.class)))
            .thenReturn("{\"useKnowledge\":true,\"reason\":\"asks about project cache\"}");
        KnowledgeTriggerClassifier classifier = new KnowledgeTriggerClassifier(aiChatService, new JsonMapper());

        boolean result = classifier.shouldUse("resume-9", "这个缓存是怎么设计的", List.of(base("RAG", "CODE")));

        assertThat(result).isTrue();
        ArgumentCaptor<AiInvocationRequest> captor = ArgumentCaptor.forClass(AiInvocationRequest.class);
        verify(aiChatService).call(captor.capture());
        AiInvocationRequest request = captor.getValue();
        assertThat(request.systemPrompt()).contains("只输出一个 JSON");
        assertThat(request.userMessage()).isEqualTo("这个缓存是怎么设计的");
        assertThat(request.conversationId()).matches("resume-9_resume_knowledge_router_\\d{17}");
    }

    @Test
    void unparseableOutputFallsBackToKeywordRules() {
        AiChatService aiChatService = mock(AiChatService.class);
        when(aiChatService.call(any(AiInvocationRequest.class))).thenReturn("not json at all");
        KnowledgeTriggerClassifier classifier = new KnowledgeTriggerClassifier(aiChatService, new JsonMapper());

        assertThat(classifier.shouldUse("resume-1", "请分析我的项目代码实现", List.of(base("kb", "CODE")))).isTrue();
        assertThat(classifier.shouldUse("resume-1", "今天天气怎么样", List.of(base("kb", "CODE")))).isFalse();
    }

    @Test
    void classifierFailureFallsBackInsteadOfThrowing() {
        AiChatService aiChatService = mock(AiChatService.class);
        when(aiChatService.call(any(AiInvocationRequest.class))).thenThrow(new RuntimeException("provider down"));
        KnowledgeTriggerClassifier classifier = new KnowledgeTriggerClassifier(aiChatService, new JsonMapper());

        assertThat(classifier.shouldUse("resume-1", "介绍一下你的网关模块", List.of(base("kb", "CODE")))).isTrue();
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
