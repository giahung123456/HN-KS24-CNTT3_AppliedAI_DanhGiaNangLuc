package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BugFix41Test {

    @Autowired
    private MockMvc mvc;

    @Test
    void b1_locTheoSkillChuoiConKhongPhanBietHoaThuong() throws Exception {
        mvc.perform(get("/api/jobs").param("skill", "java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", hasItem(1)))
                .andExpect(jsonPath("$.content[*].id", hasItem(2)))
                .andExpect(jsonPath("$.content[*].status", everyItem(is("OPEN"))));

        mvc.perform(get("/api/jobs").param("skill", "sql"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", hasItem(1)))
                .andExpect(jsonPath("$.content[*].id", hasItem(5)));

        mvc.perform(get("/api/jobs").param("skill", "SPRING BOOT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(1));

        mvc.perform(get("/api/jobs").param("level", "fresher").param("skill", "sql"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(5));
    }

    @Test
    void b2_danhSachTinChiGomTinOpenVaVanXemDuocTinClosedTheoId() throws Exception {
        mvc.perform(get("/api/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.content[*].status", everyItem(is("OPEN"))))
                .andExpect(jsonPath("$.content[*].id", not(hasItem(4))))
                .andExpect(jsonPath("$.content[0].id").value(3))
                .andExpect(jsonPath("$.content[1].id").value(1))
                .andExpect(jsonPath("$.content[2].id").value(2))
                .andExpect(jsonPath("$.content[3].id").value(5));

        mvc.perform(get("/api/jobs").param("skill", "docker"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // GET /api/jobs/{id} vẫn phải trả về tin đã đóng
        mvc.perform(get("/api/jobs/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(4))
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void b3_nopHoSoVaoTinDaDongTraVe409JobClosed() throws Exception {
        mvc.perform(post("/api/jobs/4/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\": \"ungvien.moi@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("JOB_CLOSED"));
    }

    @Test
    void b3_nopHoSoVaoTinOpenThanhCongVaNopTrungTra409AlreadyApplied() throws Exception {
        mvc.perform(post("/api/jobs/1/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\": \"ungvien.moi@example.com\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.jobId").value(1))
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        mvc.perform(post("/api/jobs/1/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\": \"UNGVIEN.MOI@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("ALREADY_APPLIED"));
    }
}

