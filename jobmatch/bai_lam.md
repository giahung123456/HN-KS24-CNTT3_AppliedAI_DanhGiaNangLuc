# Bài làm Applied AI

Họ tên:
Mã sinh viên:
Lớp:
Repository:
Công cụ AI đã dùng (ví dụ ChatGPT, Gemini, Claude, Copilot):

## 1. Nhật ký dùng AI (Mục 4.4 – tối thiểu 5 dòng, mỗi dòng đủ 4 cột)

| # | Bạn hỏi / giao việc gì cho AI | AI trả lời / sinh ra gì (tóm tắt) | Bạn giữ, sửa hay bỏ – vì sao | Bạn kiểm chứng bằng cách nào (lệnh, test, kết quả) |
|---|---|---|---|---|
| 1 | Yêu cầu AI đọc mã nguồn gói `job` và `application`, tìm nguyên nhân 3 lỗi B1, B2, B3 và viết test tái hiện (không sửa `TuKiemTraTest`). | AI chỉ ra lỗi ở `JobRepository.search` (dòng 13–14 dùng `j.skills = :skill` và thiếu `j.status = 'OPEN'`) và `ApplicationService.apply` (dòng 24–37 thiếu kiểm tra trạng thái `OPEN`), đồng thời tạo `BugFix41Test.java`. | Giữ nguyên phân tích và test `BugFix41Test.java`, kiểm tra lại rằng `GET /api/jobs/{id}` vẫn phải xem được tin `CLOSED` và thứ tự kiểm tra `JOB_CLOSED` đứng trước `ALREADY_APPLIED`. | Chạy test trước khi sửa: 3/4 test trong `BugFix41Test` fail đúng hiện tượng B1, B2, B3; 2/2 test `TuKiemTraTest` pass. |
| 2 | Yêu cầu AI sửa tối thiểu 3 lỗi B1, B2, B3 theo đặc tả Mục 3.4 và kiểm chứng lại. | AI sửa câu `@Query` trong `JobRepository.search` (`j.status = 'OPEN'` và `lower(j.skills) like concat('%', lower(:skill), '%')`) và thêm kiểm tra `!"OPEN".equals(job.getStatus())` ném `409 JOB_CLOSED` trong `ApplicationService.apply`. | Giữ nguyên vì sửa tối thiểu, dùng `lower(...)` trực tiếp trong JPQL nên không phụ thuộc tầng gọi và đúng yêu cầu lọc chuỗi con không phân biệt hoa thường. | Chạy toàn bộ test (`test`) và `bootJar`: 6/6 test pass (`TuKiemTraTest` 2/2, `BugFix41Test` 4/4), build JAR thành công. |
| 3 | Yêu cầu AI làm Mục 4.2.1 (`PATCH /api/applications/{id}/status`) và viết test kiểm chứng đầy đủ các bước chuyển trạng thái cùng lỗi 400/404/409. | AI tạo `UpdateApplicationStatusRequest` (validate `@NotBlank` + `@Pattern` 4 giá trị), thêm `updateStatus` trong `ApplicationService` (kiểm tra state machine, tự đóng `Job` khi `HIRED`), thêm endpoint PATCH ở `ApplicationController` và tạo `Feature42Test.java` với 4 test. | Giữ nguyên vì xử lý đủ 4 bước chuyển hợp lệ, chặn các bước sai bằng `409 INVALID_TRANSITION`, validate đúng `400 VALIDATION_FAILED` và gọi `jobRepository.save(job)` tường minh khi chuyển `HIRED`. | Chạy `test` và `bootJar`: 10/10 test pass (`TuKiemTraTest` 2/2, `BugFix41Test` 4/4, `Feature42Test` 4/4), build JAR thành công. |
| 4 | Yêu cầu AI làm Mục 4.2.2 (`GET /api/jobs/{id}/applications?status=`) và viết test kiểm tra sắp xếp `appliedAt`, lọc `status`, lỗi `400`/`404` và mảng rỗng. | AI thêm `findByJobIdAndStatusOrderByAppliedAtAscIdAsc` vào `ApplicationRepository`, cài đặt `getByJobId` trong `ApplicationService` (tận dụng hàm `findByJobIdOrderByAppliedAtAscIdAsc` có sẵn, kiểm tra `status` lạ ném `400 BAD_REQUEST` và tin không tồn tại ném `404 NOT_FOUND`), thêm `@GetMapping` trong `ApplicationController` và bổ sung 3 test vào `Feature42Test`. | Giữ nguyên vì xử lý đủ các tình huống: `status` rỗng không lọc, tin `CLOSED` vẫn xem được danh sách hồ sơ, tie-breaker theo `id` tăng dần khi cùng `appliedAt`. | Chạy `test` và `bootJar`: 13/13 test pass (`TuKiemTraTest` 2/2, `BugFix41Test` 4/4, `Feature42Test` 7/7), build JAR thành công. |
| 5 | Yêu cầu AI làm Mục 4.2.3 (`GET /api/jobs/stats`) trả đủ 4 cấp độ theo đúng thứ tự, đếm đúng `openJobs` và `applications`, kèm test tự động. | AI tạo `JobStatsResponse`, thêm 2 câu truy vấn `GROUP BY` riêng biệt (`countOpenJobsByLevel` ở `JobRepository` và `countApplicationsByJobLevel` ở `ApplicationRepository`), cài đặt `getStats()` trong `JobService`, thêm `@GetMapping("/stats")` trong `JobController` và bổ sung 2 test vào `Feature42Test`. | Giữ nguyên vì tách 2 truy vấn tránh lỗi nhân đôi dòng khi `JOIN` và đảm bảo vẫn đếm hồ sơ thuộc tin đã `CLOSED`; dùng danh sách cố định `INTERN, FRESHER, JUNIOR, MIDDLE` để luôn đủ 4 cấp độ đúng thứ tự. | Chạy `test` và `bootJar`: 15/15 test pass (`TuKiemTraTest` 2/2, `BugFix41Test` 4/4, `Feature42Test` 9/9), build JAR thành công. |

## 2. Lỗi đã sửa (Mục 4.1)

| Lỗi | Nguyên nhân (tệp, dòng) | Cách sửa | Test chứng minh |
|---|---|---|---|
| B1 | `src/main/java/vn/rikkei/jobmatch/job/JobRepository.java` (dòng 14): truy vấn `search` dùng `j.skills = :skill` (so sánh bằng tuyệt đối và phân biệt hoa thường với cả chuỗi `skills`). | Đổi điều kiện lọc skill trong `@Query` thành `lower(j.skills) like concat('%', lower(:skill), '%')` để tìm chuỗi con không phân biệt hoa thường. | `BugFix41Test#b1_locTheoSkillChuoiConKhongPhanBietHoaThuong` (fail trước sửa, pass sau sửa với `skill=java`, `skill=sql`, `skill=SPRING BOOT`, `level=fresher&skill=sql`). |
| B2 | `src/main/java/vn/rikkei/jobmatch/job/JobRepository.java` (dòng 13–15): truy vấn `search` thiếu điều kiện lọc `j.status = 'OPEN'` nên trả cả tin `CLOSED`. | Thêm điều kiện `j.status = 'OPEN'` vào câu `@Query` của `JobRepository.search` (giữ nguyên `GET /api/jobs/{id}` vẫn trả tin `CLOSED`). | `BugFix41Test#b2_danhSachTinChiGomTinOpenVaVanXemDuocTinClosedTheoId` (fail trước sửa, pass sau sửa: `GET /api/jobs` chỉ trả 4 tin `OPEN` mới nhất trước, `skill=docker` rỗng, `GET /api/jobs/4` vẫn trả 200). |
| B3 | `src/main/java/vn/rikkei/jobmatch/application/ApplicationService.java` (dòng 24–37): phương thức `apply` không kiểm tra trạng thái `OPEN` của `Job` trước khi lưu hồ sơ. | Thêm kiểm tra `if (!"OPEN".equals(job.getStatus()))` ngay sau khi tìm thấy `Job` và ném `BusinessException(HttpStatus.CONFLICT, "JOB_CLOSED", "Tin tuyển dụng đã đóng")`. | `BugFix41Test#b3_nopHoSoVaoTinDaDongTraVe409JobClosed` và `b3_nopHoSoVaoTinOpenThanhCongVaNopTrungTra409AlreadyApplied` (fail trước sửa, pass sau sửa: job 4 trả 409 `JOB_CLOSED`, job 1 trả 201 và nộp trùng trả 409 `ALREADY_APPLIED`). |

## 3. Tính năng AI POST /api/ai/match (Mục 4.3)

### Prompt hệ thống bạn dùng (dán nguyên văn)

### Bạn xử lý thế nào khi mô hình trả sai định dạng, bịa dữ liệu, hoặc dịch vụ lỗi

### Một lần AI (trợ lý lập trình) gợi ý sai và bạn phát hiện ra
