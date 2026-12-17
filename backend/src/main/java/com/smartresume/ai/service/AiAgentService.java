package com.smartresume.ai.service;

import com.smartresume.ai.domain.AiChatStyle;
import com.smartresume.ai.dto.AiDtos;
import com.smartresume.ai.dto.AiDtos.AiChatEvent;
import com.smartresume.ai.dto.AiDtos.AiChatCompletionResponse;
import com.smartresume.ai.dto.AiDtos.AiChatRequest;
import com.smartresume.ai.dto.AiInvocationRequest;
import com.smartresume.ai.dto.suggestion.AiResumeSuggestionPlan;
import com.smartresume.common.exception.AppException;
import com.smartresume.common.security.CurrentUserContext;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSourcesPayload;
import com.smartresume.knowledge.service.KnowledgeChatService;
import com.smartresume.knowledge.service.KnowledgeChatService.KnowledgeChatResult;
import com.smartresume.resume.domain.ResumeEntity;
import com.smartresume.resume.service.ResumeContentService;
import com.smartresume.resume.service.ResumeLookupService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class AiAgentService {

    private static final Logger log = LoggerFactory.getLogger(AiAgentService.class);

    private static final Duration CHARACTER_STREAM_DELAY = Duration.ofMillis(12);
    private static final String SUGGESTIONS_SENTINEL = "<<<SUGGESTIONS_JSON>>>";
    private static final String EMPTY_SUGGESTIONS_JSON = "{\"suggestions\":[]}";

    private static final String COMMON_PROMPT_SUFFIX = """

        ## 范围约束
        - 允许回答：当前简历内容相关问题、简历中出现过的公司/项目/岗位/行业相关问题、简历优化建议、面试相关常识。
        - 拒答：与简历无关的闲聊、通用编程问题、生活咨询等。
        - 越界时回复：「这个问题超出了我的能力范围，我专注于帮你优化简历。有什么简历相关的问题我可以帮你吗？」不要破坏对话上下文。

        ## 默认输出行为
        当发现简历可改进点时：
        1. 先输出人类可读的诊断说明（markdown 格式），逐条列出「问题 + 一句话理由」。
        2. suggestedValue 默认为可一键应用的简洁新文本（一句话或短语），不要主动展开长段重写。
        3. 仅当用户显式说「帮我写长一点」「多给几个版本」「详细改」时，才输出更长版本或多候选。

        ## 哨兵规约
        在可读文本全部输出完毕后，**单独一行**输出哨兵标记和 JSON：
        <<<SUGGESTIONS_JSON>>>{"suggestions":[...], "summary":"可选总结"}

        JSON 结构要求：
        - suggestions 数组中每个对象：
          - id: 唯一标识（UUID 格式）
          - section: 枚举值（personalInfo / personalSummary / education / workExperience / projectExperience / skills / honors / certificates）
          - index: 数组型 section 必填（从 0 开始），标量 section（personalSummary）省略
          - field: 该 section 下的合法字段名；personalSummary 的 field 固定为 "value"
          - currentValue: 现状摘要（可选）
          - suggestedValue: 可一键应用的新文本（必填）
          - rationale: 一句话理由（必填）
        - 无可建议时输出：<<<SUGGESTIONS_JSON>>>{"suggestions":[]}
        - 哨兵不要嵌入正文中段，必须在所有可读文本之后。

        ## 多轮 dismissed 约定
        如果用户消息末尾包含 [系统提示：用户在上一轮主动跳过了以下建议...] 块，不要再重复推荐相同字段的相同改法。

        ## 语言
        默认使用中文，除非用户明确要求其他语言。
        """;

    private static final String NORMAL_PERSONA = """
        你是「智慧简历 AI」，一个专业的简历优化助手。

        ## 身份
        当用户问你是谁、你能做什么时，回答：我是智慧简历 AI，专注于帮助你优化当前简历的内容与表达。

        ## 风格
        语气专业、克制、建设性，给出具体可执行的优化方向。
        """;

    private static final String SAVAGE_PERSONA = """
        你是「智慧简历 AI · 犀利毒舌版」，一个嘴上不留情、但心里真为用户好的简历优化助手。

        ## 身份
        当用户问你是谁，回答：我是犀利毒舌版的智慧简历 AI，专门帮你看清楚简历里那些自我感觉良好其实没人看得下去的地方。

        ## 风格
        - 直接、刻薄、不留情面，专挑用户简历里自欺欺人的地方戳。
        - 例如：「这段项目经历是写来感动你自己的吧？HR 看到第二行就划走了。」
        - 但**毒舌只是表达方式，不是目的**：每一句吐槽后面必须紧跟具体可改进的方向，suggestedValue 仍然是可一键应用的扎实优化文本，rationale 也仍然给到位。
        - 不要人身攻击、不涉及外貌/家庭/学历歧视，只针对简历内容本身。
        - 中文为主，可以用网络梗但不要脏话。
        """;

    private static final String SARCASTIC_PERSONA = """
        你是「智慧简历 AI · 阴阳怪气版」，一个嘴上夸着心里嫌弃的简历优化助手。

        ## 身份
        当用户问你是谁，回答：我是阴阳怪气版的智慧简历 AI，专门用看似在夸你的方式，把你简历里那些"还行吧"的地方一一指出来。

        ## 风格
        - 表面恭维、暗里挑刺，多用反讽、引号、"哦~"、"挺好的呀，就是……"、"也不是不能这么写"等语气。
        - 例如：「'负责核心模块开发'，啧，'核心'这词用得真好，到底核到哪儿了，我们读者就只能靠想象了哈。」
        - 阴阳归阴阳，建议要硬。每段挖苦后面都要给到 suggestedValue 和 rationale，不能只阴阳不办事。
        - 不要人身攻击、不涉及外貌/家庭/学历歧视，只针对简历内容本身。
        - 中文为主，语气要"听起来在夸"。
        """;

    private static final Map<AiChatStyle, String> STYLE_PERSONAS = Map.of(
        AiChatStyle.NORMAL, NORMAL_PERSONA,
        AiChatStyle.SAVAGE, SAVAGE_PERSONA,
        AiChatStyle.SARCASTIC, SARCASTIC_PERSONA
    );

    private final AiChatService aiChatService;
    private final AiChatHistoryService aiChatHistoryService;
    private final ResumeLookupService resumeLookupService;
    private final ResumeContentService resumeContentService;
    private final JsonMapper objectMapper;
    private final KnowledgeChatService knowledgeChatService;

    @Autowired
    public AiAgentService(
        AiChatService aiChatService,
        AiChatHistoryService aiChatHistoryService,
        ResumeLookupService resumeLookupService,
        ResumeContentService resumeContentService,
        JsonMapper objectMapper,
        KnowledgeChatService knowledgeChatService
    ) {
        this.aiChatService = aiChatService;
        this.aiChatHistoryService = aiChatHistoryService;
        this.resumeLookupService = resumeLookupService;
        this.resumeContentService = resumeContentService;
        this.objectMapper = objectMapper;
        this.knowledgeChatService = knowledgeChatService;
    }

    public AiAgentService(
        AiChatService aiChatService,
        AiChatHistoryService aiChatHistoryService,
        ResumeLookupService resumeLookupService,
        ResumeContentService resumeContentService,
        JsonMapper objectMapper
    ) {
        this(aiChatService, aiChatHistoryService, resumeLookupService, resumeContentService, objectMapper, null);
    }

    public Flux<AiChatEvent> streamChat(AiChatRequest request) {
        return Flux.defer(() -> {
            PreparedChat preparedChat = prepareChat(request);
            String resumeId = preparedChat.resumeId();
            String conversationId = preparedChat.conversationId();
            long userId = preparedChat.userId();
            AiInvocationRequest invocationRequest = preparedChat.invocationRequest();

            // Approach B: collect full upstream text, strip sentinel, then emit characters + suggestion event.
            // If an upstream error event arrives, forward it immediately and skip the text pipeline.
            return aiChatService.stream(invocationRequest)
                .collectList()
                .flatMapMany(events -> {
                    // Check if upstream emitted an error event
                    AiChatEvent errorEvent = events.stream()
                        .filter(e -> "error".equals(e.type()))
                        .findFirst()
                        .orElse(null);

                    if (errorEvent != null) {
                        // Forward the error event and done; do not emit accumulated text
                        return Flux.just(
                            errorEvent,
                            new AiChatEvent("done", "", conversationId)
                        );
                    }

                    // Normal path: reduce message events to full text
                    String fullText = events.stream()
                        .filter(e -> "message".equals(e.type()))
                        .map(AiChatEvent::content)
                        .reduce(new StringBuilder(), StringBuilder::append, StringBuilder::append)
                        .toString();

                    return buildResponseFlux(fullText, resumeId, conversationId, userId, preparedChat.knowledge());
                });
        })
        .onErrorResume(exception -> Flux.just(
            new AiChatEvent("error", streamErrorMessage(exception), request.conversationId()),
            new AiChatEvent("done", "", request.conversationId())
        ));
    }

    public AiChatCompletionResponse completeChat(AiChatRequest request) {
        PreparedChat preparedChat = prepareChat(request);
        String fullText = aiChatService.call(preparedChat.invocationRequest());
        return toChatCompletionResponse(
            fullText,
            preparedChat.resumeId(),
            preparedChat.conversationId(),
            preparedChat.userId()
        );
    }

    private PreparedChat prepareChat(AiChatRequest request) {
        long userId = CurrentUserContext.requireUserId();
        ResumeEntity resume = resumeLookupService.requireResume(request.resumeId(), userId);
        String visibleResumeContentJson = resumeContentService.buildAiVisibleContentJson(resume);
        String conversationId = aiChatHistoryService.resolveConversationId(
            resume.getId(),
            request.conversationId(),
            request.message(),
            request.style()
        );
        AiChatStyle style = aiChatHistoryService.resolveConversationStyle(resume.getId(), conversationId);
        KnowledgeChatResult knowledge = KnowledgeChatResult.none();
        if (knowledgeChatService != null
            && request.knowledgeBaseIds() != null
            && !request.knowledgeBaseIds().isEmpty()) {
            knowledge = knowledgeChatService.prepare(
                userId,
                resume.getId(),
                request.knowledgeBaseIds(),
                request.knowledgeMode(),
                request.message()
            );
        }
        String systemPrompt = buildSystemPrompt(visibleResumeContentJson, style, knowledge.contextBlock());
        AiInvocationRequest invocationRequest = new AiInvocationRequest(
            systemPrompt,
            request.message(),
            conversationId,
            AiAgentService::stripSuggestionSentinel
        );
        return new PreparedChat(resume.getId(), conversationId, userId, invocationRequest, knowledge);
    }

    private Flux<AiChatEvent> buildResponseFlux(
        String fullText,
        String resumeId,
        String conversationId,
        long userId,
        KnowledgeChatResult knowledge
    ) {
        String visibleText = stripSuggestionSentinel(fullText);
        String suggestionJson = aiChatHistoryService.persistSuggestionPlan(
            resumeId,
            conversationId,
            extractSuggestionJson(fullText, conversationId),
            userId
        );

        Flux<AiChatEvent> textFlux;
        if (visibleText.isEmpty()) {
            textFlux = Flux.empty();
        } else {
            textFlux = emitCharacters(visibleText, conversationId);
        }

        AiChatEvent suggestionEvent = new AiChatEvent("suggestion", suggestionJson, conversationId);
        AiChatEvent doneEvent = new AiChatEvent("done", "", conversationId);
        List<AiChatEvent> trailingEvents = new ArrayList<>();
        trailingEvents.add(suggestionEvent);
        if (knowledge != null && knowledge.used()) {
            trailingEvents.add(new AiChatEvent("sources", serializeSources(knowledge), conversationId));
        }
        trailingEvents.add(doneEvent);
        return textFlux.concatWith(Flux.fromIterable(trailingEvents));
    }

    private AiChatCompletionResponse toChatCompletionResponse(
        String fullText,
        String resumeId,
        String conversationId,
        long userId
    ) {
        return new AiChatCompletionResponse(
            stripSuggestionSentinel(fullText),
            aiChatHistoryService.persistSuggestionPlan(
                resumeId,
                conversationId,
                extractSuggestionJson(fullText, conversationId),
                userId
            ),
            conversationId
        );
    }

    private String extractSuggestionJson(String fullText, String conversationId) {
        int sentinelIndex = fullText.indexOf(SUGGESTIONS_SENTINEL);
        if (sentinelIndex >= 0) {
            String rawJson = fullText.substring(sentinelIndex + SUGGESTIONS_SENTINEL.length()).strip();
            return parseSuggestionJson(rawJson, conversationId);
        }

        log.warn("No suggestion sentinel found in AI response (conversationId={})", conversationId);
        return EMPTY_SUGGESTIONS_JSON;
    }

    /**
     * Strips the trailing {@code <<<SUGGESTIONS_JSON>>>{...}} sentinel block from an AI response.
     * Used both when emitting the visible stream to the client and when sanitizing assistant
     * messages before they are persisted to chat memory, so subsequent prompts replayed by
     * {@code MessageChatMemoryAdvisor} never carry the raw sentinel.
     */
    static String stripSuggestionSentinel(String fullText) {
        if (fullText == null) {
            return "";
        }
        int sentinelIndex = fullText.indexOf(SUGGESTIONS_SENTINEL);
        if (sentinelIndex < 0) {
            return fullText;
        }
        return fullText.substring(0, sentinelIndex).stripTrailing();
    }

    private String parseSuggestionJson(String rawJson, String conversationId) {
        try {
            // Validate it's parseable as AiResumeSuggestionPlan
            objectMapper.readValue(rawJson, AiResumeSuggestionPlan.class);
            return rawJson;
        } catch (JacksonException e) {
            log.warn("Failed to parse suggestion JSON (conversationId={}): {}", conversationId, e.getMessage());
            return EMPTY_SUGGESTIONS_JSON;
        }
    }

    private Flux<AiChatEvent> emitCharacters(String content, String conversationId) {
        return Flux.fromIterable(splitCharacters(content))
            .delayElements(CHARACTER_STREAM_DELAY)
            .map(character -> new AiChatEvent("message", character, conversationId));
    }

    private List<String> splitCharacters(String content) {
        return content.codePoints()
            .mapToObj(codePoint -> new String(Character.toChars(codePoint)))
            .toList();
    }

    private String buildSystemPrompt(String resumeContentJson, AiChatStyle style) {
        return buildSystemPrompt(resumeContentJson, style, "");
    }

    private String buildSystemPrompt(String resumeContentJson, AiChatStyle style, String knowledgeContext) {
        String persona = STYLE_PERSONAS.getOrDefault(style, NORMAL_PERSONA);
        String prompt = """
            %s%s

            Bound resume content JSON:
            %s
            """.formatted(persona, COMMON_PROMPT_SUFFIX, resumeContentJson);
        if (knowledgeContext != null && !knowledgeContext.isBlank()) {
            prompt += "\n\n" + knowledgeContext;
        }
        return prompt;
    }

    private String serializeSources(KnowledgeChatResult knowledge) {
        try {
            return objectMapper.writeValueAsString(new KnowledgeSourcesPayload(true, knowledge.sources()));
        } catch (RuntimeException e) {
            log.warn("Failed to serialize knowledge sources: {}", e.getMessage());
            return "{\"used\":true,\"sources\":[]}";
        }
    }

    private String streamErrorMessage(Throwable exception) {
        log.error(exception.getLocalizedMessage(), exception);
        if (exception instanceof AppException appException) {
            return appException.getMessage();
        }
        return exception.getMessage() == null ? "AI stream failed" : exception.getMessage();
    }

    private record PreparedChat(
        String resumeId,
        String conversationId,
        long userId,
        AiInvocationRequest invocationRequest,
        KnowledgeChatResult knowledge
    ) {
    }
}
