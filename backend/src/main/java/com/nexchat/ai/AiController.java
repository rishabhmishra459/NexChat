package com.nexchat.ai;

import com.nexchat.conversations.ConversationMemberRepository;
import com.nexchat.common.exception.ApiException;
import com.nexchat.messages.Message;
import com.nexchat.messages.MessageRepository;
import com.nexchat.security.UserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/ai")
public class AiController {

    private final AiAssistantService aiService;
    private final ConversationMemberRepository memberRepository;
    private final MessageRepository messageRepository;

    public AiController(AiAssistantService aiService, ConversationMemberRepository memberRepository,
                        MessageRepository messageRepository) {
        this.aiService = aiService;
        this.memberRepository = memberRepository;
        this.messageRepository = messageRepository;
    }

    public record ChatRequest(UUID conversationId, @NotBlank @Size(max = 6000) String prompt) {}
    public record TextRequest(@NotBlank @Size(max = 8000) String text) {}
    public record TranslateRequest(@NotBlank @Size(max = 8000) String text, @NotBlank @Size(max = 60) String targetLanguage) {}
    public record RewriteRequest(@NotBlank @Size(max = 8000) String text, @Size(max = 40) String tone) {}
    public record DocQaRequest(@NotBlank @Size(max = 20000) String documentText, @NotBlank @Size(max = 2000) String question) {}

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> status(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(Map.of(
                "configured", aiService.isConfigured(),
                "model", aiService.getModelName(),
                "baseUrl", aiService.getBaseUrl(),
                "usedToday", aiService.getDailyUsed(principal.getId()),
                "dailyLimit", aiService.getDailyLimit()
        ));
    }

    @PostMapping("/chat")
    public ResponseEntity<AiAssistantService.AiTextResult> chat(
            @Valid @RequestBody ChatRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(aiService.chat(principal.getId(), req.conversationId(), req.prompt()));
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamChat(
            @Valid @RequestBody ChatRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return aiService.streamChat(principal.getId(), req.conversationId(), req.prompt());
    }

    @PostMapping("/summarize/{conversationId}")
    public ResponseEntity<AiAssistantService.AiTextResult> summarize(
            @PathVariable UUID conversationId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (!memberRepository.existsByIdConversationIdAndIdUserId(conversationId, principal.getId())) {
            throw ApiException.forbidden("FORBIDDEN_CONVERSATION", "Access denied to conversation");
        }
        List<Message> recent = new java.util.ArrayList<>(
                messageRepository.findTop20ByConversationIdAndDeletedFalseOrderByCreatedAtDesc(conversationId));
        Collections.reverse(recent);
        String transcript = recent.stream()
                .map(m -> (m.isAiGenerated() ? "AI: " : "User: ") + m.getContent())
                .collect(Collectors.joining("\n"));
        if (transcript.isBlank()) {
            throw ApiException.badRequest("EMPTY_CONVERSATION", "No messages to summarize");
        }
        return ResponseEntity.ok(aiService.transform(principal.getId(), "SUMMARIZE",
                "Summarize this chat conversation clearly in bullet points highlighting key decisions and next steps.",
                transcript));
    }

    @PostMapping("/translate")
    public ResponseEntity<AiAssistantService.AiTextResult> translate(
            @Valid @RequestBody TranslateRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(aiService.transform(principal.getId(), "TRANSLATE",
                "Translate the user's text accurately into " + req.targetLanguage() + ". Return only the translation.",
                req.text()));
    }

    @PostMapping("/grammar")
    public ResponseEntity<AiAssistantService.AiTextResult> grammar(
            @Valid @RequestBody TextRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(aiService.transform(principal.getId(), "GRAMMAR",
                "Correct grammar, spelling, and punctuation while preserving the original meaning. Return only the corrected text.",
                req.text()));
    }

    @PostMapping("/rewrite")
    public ResponseEntity<AiAssistantService.AiTextResult> rewrite(
            @Valid @RequestBody RewriteRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        String tone = (req.tone() != null && !req.tone().isBlank()) ? req.tone() : "professional";
        return ResponseEntity.ok(aiService.transform(principal.getId(), "REWRITE",
                "Rewrite the user's message in a clear, " + tone + " tone. Return only the rewritten message.",
                req.text()));
    }

    @PostMapping("/reply-suggestions")
    public ResponseEntity<AiAssistantService.AiTextResult> replySuggestions(
            @Valid @RequestBody TextRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(aiService.transform(principal.getId(), "REPLY_SUGGEST",
                "Suggest 3 short, natural reply options to the provided message, each on a new line without numbering.",
                req.text()));
    }

    @PostMapping("/doc-qa")
    public ResponseEntity<AiAssistantService.AiTextResult> docQa(
            @Valid @RequestBody DocQaRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        String payload = "Document:\n" + req.documentText() + "\n\nQuestion:\n" + req.question();
        return ResponseEntity.ok(aiService.transform(principal.getId(), "DOC_QA",
                "Answer the question strictly using the provided document. If the answer is not in the document, say so.",
                payload));
    }
}
