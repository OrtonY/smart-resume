package com.smartresume.knowledge.service;

import com.smartresume.ai.dto.AiInvocationRequest;
import com.smartresume.ai.memory.AiConversationIdGenerator;
import com.smartresume.ai.memory.AiFeatureType;
import com.smartresume.ai.service.AiChatService;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lightweight per-turn routing for knowledgeMode=AUTO. Uses the user's chat model with a very
 * small JSON-only prompt and a short timeout; any failure falls back to deterministic keyword rules.
 */
@Component
public class KnowledgeTriggerClassifier {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeTriggerClassifier.class);
    private static final int TIMEOUT_SECONDS = 3;
    private static final Pattern KEYWORD_HINT = Pattern.compile(
        "(项目|简历|源码|代码|实现|模块|类|方法|接口|函数|数据库|缓存|架构|设计|部署|配置|依赖|框架|技术选型|难点|优化|性能|并发|事务|消息队列|微服务|前后端|测试|[Pp]ackage|[Cc]lass|[Ff]unction|\\bAPI\\b|\\bSQL\\b|index|query|cache|deploy|config|architecture|implement|module|repository|service|controller|schema|migration|这个|该方案|上面|刚才)",
        Pattern.CASE_INSENSITIVE
    );

    private final AiChatService aiChatService;
    private final JsonMapper jsonMapper;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public KnowledgeTriggerClassifier(AiChatService aiChatService, JsonMapper jsonMapper) {
        this.aiChatService = aiChatService;
        this.jsonMapper = jsonMapper;
    }

    public boolean shouldUse(String resumeId, String message, List<KnowledgeBaseEntity> bases) {
        String baseSummary = bases.stream()
            .map(b -> b.getType() + ":" + b.getName())
            .limit(10)
            .reduce((a, b) -> a + "; " + b)
            .orElse("");
        String systemPrompt = """
            你是一个知识库路由分类器，只输出一个 JSON 对象，不要输出 Markdown 或解释。
            判断用户这一轮消息是否需要参考其已选的项目文档或代码知识库才能回答得更好。
            需要：涉及用户简历/项目的真实事实、实现细节、代码或文档内容、设计取舍、追问上文项目细节。
            不需要：寒暄、通用知识问答、行为面、纯算法题、与用户材料无关的问题。
            可用知识库：%s
            输出格式：{"useKnowledge": true 或 false, "reason": "简短原因"}
            """.formatted(baseSummary);
        try {
            String conversationId = AiConversationIdGenerator.generate(
                resumeId, AiFeatureType.RESUME_KNOWLEDGE_ROUTER
            );
            Future<String> future = executor.submit(() -> aiChatService.call(
                new AiInvocationRequest(systemPrompt, message, conversationId)
            ));
            String raw = future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            Boolean parsed = parseUseKnowledge(raw);
            if (parsed != null) {
                return parsed;
            }
            log.warn("Knowledge trigger classifier returned unparseable output; falling back to keyword rules");
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Knowledge trigger classifier failed ({}); falling back to keyword rules", e.getMessage());
        }
        return keywordFallback(message);
    }

    private Boolean parseUseKnowledge(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.strip();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            JsonNode node = jsonMapper.readTree(text.substring(start, end + 1));
            JsonNode flag = node.get("useKnowledge");
            if (flag != null && flag.isBoolean()) {
                return flag.asBoolean();
            }
            if (flag != null && flag.isString()) {
                return Boolean.parseBoolean(flag.asString());
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        return null;
    }

    public boolean keywordFallback(String message) {
        return message != null && KEYWORD_HINT.matcher(message).find();
    }
}
