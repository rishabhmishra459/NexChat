package com.nexchat.attachments;

import com.nexchat.common.exception.ApiException;
import com.nexchat.conversations.ConversationMemberRepository;
import com.nexchat.security.UserPrincipal;
import org.apache.tika.Tika;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/attachments")
public class AttachmentController {

    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "image/png", "image/jpeg", "image/webp", "image/gif",
            "application/pdf", "text/plain",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    );

    private static final Set<String> IMAGE_MIME_TYPES = Set.of(
            "image/png", "image/jpeg", "image/webp", "image/gif"
    );

    private static final long AVATAR_MAX_BYTES = 5L * 1024L * 1024L;

    private final AttachmentRepository repository;
    private final ConversationMemberRepository memberRepository;
    private final Path storageDir;
    private final long maxSizeBytes;
    private final String signingSecret;
    private final Tika tika = new Tika();

    public AttachmentController(
            AttachmentRepository repository,
            ConversationMemberRepository memberRepository,
            @Value("${nexchat.storage.dir:./data/uploads}") String storageDir,
            @Value("${nexchat.storage.max-size-bytes:20971520}") long maxSizeBytes,
            @Value("${nexchat.storage.signing-secret}") String signingSecret
    ) {
        this.repository = repository;
        this.memberRepository = memberRepository;
        this.storageDir = Paths.get(storageDir).toAbsolutePath().normalize();
        this.maxSizeBytes = maxSizeBytes;
        this.signingSecret = signingSecret;
    }

    public record AttachmentDto(
            UUID id, UUID conversationId, String originalName, String contentType,
            long sizeBytes, String signedDownloadUrl, Instant createdAt
    ) {}

    @PostMapping("/upload")
    public ResponseEntity<AttachmentDto> upload(
            @RequestParam UUID conversationId,
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal UserPrincipal principal
    ) throws IOException {
        if (!memberRepository.existsByIdConversationIdAndIdUserId(conversationId, principal.getId())) {
            throw ApiException.forbidden("FORBIDDEN_CONVERSATION", "Access denied to conversation");
        }
        if (file.isEmpty()) {
            throw ApiException.badRequest("EMPTY_FILE", "Uploaded file is empty");
        }
        if (file.getSize() > maxSizeBytes) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "File exceeds max allowed size");
        }

        byte[] bytes = file.getBytes();
        String detectedMime = tika.detect(bytes);
        if (!ALLOWED_MIME_TYPES.contains(detectedMime)) {
            throw ApiException.badRequest("UNSUPPORTED_FILE_TYPE", "File type not allowed: " + detectedMime);
        }

        Files.createDirectories(storageDir);
        String storedName = UUID.randomUUID() + extensionFor(detectedMime);
        Path target = storageDir.resolve(storedName).normalize();
        if (!target.startsWith(storageDir)) {
            throw ApiException.badRequest("INVALID_PATH", "Invalid storage path");
        }
        Files.write(target, bytes);

        Attachment att = new Attachment();
        att.setConversationId(conversationId);
        att.setUploaderId(principal.getId());
        att.setOriginalName(sanitizeFilename(file.getOriginalFilename()));
        att.setStoredName(storedName);
        att.setContentType(detectedMime);
        att.setSizeBytes(bytes.length);
        att.setSha256Hash(sha256(bytes));
        att = repository.save(att);

        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(att));
    }

    @GetMapping("/conversation/{conversationId}")
    public ResponseEntity<List<AttachmentDto>> listByConversation(
            @PathVariable UUID conversationId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (!memberRepository.existsByIdConversationIdAndIdUserId(conversationId, principal.getId())) {
            throw ApiException.forbidden("FORBIDDEN_CONVERSATION", "Access denied to conversation");
        }
        return ResponseEntity.ok(repository.findByConversationIdOrderByCreatedAtDesc(conversationId)
                .stream().map(this::toDto).toList());
    }

    @PostMapping("/avatar")
    public ResponseEntity<java.util.Map<String, String>> uploadAvatar(
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal UserPrincipal principal
    ) throws IOException {
        if (file.isEmpty()) {
            throw ApiException.badRequest("EMPTY_FILE", "Please select an image");
        }
        if (file.getSize() > AVATAR_MAX_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "Profile picture must be under 5 MB");
        }
        byte[] bytes = file.getBytes();
        String detectedMime = tika.detect(bytes);
        if (!IMAGE_MIME_TYPES.contains(detectedMime)) {
            throw ApiException.badRequest("UNSUPPORTED_FILE_TYPE", "Only PNG, JPEG, WebP, or GIF images are allowed");
        }
        Path avatarDir = storageDir.resolve("avatars").normalize();
        Files.createDirectories(avatarDir);
        String filename = principal.getId() + "-" + UUID.randomUUID() + extensionFor(detectedMime);
        Path target = avatarDir.resolve(filename).normalize();
        if (!target.startsWith(avatarDir)) {
            throw ApiException.badRequest("INVALID_PATH", "Invalid storage path");
        }
        Files.write(target, bytes);
        String avatarUrl = "/api/v1/attachments/avatars/" + filename;
        return ResponseEntity.status(HttpStatus.CREATED).body(java.util.Map.of("avatarUrl", avatarUrl));
    }

    @GetMapping("/avatars/{filename}")
    public ResponseEntity<Resource> getAvatar(@PathVariable String filename) throws IOException {
        String safeName = sanitizeFilename(filename);
        Path avatarDir = storageDir.resolve("avatars").normalize();
        Path filePath = avatarDir.resolve(safeName).normalize();
        if (!filePath.startsWith(avatarDir) || !Files.exists(filePath)) {
            throw ApiException.notFound("NOT_FOUND", "Avatar not found");
        }
        String mime = tika.detect(filePath);
        Resource resource = new UrlResource(filePath.toUri());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(mime))
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=86400")
                .header("X-Content-Type-Options", "nosniff")
                .body(resource);
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(
            @PathVariable UUID id,
            @RequestParam long expires,
            @RequestParam String sig
    ) throws IOException {
        if (Instant.now().getEpochSecond() > expires) {
            throw ApiException.forbidden("LINK_EXPIRED", "Signed download link has expired");
        }
        String expected = sign(id, expires);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), sig.getBytes(StandardCharsets.UTF_8))) {
            throw ApiException.forbidden("INVALID_SIGNATURE", "Invalid download signature");
        }

        Attachment att = repository.findById(id)
                .orElseThrow(() -> ApiException.notFound("NOT_FOUND", "Attachment not found"));
        Path filePath = storageDir.resolve(att.getStoredName()).normalize();
        if (!filePath.startsWith(storageDir) || !Files.exists(filePath)) {
            throw ApiException.notFound("FILE_MISSING", "File is unavailable");
        }
        Resource resource = new UrlResource(filePath.toUri());
        boolean isImage = IMAGE_MIME_TYPES.contains(att.getContentType());
        String disposition = isImage
                ? "inline; filename=\"" + att.getOriginalName() + "\""
                : "attachment; filename=\"" + att.getOriginalName() + "\"";
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(att.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .header("X-Content-Type-Options", "nosniff")
                .body(resource);
    }

    private AttachmentDto toDto(Attachment a) {
        long expires = Instant.now().plusSeconds(604800).getEpochSecond();
        String url = "/api/v1/attachments/" + a.getId() + "/download?expires=" + expires + "&sig=" + sign(a.getId(), expires);
        return new AttachmentDto(a.getId(), a.getConversationId(), a.getOriginalName(), a.getContentType(),
                a.getSizeBytes(), url, a.getCreatedAt());
    }

    private String sign(UUID id, long expires) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal((id + ":" + expires).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign attachment URL", e);
        }
    }

    private String sanitizeFilename(String name) {
        if (name == null || name.isBlank()) return "file";
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private String extensionFor(String mime) {
        return switch (mime) {
            case "image/png" -> ".png";
            case "image/jpeg" -> ".jpg";
            case "image/webp" -> ".webp";
            case "image/gif" -> ".gif";
            case "application/pdf" -> ".pdf";
            case "text/plain" -> ".txt";
            default -> ".bin";
        };
    }

    private String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
