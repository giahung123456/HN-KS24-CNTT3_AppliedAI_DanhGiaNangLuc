package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.jobmatch.application.ApplicationRepository;
import vn.rikkei.jobmatch.application.JobApplication;
import vn.rikkei.jobmatch.job.Job;
import vn.rikkei.jobmatch.job.JobRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Feature42Test {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void f421_chuyenTrangThaiHopLeVaHiredTuDongDongTin() throws Exception {
        // SUBMITTED -> REVIEWING (job vẫn OPEN)
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REVIEWING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.jobId").value(1))
                .andExpect(jsonPath("$.jobTitle").value("Thực tập sinh Java"))
                .andExpect(jsonPath("$.candidateEmail").value("an.nguyen@example.com"))
                .andExpect(jsonPath("$.status").value("REVIEWING"))
                .andExpect(jsonPath("$.appliedAt").isNotEmpty());

        mvc.perform(get("/api/jobs/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));

        // REVIEWING -> HIRED (tự đóng job 1)
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"HIRED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("HIRED"));

        // Đẩy xuống DB và xoá L1 cache để chắc chắn trạng thái CLOSED đã được lưu thật
        entityManager.flush();
        entityManager.clear();

        mvc.perform(get("/api/jobs/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        // Sau khi job tự đóng, ứng viên khác nộp vào phải trả 409 JOB_CLOSED
        mvc.perform(post("/api/jobs/1/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\": \"sau.khi.hired@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("JOB_CLOSED"));
    }

    @Test
    void f421_chuyenSangRejectedTuSubmittedVaReviewingKhongDongTin() throws Exception {
        // SUBMITTED -> REJECTED
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REJECTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        mvc.perform(get("/api/jobs/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));

        // REVIEWING -> REJECTED
        mvc.perform(patch("/api/applications/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REJECTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        mvc.perform(get("/api/jobs/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void f421_buocChuyenKhongHopLeTra409InvalidTransition() throws Exception {
        // SUBMITTED -> HIRED (nhảy cóc)
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"HIRED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));

        // SUBMITTED -> SUBMITTED (giữ nguyên)
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"SUBMITTED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));

        // REVIEWING -> SUBMITTED (quay ngược)
        mvc.perform(patch("/api/applications/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"SUBMITTED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));

        // REVIEWING -> HIRED rồi thử chuyển tiếp từ HIRED -> REJECTED
        mvc.perform(patch("/api/applications/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"HIRED\"}"))
                .andExpect(status().isOk());

        mvc.perform(patch("/api/applications/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REJECTED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));

        // SUBMITTED -> REJECTED rồi thử chuyển từ REJECTED -> REVIEWING
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REJECTED\"}"))
                .andExpect(status().isOk());

        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REVIEWING\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));
    }

    @Test
    void f421_validationLoiTra400VaKhongCoHoSoTra404() throws Exception {
        // Giá trị lạ
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"APPROVED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("status"));

        // Chữ thường không hợp lệ
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"reviewing\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        // Thiếu status
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        // JSON hỏng -> 400 BAD_REQUEST
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        // Không tìm thấy hồ sơ
        mvc.perform(patch("/api/applications/9999/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REVIEWING\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void f422_layHoSoCuaTinSapTheoAppliedAtVaLocStatus() throws Exception {
        // Job 2 có 2 hồ sơ: id=2 (-50h, REVIEWING) trước, id=3 (-10h, SUBMITTED) sau
        mvc.perform(get("/api/jobs/2/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(2))
                .andExpect(jsonPath("$[0].status").value("REVIEWING"))
                .andExpect(jsonPath("$[1].id").value(3))
                .andExpect(jsonPath("$[1].status").value("SUBMITTED"));

        // status rỗng coi như không lọc
        mvc.perform(get("/api/jobs/2/applications").param("status", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        // Lọc theo status
        mvc.perform(get("/api/jobs/2/applications").param("status", "SUBMITTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(3));

        mvc.perform(get("/api/jobs/2/applications").param("status", "REVIEWING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(2));

        mvc.perform(get("/api/jobs/2/applications").param("status", "HIRED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void f422_appliedAtBangNhauSapTheoIdTangDan() throws Exception {
        Job job3 = jobRepository.findById(3L).orElseThrow();
        LocalDateTime sameTime = LocalDateTime.of(2026, 1, 15, 10, 0, 0);

        JobApplication first = new JobApplication();
        first.setJob(job3);
        first.setCandidateEmail("first@example.com");
        first.setStatus("SUBMITTED");
        first.setAppliedAt(sameTime);
        first = applicationRepository.save(first);

        JobApplication second = new JobApplication();
        second.setJob(job3);
        second.setCandidateEmail("second@example.com");
        second.setStatus("SUBMITTED");
        second.setAppliedAt(sameTime);
        second = applicationRepository.save(second);

        mvc.perform(get("/api/jobs/3/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(first.getId()))
                .andExpect(jsonPath("$[1].id").value(second.getId()));
    }

    @Test
    void f422_tinChuaCoHoSoTraMangRongTinKhongCoTra404StatusLaTra400() throws Exception {
        // Tin OPEN chưa có hồ sơ
        mvc.perform(get("/api/jobs/3/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // Tin CLOSED chưa có hồ sơ vẫn trả 200 với mảng rỗng
        mvc.perform(get("/api/jobs/4/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // Tin không tồn tại -> 404 NOT_FOUND
        mvc.perform(get("/api/jobs/9999/applications"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // Status lạ -> 400 BAD_REQUEST
        mvc.perform(get("/api/jobs/2/applications").param("status", "UNKNOWN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void f423_thongKeTheoCapDoDungThuTuVaSoLieu() throws Exception {
        mvc.perform(get("/api/jobs/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.byLevel", hasSize(4)))
                .andExpect(jsonPath("$.byLevel[0].level").value("INTERN"))
                .andExpect(jsonPath("$.byLevel[0].openJobs").value(1))
                .andExpect(jsonPath("$.byLevel[0].applications").value(1))
                .andExpect(jsonPath("$.byLevel[1].level").value("FRESHER"))
                .andExpect(jsonPath("$.byLevel[1].openJobs").value(2))
                .andExpect(jsonPath("$.byLevel[1].applications").value(2))
                .andExpect(jsonPath("$.byLevel[2].level").value("JUNIOR"))
                .andExpect(jsonPath("$.byLevel[2].openJobs").value(1))
                .andExpect(jsonPath("$.byLevel[2].applications").value(0))
                .andExpect(jsonPath("$.byLevel[3].level").value("MIDDLE"))
                .andExpect(jsonPath("$.byLevel[3].openJobs").value(0))
                .andExpect(jsonPath("$.byLevel[3].applications").value(0));
    }

    @Test
    void f423_thongKeTinhCaHoSoCuaTinDaDongVaMoiTrangThaiHoSo() throws Exception {
        // Chuyển hồ sơ 1 (job 1 INTERN) sang HIRED -> job 1 thành CLOSED
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REVIEWING\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"HIRED\"}"))
                .andExpect(status().isOk());

        // Thêm 1 hồ sơ REJECTED thuộc job 4 (MIDDLE, CLOSED)
        Job job4 = jobRepository.findById(4L).orElseThrow();
        JobApplication closedJobApp = new JobApplication();
        closedJobApp.setJob(job4);
        closedJobApp.setCandidateEmail("middle.closed@example.com");
        closedJobApp.setStatus("REJECTED");
        closedJobApp.setAppliedAt(LocalDateTime.of(2026, 1, 10, 9, 0, 0));
        applicationRepository.save(closedJobApp);

        mvc.perform(get("/api/jobs/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.byLevel[0].level").value("INTERN"))
                .andExpect(jsonPath("$.byLevel[0].openJobs").value(0))
                .andExpect(jsonPath("$.byLevel[0].applications").value(1))
                .andExpect(jsonPath("$.byLevel[3].level").value("MIDDLE"))
                .andExpect(jsonPath("$.byLevel[3].openJobs").value(0))
                .andExpect(jsonPath("$.byLevel[3].applications").value(1));
    }

    @Test
    void f424_luongTichHopNopHoSoXuLyVaThongKe() throws Exception {
        // 1. Ứng viên nộp hồ sơ vào job 3 (JUNIOR, OPEN)
        String createBody = mvc.perform(post("/api/jobs/3/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\": \"junior.dev@example.com\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        long newAppId = objectMapper.readTree(createBody).get("id").asLong();

        // 2. Danh sách hồ sơ job 3 có 1 hồ sơ mới nộp và thống kê JUNIOR tăng applications lên 1
        mvc.perform(get("/api/jobs/3/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(newAppId))
                .andExpect(jsonPath("$[0].candidateEmail").value("junior.dev@example.com"));

        mvc.perform(get("/api/jobs/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.byLevel[2].level").value("JUNIOR"))
                .andExpect(jsonPath("$.byLevel[2].openJobs").value(1))
                .andExpect(jsonPath("$.byLevel[2].applications").value(1));

        // 3. Duyệt hồ sơ: SUBMITTED -> REVIEWING -> HIRED
        mvc.perform(patch("/api/applications/" + newAppId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"REVIEWING\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/applications/" + newAppId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"HIRED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HIRED"));

        entityManager.flush();
        entityManager.clear();

        // 4. Kiểm tra lọc status=HIRED, job 3 biến mất khỏi GET /api/jobs, và stats JUNIOR: openJobs=0, applications=1
        mvc.perform(get("/api/jobs/3/applications").param("status", "HIRED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(newAppId));

        mvc.perform(get("/api/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", not(hasItem(3))));

        mvc.perform(get("/api/jobs/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.byLevel[2].level").value("JUNIOR"))
                .andExpect(jsonPath("$.byLevel[2].openJobs").value(0))
                .andExpect(jsonPath("$.byLevel[2].applications").value(1));
    }
}

