package com.smartresume.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.smartresume.ai.domain.AiChatStyle;
import com.smartresume.ai.dto.AiDtos.AiChatEvent;
import com.smartresume.ai.dto.AiDtos.AiChatRequest;
import com.smartresume.ai.dto.AiInvocationRequest;
import com.smartresume.common.security.CurrentUserContext;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSource;
import com.smartresume.knowledge.service.KnowledgeChatService;
import com.smartresume.knowledge.service.KnowledgeChatService.KnowledgeChatResult;
import com.smartresume.resume.domain.ResumeEntity;
import com.smartresume.resume.service.ResumeContentService;
import com.smartresume.resume.service.ResumeLookupService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class AiAgentServiceKnowledgeTest {

    private AiChatService aiChatService;
    private AiChatHistoryService aiChatHistoryService;
    private ResumeLookupService resumeLookupService;
    private ResumeContentService resumeContentService;
    private KnowledgeChatService knowledgeChatService;
    private AiAgentService aiAgentService;
    private final JsonMapper objectMapper = new JsonMapper();

    @BeforeEach
    void setUp() {
        aiChatService = mock(AiChatService.class);
        aiChatHistoryService = mock(AiChatHistoryService.class);
        resumeLookupService = mock(ResumeLookupService.class);
        resumeContentService = mock(ResumeContentService.class);
        knowledgeChatService = mock(KnowledgeChatService.class);
        CurrentUserContext.set(new CurrentUserContext.AuthenticatedUser(7L, "tester", false));
        aiAgentService = new AiAgentService(
            aiChatService, aiChatHistoryService, resumeLookupService, resumeContentService,
            objectMapper, knowledgeChatService
        );
        ResumeEntity resume = new ResumeEntity();
        resume.setId("resume-1");
        resume.setUserId(7L);
        lenient().when(resumeLookupService.requireResume(anyString(), anyLong())).thenReturn(resume);
        lenient().when(resumeContentService.buildAiVisibleContentJson(any(ResumeEntity.class))).thenReturn("{}");
        lenient().when(aiChatHistoryService.resolveConversationId(anyString(), any(), anyString(), any()))
            .thenReturn("conv-kb");
        lenient().when(aiChatHistoryService.resolveConversationStyle(anyString(), anyString()))
            .thenReturn(AiChatStyle.NORMAL);
        lenient().when(aiChatHistoryService.persistSuggestionPlan(anyString(), anyString(), anyString(), anyLong()))
            .thenAnswer(invocation -> invocation.getArgument(2));
    }

    @AfterEach
    void tearDown() {
        CurrentUserContext.clear();
    }

    @Test
    void forceModeInjectsContextAndEmitsSourcesBeforeDone() {
        KnowledgeChatResult knowledge = new KnowledgeChatResult(
            true,
            List.of(new KnowledgeSource(
                1, "kb-1", "RAG", "CODE", "CacheService.evict",
                "src/CacheService.java:10-22", "return cache.evict();"
            )),
            "<knowledge_context>\n[S1] 来源: src/CacheService.java:10-22\nreturn cache.evict();\n</knowledge_context>"
        );
        when(knowledgeChatService.prepare(7L, "resume-1", List.of("kb-1"), "FORCE", "请分析这个项目"))
            .thenReturn(knowledge);
        when(aiChatService.stream(any(AiInvocationRequest.class))).thenReturn(Flux.just(new AiChatEvent(
            "message", "Answer [S1]\n<<<SUGGESTIONS_JSON>>>{\"suggestions\":[]}", "conv-kb"
        )));

        AiChatRequest request = new AiChatRequest(
            "请分析这个项目", null, "resume-1", null, List.of("kb-1"), "FORCE"
        );
        List<AiChatEvent> events = aiAgentService.streamChat(request).collectList().block();

        assertThat(events).isNotNull();
        assertThat(events.stream().map(AiChatEvent::type).toList())
            .endsWith("suggestion", "sources", "done");
        AiChatEvent sources = events.stream().filter(e -> "sources".equals(e.type())).findFirst().orElseThrow();
        assertThat(sources.content()).contains("\"used\":true").contains("src/CacheService.java:10-22");

        ArgumentCaptor<AiInvocationRequest> captor = ArgumentCaptor.forClass(AiInvocationRequest.class);
        verify(aiChatService).stream(captor.capture());
        assertThat(captor.getValue().systemPrompt())
            .contains("<knowledge_context>")
            .contains("src/CacheService.java:10-22");
    }

    @Test
    void usedButEmptySourcesStillEmitsEvent() {
        when(knowledgeChatService.prepare(7L, "resume-1", List.of("kb-1"), "FORCE", "查不到吗"))
            .thenReturn(new KnowledgeChatResult(true, List.of(), "<knowledge_context>未找到</knowledge_context>"));
        when(aiChatService.stream(any(AiInvocationRequest.class))).thenReturn(Flux.just(new AiChatEvent(
            "message", "未在知识库中找到依据。\n<<<SUGGESTIONS_JSON>>>{\"suggestions\":[]}", "conv-kb"
        )));

        List<AiChatEvent> events = aiAgentService.streamChat(new AiChatRequest(
            "查不到吗", null, "resume-1", null, List.of("kb-1"), "FORCE"
        )).collectList().block();

        AiChatEvent sources = events.stream().filter(e -> "sources".equals(e.type())).findFirst().orElseThrow();
        assertThat(sources.content()).isEqualTo("{\"used\":true,\"sources\":[]}");
    }

    @Test
    void noKnowledgeSelectionKeepsLegacyPathWithoutSourcesEvent() {
        when(aiChatService.stream(any(AiInvocationRequest.class))).thenReturn(Flux.just(new AiChatEvent(
            "message", "Answer\n<<<SUGGESTIONS_JSON>>>{\"suggestions\":[]}", "conv-kb"
        )));

        List<AiChatEvent> events = aiAgentService.streamChat(
            new AiChatRequest("Review my resume", null, "resume-1", null)
        ).collectList().block();

        assertThat(events.stream().map(AiChatEvent::type).toList()).doesNotContain("sources");
        verifyNoInteractions(knowledgeChatService);
        ArgumentCaptor<AiInvocationRequest> captor = ArgumentCaptor.forClass(AiInvocationRequest.class);
        verify(aiChatService).stream(captor.capture());
        assertThat(captor.getValue().systemPrompt()).doesNotContain("<knowledge_context>");
    }
}
