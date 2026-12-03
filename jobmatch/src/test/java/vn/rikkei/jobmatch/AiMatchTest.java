package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import vn.rikkei.jobmatch.ai.CvMatchRequest;

@SpringBootTest
@AutoConfigureMockMvc
class AiMatchTest {

    private static HttpServer fakeLlm;
    private static volatile String replyContent = "{}";
    private static volatile int replyStatus = 200;
    private static final AtomicInteger requestCount = new AtomicInteger(0);
    private static volatile String lastAuthorization;
    private static volatile String lastContentType;
    private static volatile String lastRequestBody;

    @DynamicPropertySource
    static void configureFakeLlm(DynamicPropertyRegistry registry) throws IOException {
        fakeLlm = HttpServer.create(new InetSocketAddress(0), 0);
        ObjectMapper mapper = new ObjectMapper();
        fakeLlm.createContext("/chat/completions", exchange -> {
            requestCount.incrementAndGet();
            lastAuthorization = exchange.getRequestHeaders().getFirst("Authorization");
            lastContentType = exchange.getRequestHeaders().getFirst("Content-Type");
            lastRequestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

            byte[] bodyBytes;
            if (replyStatus == 200) {
                String json = mapper.writeValueAsString(Map.of(
                        "choices", List.of(Map.of(
                                "message", Map.of("role", "assistant", "content", replyContent)
                        ))
                ));
                bodyBytes = json.getBytes(StandardCharsets.UTF_8);
            } else {
                bodyBytes = "{\"error\":\"simulated\"}".getBytes(StandardCharsets.UTF_8);
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
            exchange.sendResponseHeaders(replyStatus, bodyBytes.length);
            exchange.getResponseBody().write(bodyBytes);
            exchange.close();
        });
        fakeLlm.start();

        registry.add("llm.base-url", () -> "http://localhost:" + fakeLlm.getAddress().getPort());
        registry.add("llm.api-key", () -> "test-secret-key");
        registry.add("llm.model", () -> "test-model");
        registry.add("llm.timeout-seconds", () -> 5);
    }

    @AfterAll
    static void stopFakeLlm() {
        if (fakeLlm != null) {
            fakeLlm.stop(0);
        }
    }

    @BeforeEach
    void resetFakeLlm() {
        requestCount.set(0);
        replyStatus = 200;
        replyContent = """
                {
                  "skills": ["Java", "Spring Boot", "SQL"],
                  "level": "FRESHER",
                  "matches": [
                    {"jobId": 1, "score": 88, "reason": "Khớp Java, Spring Boot, SQL"}
                  ]
                }
                """;
        lastAuthorization = null;
        lastContentType = null;
        lastRequestBody = null;
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    private static final String VALID_CV =
            "Sinh viên năm cuối ngành CNTT, thực tập 6 tháng Java Spring Boot, REST API, SQL và Git.";

    @Test
    void f431_cvKhongHopLeTra400ValidationFailedVaKhongGoiLlm() throws Exception {
        // Thiếu cv
        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("cv"));

        // Chỉ có khoảng trắng (dài 60 ký tự)
        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", " ".repeat(60)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("cv"));

        // Quá ngắn (49 ký tự)
        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", "a".repeat(49)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("cv"));

        // Quá dài (6001 ký tự)
        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", "a".repeat(6001)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("cv"));

        assertEquals(0, requestCount.get(), "Đầu vào sai không được gọi LLM");
    }

    @Test
    void f431_limitNgoaiPhamViTra400ValidationFailedVaKhongGoiLlm() throws Exception {
        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", VALID_CV, "limit", 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("limit"));

        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", VALID_CV, "limit", 6))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("limit"));

        assertEquals(0, requestCount.get(), "limit sai không được gọi LLM");
    }

    @Test
    void f432_goiLlmDungChuanPromptVaAnhXaDuLieuTuCsdl() throws Exception {
        assertEquals(3, new CvMatchRequest(VALID_CV, null).effectiveLimit());

        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", VALID_CV, "limit", 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills", hasSize(3)))
                .andExpect(jsonPath("$.skills[0]").value("Java"))
                .andExpect(jsonPath("$.level").value("FRESHER"))
                .andExpect(jsonPath("$.matches", hasSize(1)))
                .andExpect(jsonPath("$.matches[0].jobId").value(1))
                .andExpect(jsonPath("$.matches[0].title").value("Thực tập sinh Java"))
                .andExpect(jsonPath("$.matches[0].company").value("Rikkei Soft"))
                .andExpect(jsonPath("$.matches[0].score").value(88))
                .andExpect(jsonPath("$.matches[0].reason").value("Khớp Java, Spring Boot, SQL"))
                .andExpect(jsonPath("$.model").value("test-model"));

        assertEquals(1, requestCount.get());
        assertEquals("Bearer test-secret-key", lastAuthorization);
        assertEquals("application/json", lastContentType);

        JsonNode sent = objectMapper.readTree(lastRequestBody);
        assertEquals("test-model", sent.path("model").asText());
        assertEquals("json_object", sent.path("response_format").path("type").asText());
        assertEquals(2, sent.path("messages").size());
        assertEquals("system", sent.path("messages").get(0).path("role").asText());
        assertEquals("user", sent.path("messages").get(1).path("role").asText());

        String systemPrompt = sent.path("messages").get(0).path("content").asText();
        String userPrompt = sent.path("messages").get(1).path("content").asText();

        // System chứa danh sách tin OPEN từ CSDL
        assertTrue(systemPrompt.contains("Thực tập sinh Java"));
        assertTrue(systemPrompt.contains("Fresher Frontend React"));
        assertTrue(systemPrompt.contains("Junior Backend Node.js"));
        assertTrue(systemPrompt.contains("Fresher Data Analyst"));
        assertTrue(systemPrompt.contains("JSON"));

        // System KHÔNG chứa tin CLOSED và KHÔNG chứa nội dung CV người dùng
        assertFalse(systemPrompt.contains("Middle DevOps"));
        assertFalse(systemPrompt.contains("Kubernetes"));
        assertFalse(systemPrompt.contains(VALID_CV));

        // Nội dung CV người dùng chỉ nằm trong tin user
        assertTrue(userPrompt.contains(VALID_CV));
    }

    @Test
    void f433_lamSachSkillsLevelVaMatchesBoIdBiaClosedTrungLapVaCatLimit() throws Exception {
        // Tạo 25 skills (gồm trùng hoa/thường, khoảng trắng, mục rỗng) để kiểm tra cắt tối đa 20
        StringBuilder skillsJson = new StringBuilder("[");
        skillsJson.append("\"  Java  \", \"\", \"   \", \"java\", \"JAVA\", \"Spring Boot\", \"spring boot\"");
        for (int i = 1; i <= 22; i++) {
            skillsJson.append(", \"Skill").append(i).append("\"");
        }
        skillsJson.append("]");

        replyContent = """
                {
                  "skills": %s,
                  "level": "  fresher ",
                  "matches": [
                    {"jobId": 99999, "score": 99, "reason": "ID bịa"},
                    {"jobId": 4, "score": 95, "reason": "Tin đã đóng CLOSED"},
                    {"jobId": 5, "title": "Tiêu đề bịa", "company": "Công ty bịa", "score": 85.4, "reason": "  Khớp SQL  "},
                    {"jobId": 2, "score": 84.6, "reason": "Khớp Frontend"},
                    {"jobId": 1, "score": 150.7, "reason": "Rất khớp Java"},
                    {"jobId": 1, "score": 10, "reason": "Bản trùng lặp phải bỏ"},
                    {"jobId": 3, "score": -20.5, "reason": "Điểm âm kẹp về 0"}
                  ]
                }
                """.formatted(skillsJson.toString());

        // Không truyền limit -> mặc định 3; thứ tự sau sort: job1(100), job2(85), job5(85), [bị cắt: job3(0)]
        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", VALID_CV))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills", hasSize(20)))
                .andExpect(jsonPath("$.skills[0]").value("Java"))
                .andExpect(jsonPath("$.skills[1]").value("Spring Boot"))
                .andExpect(jsonPath("$.skills[2]").value("Skill1"))
                .andExpect(jsonPath("$.level").value("FRESHER"))
                .andExpect(jsonPath("$.matches", hasSize(3)))
                .andExpect(jsonPath("$.matches[0].jobId").value(1))
                .andExpect(jsonPath("$.matches[0].title").value("Thực tập sinh Java"))
                .andExpect(jsonPath("$.matches[0].company").value("Rikkei Soft"))
                .andExpect(jsonPath("$.matches[0].score").value(100))
                .andExpect(jsonPath("$.matches[0].reason").value("Rất khớp Java"))
                .andExpect(jsonPath("$.matches[1].jobId").value(2))
                .andExpect(jsonPath("$.matches[1].score").value(85))
                .andExpect(jsonPath("$.matches[2].jobId").value(5))
                .andExpect(jsonPath("$.matches[2].title").value("Fresher Data Analyst"))
                .andExpect(jsonPath("$.matches[2].company").value("Insight Co"))
                .andExpect(jsonPath("$.matches[2].score").value(85))
                .andExpect(jsonPath("$.matches[2].reason").value("Khớp SQL"))
                .andExpect(jsonPath("$.model").value("test-model"));
    }

    @Test
    void f433_levelNgoaiDanhSachTraNullVaKhongCoTinHopLeTraMatchesRong() throws Exception {
        replyContent = """
                {
                  "skills": ["Docker", "docker"],
                  "level": "SENIOR_ARCHITECT",
                  "matches": [
                    {"jobId": 99999, "score": 90, "reason": "Không tồn tại"},
                    {"jobId": 4, "score": 80, "reason": "Tin đã CLOSED"}
                  ]
                }
                """;

        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", VALID_CV, "limit", 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills", hasSize(1)))
                .andExpect(jsonPath("$.skills[0]").value("Docker"))
                .andExpect(jsonPath("$.level").value(nullValue()))
                .andExpect(jsonPath("$.matches", hasSize(0)))
                .andExpect(jsonPath("$.model").value("test-model"));
    }
}
