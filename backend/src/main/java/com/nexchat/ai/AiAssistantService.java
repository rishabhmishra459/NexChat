package com.nexchat.ai;

import com.nexchat.common.exception.ApiException;
import com.nexchat.conversations.ConversationMemberRepository;
import com.nexchat.messages.Message;
import com.nexchat.messages.MessageController;
import com.nexchat.messages.MessageRepository;
import com.nexchat.security.RateLimitService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Service
public class AiAssistantService {

    private static final Logger log = LoggerFactory.getLogger(AiAssistantService.class);

    private final ChatClient chatClient;
    private final AiUsageRecordRepository usageRepository;
    private final ConversationMemberRepository memberRepository;
    private final MessageRepository messageRepository;
    private final MessageController messageController;
    private final RateLimitService rateLimitService;
    private final String apiKey;
    private final String baseUrl;
    private final String modelName;
    private final long dailyLimit;

    public AiAssistantService(
            @Autowired(required = false) ChatClient.Builder chatClientBuilder,
            AiUsageRecordRepository usageRepository,
            ConversationMemberRepository memberRepository,
            MessageRepository messageRepository,
            MessageController messageController,
            RateLimitService rateLimitService,
            @Value("${spring.ai.openai.api-key:disabled}") String apiKey,
            @Value("${spring.ai.openai.base-url:https://api.openai.com}") String baseUrl,
            @Value("${spring.ai.openai.chat.options.model:gpt-4o-mini}") String modelName,
            @Value("${nexchat.ai.daily-user-limit:100}") long dailyLimit
    ) {
        this.chatClient = chatClientBuilder != null ? chatClientBuilder.build() : null;
        this.usageRepository = usageRepository;
        this.memberRepository = memberRepository;
        this.messageRepository = messageRepository;
        this.messageController = messageController;
        this.rateLimitService = rateLimitService;
        this.apiKey = apiKey != null ? apiKey.trim() : "disabled";
        this.baseUrl = baseUrl != null ? baseUrl.trim() : "";
        this.modelName = modelName != null ? modelName.trim() : "gpt-4o-mini";
        this.dailyLimit = dailyLimit;
    }

    public record AiTextResult(String output, boolean aiGenerated, String model, long latencyMs) {}

    public String getModelName() {
        return modelName;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public long getDailyUsed(UUID userId) {
        return usageRepository.countByUserIdAndCreatedAtAfter(userId, Instant.now().minus(24, ChronoUnit.HOURS));
    }

    public long getDailyLimit() {
        return dailyLimit;
    }

    public boolean isConfigured() {
        return chatClient != null && apiKey != null && !apiKey.isBlank()
                && !"disabled".equalsIgnoreCase(apiKey) && !"test-disabled".equalsIgnoreCase(apiKey);
    }

    public AiTextResult chat(UUID userId, UUID conversationId, String prompt) {
        enforceLimits(userId);
        ensureConfigured();
        if (conversationId != null && !memberRepository.existsByIdConversationIdAndIdUserId(conversationId, userId)) {
            throw ApiException.forbidden("FORBIDDEN_CONVERSATION", "Access denied to conversation");
        }

        long start = System.currentTimeMillis();
        try {
            List<org.springframework.ai.chat.messages.Message> history = new ArrayList<>();
            if (conversationId != null) {
                List<Message> recent = new ArrayList<>(
                        messageRepository.findTop20ByConversationIdAndDeletedFalseOrderByCreatedAtDesc(conversationId));
                Collections.reverse(recent);
                for (Message m : recent) {
                    if (m.getContent() == null || m.getContent().isBlank()) continue;
                    if (m.isAiGenerated()) {
                        history.add(new AssistantMessage(m.getContent()));
                    } else {
                        history.add(new UserMessage(m.getContent()));
                    }
                }
                messageController.createAndBroadcast(conversationId, userId, prompt, null, "TEXT", false);
            }

            String reply = chatClient.prompt()
                    .system("You are NexChat AI, a helpful, concise, and accurate assistant.")
                    .messages(history)
                    .user(prompt)
                    .call()
                    .content();

            if (conversationId != null) {
                messageController.createAndBroadcast(conversationId, null, reply, null, "AI", true);
            }

            long latency = System.currentTimeMillis() - start;
            usageRepository.save(new AiUsageRecord(userId, "CHAT", modelName, latency, true, null));
            return new AiTextResult(reply, true, modelName, latency);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            long latency = System.currentTimeMillis() - start;
            usageRepository.save(new AiUsageRecord(userId, "CHAT", modelName, latency, false, "PROVIDER_ERROR"));
            log.error("AI provider error during chat (model={}): {}", modelName, ex.getMessage(), ex);
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_ERROR", buildSafeProviderMessage(ex));
        }
    }

    public SseEmitter streamChat(UUID userId, UUID conversationId, String prompt) {
        enforceLimits(userId);
        ensureConfigured();
        if (conversationId != null && !memberRepository.existsByIdConversationIdAndIdUserId(conversationId, userId)) {
            throw ApiException.forbidden("FORBIDDEN_CONVERSATION", "Access denied to conversation");
        }

        SseEmitter emitter = new SseEmitter(120_000L);
        long start = System.currentTimeMillis();

        CompletableFuture.runAsync(() -> {
            StringBuilder full = new StringBuilder();
            try {
                if (conversationId != null) {
                    messageController.createAndBroadcast(conversationId, userId, prompt, null, "TEXT", false);
                }

                chatClient.prompt()
                        .system("You are NexChat AI, a helpful, concise, and accurate assistant.")
                        .user(prompt)
                        .stream()
                        .content()
                        .doOnNext(chunk -> {
                            full.append(chunk);
                            try {
                                emitter.send(SseEmitter.event().name("chunk").data(chunk));
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        })
                        .blockLast(Duration.ofSeconds(90));

                if (conversationId != null && full.length() > 0) {
                    messageController.createAndBroadcast(conversationId, null, full.toString(), null, "AI", true);
                }
                emitter.send(SseEmitter.event().name("done").data("{\"aiGenerated\":true}"));
                emitter.complete();
                usageRepository.save(new AiUsageRecord(userId, "CHAT_STREAM", modelName,
                        System.currentTimeMillis() - start, true, null));
            } catch (Exception ex) {
                log.error("AI streaming error", ex);
                usageRepository.save(new AiUsageRecord(userId, "CHAT_STREAM", modelName,
                        System.currentTimeMillis() - start, false, "STREAM_ERROR"));
                try {
                    emitter.send(SseEmitter.event().name("error").data("AI provider stream failed"));
                } catch (Exception ignored) {}
                emitter.completeWithError(ex);
            }
        });

        return emitter;
    }

    public AiTextResult transform(UUID userId, String feature, String systemInstruction, String text) {
        enforceLimits(userId);
        ensureConfigured();
        long start = System.currentTimeMillis();
        try {
            String output = chatClient.prompt()
                    .system(systemInstruction)
                    .user(text)
                    .call()
                    .content();
            long latency = System.currentTimeMillis() - start;
            usageRepository.save(new AiUsageRecord(userId, feature, modelName, latency, true, null));
            return new AiTextResult(output, true, modelName, latency);
        } catch (Exception ex) {
            long latency = System.currentTimeMillis() - start;
            usageRepository.save(new AiUsageRecord(userId, feature, modelName, latency, false, "PROVIDER_ERROR"));
            log.error("AI provider error for feature {} (model={}): {}", feature, modelName, ex.getMessage(), ex);
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_ERROR", buildSafeProviderMessage(ex));
        }
    }

    private String buildSafeProviderMessage(Exception ex) {
        String raw = String.valueOf(ex.getMessage());
        if (ex.getCause() != null && ex.getCause().getMessage() != null) {
            raw += " " + ex.getCause().getMessage();
        }
        String lower = raw.toLowerCase();
        if (lower.contains("401") || lower.contains("invalid_api_key") || lower.contains("unauthorized") || lower.contains("incorrect api key")) {
            return "AI API key is invalid (401). Please check AI_PROVIDER_API_KEY in Render Environment.";
        }
        if (lower.contains("429") || lower.contains("insufficient_quota") || lower.contains("quota") || lower.contains("rate limit")) {
            return "AI provider quota exceeded or rate-limited (429). OpenAI free accounts have $0 API credit — use a free Groq API key (https://console.groq.com) or add billing credits.";
        }
        if (lower.contains("404") || lower.contains("model_not_found") || lower.contains("does not exist")) {
            return "AI model or base URL not found (404). Active AI_BASE_URL=" + baseUrl + ", AI_MODEL=" + modelName + " (remove any trailing /v1 from AI_BASE_URL).";
        }
        if (lower.contains("timeout") || lower.contains("timed out")) {
            return "AI provider request timed out. Please try again.";
        }
        return "AI provider error. Check Render Logs for details (model: " + modelName + ").";
    }

    private void enforceLimits(UUID userId) {
        rateLimitService.checkLimit("ai:" + userId, 20, Duration.ofMinutes(1));
        if (getDailyUsed(userId) >= dailyLimit) {
            throw ApiException.tooManyRequests("AI_DAILY_LIMIT", "Daily AI usage limit reached");
        }
    }

    private void ensureConfigured() {
        if (!isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_NOT_CONFIGURED",
                    "AI provider is not configured on the server. Set AI_PROVIDER_API_KEY to enable live AI features.");
        }
    }
}
