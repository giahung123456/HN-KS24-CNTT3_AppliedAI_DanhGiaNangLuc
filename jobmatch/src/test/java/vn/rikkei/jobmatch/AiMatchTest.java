package vn.rikkei.jobmatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import vn.rikkei.jobmatch.ai.CvMatchRequest;

@SpringBootTest
@AutoConfigureMockMvc
class AiMatchTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    private static final String VALID_CV =
            "Sinh viên năm cuối ngành CNTT, thực tập 6 tháng Java Spring Boot, REST API, SQL và Git.";

    @Test
    void f431_cvKhongHopLeTra400ValidationFailed() throws Exception {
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
    }

    @Test
    void f431_limitNgoaiPhamViTra400ValidationFailed() throws Exception {
        // limit = 0
        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", VALID_CV, "limit", 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("limit"));

        // limit = 6
        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", VALID_CV, "limit", 6))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("limit"));
    }

    @Test
    void f431_dauVaoHopLeVaMacDinhLimitBang3() throws Exception {
        assertEquals(3, new CvMatchRequest(VALID_CV, null).effectiveLimit());
        assertEquals(2, new CvMatchRequest(VALID_CV, 2).effectiveLimit());

        // Biên dưới 50 ký tự, không truyền limit
        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", "a".repeat(50)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills").isArray())
                .andExpect(jsonPath("$.matches").isArray())
                .andExpect(jsonPath("$.model").isNotEmpty());

        // Biên trên 6000 ký tự, limit = 5
        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cv", "a".repeat(6000), "limit", 5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills").isArray())
                .andExpect(jsonPath("$.matches").isArray())
                .andExpect(jsonPath("$.model").isNotEmpty());
    }
}

