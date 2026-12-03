package vn.rikkei.jobmatch.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.rikkei.jobmatch.common.BusinessException;

@Component
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);
    private static final long DEFAULT_RETRY_AFTER_MS = 1000L;
    private static final long MAX_RETRY_AFTER_MS = 3000L;

    private final LlmProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public LlmClient(LlmProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        Duration timeout = Duration.ofSeconds(Math.max(1, properties.getTimeoutSeconds()));
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .build();
    }

    public String chatCompletion(String systemPrompt, String userPrompt) {
        Duration timeout = Duration.ofSeconds(Math.max(1, properties.getTimeoutSeconds()));
        URI endpoint = buildEndpointUri();

        Map<String, Object> payload = Map.of(
                "model", properties.getModel(),
                "temperature", 0.2,
                "response_format", Map.of("type", "json_object"),
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)
                )
        );

        String requestJson;
        try {
            requestJson = objectMapper.writeValueAsString(payload);
        } catch (IOException e) {
            throw unavailable();
        }

        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(timeout)
                .header("Authorization", "Bearer " + properties.getApiKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestJson, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = sendWithRateLimitRetry(request);

        int statusCode = response.statusCode();
        if (statusCode < 200 || statusCode >= 300) {
            log.warn("LLM trả mã lỗi HTTP {}", statusCode);
            throw unavailable();
        }

        try {
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode contentNode = root.path("choices").path(0).path("message").path("content");
            if (contentNode.isMissingNode() || contentNode.isNull() || !contentNode.isTextual()) {
                throw badOutput();
            }
            return contentNode.asText();
        } catch (BusinessException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw badOutput();
        }
    }

    private HttpResponse<String> sendWithRateLimitRetry(HttpRequest request) {
        for (int attempt = 0; attempt < 2; attempt++) {
            HttpResponse<String> response;
            try {
                response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw unavailable();
            } catch (IOException | RuntimeException e) {
                log.warn("Lỗi kết nối hoặc quá thời gian khi gọi LLM: {}", e.getClass().getSimpleName());
                throw unavailable();
            }

            if (response.statusCode() == 429 && attempt == 0) {
                long waitMs = parseRetryAfterMillis(response.headers().firstValue("Retry-After"));
                log.warn("LLM trả 429, chờ {}ms rồi thử lại 1 lần", waitMs);
                if (waitMs > 0) {
                    try {
                        Thread.sleep(waitMs);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw unavailable();
                    }
                }
                continue;
            }
            return response;
        }
        throw unavailable();
    }

    long parseRetryAfterMillis(Optional<String> headerValue) {
        if (headerValue == null || headerValue.isEmpty()) {
            return DEFAULT_RETRY_AFTER_MS;
        }
        String raw = headerValue.get().trim();
        if (raw.isEmpty()) {
            return DEFAULT_RETRY_AFTER_MS;
        }
        // Dạng số giây (vd: "2", "1.5", "0")
        try {
            double seconds = Double.parseDouble(raw);
            if (Double.isNaN(seconds)) {
                return DEFAULT_RETRY_AFTER_MS;
            }
            long ms = Math.round(seconds * 1000.0);
            return clampRetryAfter(ms);
        } catch (NumberFormatException ignored) {
            // Thử parse định dạng HTTP-date (RFC 1123)
        }
        try {
            ZonedDateTime retryAt = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME);
            long ms = Duration.between(Instant.now(), retryAt.toInstant()).toMillis();
            return clampRetryAfter(ms);
        } catch (DateTimeParseException ignored) {
            return DEFAULT_RETRY_AFTER_MS;
        }
    }

    private long clampRetryAfter(long ms) {
        return Math.max(0L, Math.min(MAX_RETRY_AFTER_MS, ms));
    }

    private URI buildEndpointUri() {
        String baseUrl = properties.getBaseUrl();
        if (baseUrl == null || baseUrl.isBlank()) {
            throw unavailable();
        }
        try {
            return URI.create(baseUrl.trim().replaceAll("/+$", "") + "/chat/completions");
        } catch (IllegalArgumentException e) {
            throw unavailable();
        }
    }

    private BusinessException unavailable() {
        return new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE",
                "Dịch vụ AI tạm thời không phản hồi");
    }

    private BusinessException badOutput() {
        return new BusinessException(HttpStatus.BAD_GATEWAY, "AI_BAD_OUTPUT",
                "AI trả kết quả không hợp lệ");
    }
}
