# Bộ Test Case Kiểm Thử Hệ Thống · KTD Task Hub

Tài liệu tổng hợp các test case kiểm thử chức năng, phân quyền, giao thức TCP/TLS 1.3 và tính toàn vẹn dữ liệu cho cả 4 phân hệ (**TV1 – TV4**).

## Dữ liệu chuẩn bị trước khi kiểm thử
* MySQL 8 đã chạy `database/ktd_task_hub.sql`, `database/migrations/014_audit_append_only.sql` và `database/seed_demo.sql`.
* Chứng chỉ TLS (`cert/server.p12`, `cert/server.pem`) và `.env` (`KTD_TLS_PASSWORD`) đã sẵn sàng.
* Tài khoản mẫu:
  * **Leader**: `20KTD001` / `password`
  * **Member**: `20KTD002` / `password`
  * **Outsider (có lời mời)**: `20KTD003` / `password`

---

## 1. Kết nối TCP/TLS 1.3, Xác thực & Phiên (TV1)

| Mã TC | Tên test case | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
| --- | --- | --- | --- | --- |
| **TC_01_01** | Kiểm tra kết nối TLS & `PING/PONG` | Server đang chạy (`--login` hoặc thường) | Chạy `ClientMain` gửi `PING` | Nhận phản hồi `ok: true`, `message: "PONG"`, giữ nguyên `requestId`. |
| **TC_01_02** | Đăng nhập thành công | `20KTD001` đang `active` | Mở `AccountDesktop`, nhập `20KTD001` / `password`, bấm **Đăng nhập** | Đăng nhập thành công, mở `WorkspaceView`, `auth_sessions` có bản ghi mới chưa đóng; `audit_logs` ghi `LOGIN`. |
| **TC_01_03** | Đăng nhập sai định dạng MSSV | Server đang chạy | Nhập MSSV có khoảng trắng hoặc `< 6` ký tự (vd `20KTD`) | Trả về `BAD_REQUEST`, không tạo phiên. |
| **TC_01_04** | Khóa nguồn sau 5 lần sai mật khẩu | `20KTD001` đang chưa đăng nhập | Nhập sai mật khẩu 5 lần liên tiếp từ cùng IP | 5 lần đầu trả `LOGIN_FAILED` (ghi `LOGIN_FAIL`); lần thứ 6 dù nhập đúng mật khẩu vẫn bị từ chối trong 15 phút (`login_sources.locked_until` được đặt). |
| **TC_01_05** | Đa kết nối & Đổi mật khẩu thu hồi toàn bộ phiên | Mở 2 Client A, B cùng đăng nhập `20KTD001` | Tại A thực hiện **Đổi mật khẩu** hợp lệ (8–32 ký tự, hoa/thường/số/đặc biệt, không chứa MSSV) | Đổi thành công (`PASSWORD_CHANGE`); mọi dòng `auth_sessions` của `20KTD001` có `closed_at`; Client B nhận `SESSION_EXPIRED` ở `HEARTBEAT` tiếp theo. |
| **TC_01_06** | Đăng xuất bình thường | Client đang đăng nhập | Bấm **Đăng xuất** | Trả `ok: true`, đóng socket, `auth_sessions.close_reason = 'LOGOUT'`. |

---

## 2. Tài khoản, OTP & Nhật ký hoạt động (TV1 · PH1 & PH7)

| Mã TC | Tên test case | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
| --- | --- | --- | --- | --- |
| **TC_02_01** | Đăng ký khớp danh mục khoa | Có bản ghi trong `faculty_directory` | Chọn **Đăng ký**, nhập đúng MSSV & email khoa, họ tên, ngày sinh `>= 16` tuổi, mật khẩu hợp lệ | Tạo `registration_requests`, phát OTP 6 số hiệu lực 5 phút; xác minh OTP xong mới tạo tài khoản trong `users`. |
| **TC_02_02** | Đăng ký sai email khoa | MSSV không khớp email trong `faculty_directory` | Gửi **Đăng ký** với email không khớp | Tạo bản ghi đối soát trong `identity_reconciliation`, trả mã `reconciliationId`, ghi `REGISTER_FAIL`. |
| **TC_02_03** | Giới hạn gửi lại OTP (60s) & sai tối đa 3 lần | Đã có `challengeId` hợp lệ | Bấm gửi lại OTP trước 60s; sau đó nhập sai OTP 3 lần | Chặn gửi lại với `WAIT_60_SECONDS`; nhập sai 3 lần vô hiệu mã OTP (`failed_attempts = 3`). |
| **TC_02_04** | Cập nhật hồ sơ cá nhân | Đã đăng nhập | Vào **Hồ sơ**, sửa họ tên và ngày sinh hợp lệ (`dd/MM/yyyy`), bấm **Lưu** | Cập nhật `users`, ghi `PROFILE_UPDATE` kèm `old_value`/`new_value` trong `audit_logs`. |
| **TC_02_05** | Phân quyền xem & xuất CSV nhật ký | Nhóm có dữ liệu log | 1) Member (`20KTD002`) bấm tra log nhóm & thử **Xuất CSV**<br>2) Leader (`20KTD001`) **Xuất CSV** | Member chỉ thấy log của mình/task được giao và bị từ chối xuất CSV (`PERMISSION_DENIED`); Leader xuất được CSV (≤ 1000 dòng), ghi `AUDIT_EXPORT_CSV`. |

---

## 3. Quản lý nhóm (TV2 · PH2)

| Mã TC | Tên test case | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
| --- | --- | --- | --- | --- |
| **TC_03_01** | Tạo nhóm & kiểm tra tên nhóm | Đã đăng nhập | Thử tạo nhóm tên 2 ký tự (lỗi); tạo nhóm tên 3–50 ký tự | Tên 2 ký tự bị từ chối; tên hợp lệ tạo nhóm mới, người tạo là `leader`, có mã mời 12 ký tự. |
| **TC_03_02** | Tham gia nhóm bằng mã mời (Bật duyệt) | Nhóm bật duyệt (`approval_enabled = 1`) | `20KTD003` nhập mã mời `KTD2026DEMO1`; Leader vào tab **Yêu cầu tham gia** bấm **Duyệt** | Lúc đầu tạo `group_join_requests` (`pending`); sau khi Leader duyệt, `20KTD003` thành `active` trong `memberships`. |
| **TC_03_03** | Chuyển quyền trưởng nhóm | Nhóm có Leader (`20KTD001`) và Member (`20KTD002`) | Leader chuyển quyền cho `20KTD002` | `20KTD002` thành `leader`, `20KTD001` tự động chuyển thành `member`; luôn có đúng 1 `leader` trong nhóm. |
| **TC_03_04** | Chặn rời/xóa/giải tán khi còn việc mở | Thành viên đang giữ task `not_started` hoặc `in_progress` | Member thử rời nhóm hoặc Leader thử xóa thành viên / giải tán nhóm | Bị chặn với mã lỗi `OPEN_TASKS_EXIST`. |
| **TC_03_05** | Bàn giao công việc & Duyệt bàn giao | Member có task mở muốn bàn giao | Member gửi yêu cầu bàn giao sang thành viên khác; Leader duyệt `approve` | Task chuyển `task_assignments` mới (`change_kind = 'handover'`), minh chứng `pending` cũ chuyển `superseded`, ghi `task_revisions`. |

---

## 4. Quản lý công việc & Minh chứng (TV3 · 3.1, 3.3)

| Mã TC | Tên test case | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
| --- | --- | --- | --- | --- |
| **TC_04_01** | Tìm kiếm & lọc tổ hợp (`3.1.0`) | Nhóm có nhiều task | Lọc theo từ khóa + trạng thái + ưu tiên + người nhận + khoảng deadline | Trả đúng danh sách khớp, sắp xếp ưu tiên giảm dần (`high -> medium -> low`), cùng ưu tiên xếp deadline gần trước; khoảng `from > to` báo lỗi `INVALID_DEADLINE_RANGE`. |
| **TC_04_02** | Tạo task đơn giản & nhiều công đoạn (`3.1.1`) | Đăng nhập Leader (`20KTD001`) | 1) Tạo task `simple` hợp lệ giao cho `20KTD002`<br>2) Tạo task `multi_stage` chưa có con | Cả 2 tạo ở `not_started`, ghi `TASK_CREATE`, `TASK_ASSIGN`, `task_revisions`; task `multi_stage` hiện nhãn **Cần chia nhỏ** và không cho bắt đầu khi chưa có con. |
| **TC_04_03** | Chia nhỏ task con & ngân sách giờ (`3.1.3`, `QT-04`) | Có task cha ước tính 4 giờ, hạn `T` | Thêm con 3 giờ (đạt); thêm tiếp con 2 giờ (vượt 4 giờ); chọn hạn con `> T` | Vượt giờ báo `BUDGET_EXCEEDED`; vượt hạn cha báo `SUBTASK_DEADLINE_EXCEEDS_PARENT`. Sau khi Leader chạy **Tăng giờ** lên 6 giờ (`TASK_BUDGET_INCREASE`), thêm con 2 giờ thành công. |
| **TC_04_04** | Bắt đầu việc con tự động mở cha (`QT-02`) | Cha `not_started`, con `not_started` | Người phụ trách con chuyển con sang `in_progress` | Cả cha và con chuyển sang `in_progress` trong cùng transaction, ghi `task_status_history`. |
| **TC_04_05** | Nộp & Duyệt minh chứng (`3.3.4`) | Task lá `in_progress` do `20KTD002` giữ | 1) Thử bấm **Hoàn thành** trước khi nộp (lỗi)<br>2) Nộp file `.exe` (lỗi); nộp file `.pdf` hợp lệ<br>3) Leader **Trả lại** không nhập lý do (lỗi) → nhập lý do → `20KTD002` nộp bản v2 → Leader **Duyệt Đạt** → `20KTD002` bấm **Hoàn thành** | Chặn hoàn thành khi chưa có bản đạt; từ chối định dạng sai; yêu cầu lý do khi trả lại; duyệt đạt bản mới nhất xong mới cho đóng task (`completed`) và ghi `task_revisions`. |
| **TC_04_06** | Cảnh báo Tự duyệt minh chứng (`3.3.4`) | Leader tự giao việc lá cho chính mình và nộp minh chứng | Leader bấm **Duyệt Đạt** | Lần đầu trả `SELF_REVIEW_CONFIRMATION_REQUIRED` và bật hộp thoại xác nhận; sau khi xác nhận mới duyệt đạt, đặt `self_review = 1`, ghi `EVIDENCE_SELF_REVIEW` và thông báo cho thành viên khác. |
| **TC_04_07** | Sửa, Gia hạn, Hủy, Xóa mềm & Mở lại (`3.3.1`, `3.3.2`, `QT-03`) | Có cây task các trạng thái | 1) Xóa mềm cây có con `in_progress` (bị chặn)<br>2) Hủy task cha đang `in_progress` có lý do<br>3) Mở lại task `completed` với hạn mới & lý do | Xóa mềm bị chặn nếu có con đang làm/hoàn thành; Hủy chuyển cả cây mở sang `cancelled`; Mở lại chuyển về `in_progress`, tăng `round_no` và `deadline_version`, ghi `TASK_REOPEN` & `task_revisions`. |

---

## 5. Trao đổi: Bình luận & Chat (TV3 · PH5)

| Mã TC | Tên test case | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
| --- | --- | --- | --- | --- |
| **TC_05_01** | Bình luận task & `@MSSV` (`5.1.1`) | Nhóm `active`, có task chưa xóa | Gửi bình luận `"Kiểm tra @20KTD002"` (`<= 500` ký tự); gửi tiếp ngay lập tức trong vòng 3 giây | Bình luận 1 thành công, lưu `comment_mentions` cho `20KTD002`, ghi `COMMENT_CREATE`; bình luận 2 bị chặn `COMMENT_RATE_LIMITED`. |
| **TC_05_02** | Ẩn bình luận & Nhóm giải tán (`5.1.1`) | Đã có bình luận | Leader bấm ẩn bình luận; thử bình luận ở nhóm đã giải tán | Leader ẩn được bình luận (`hidden_at` có giá trị, UI hiển thị `<Bình luận đã bị ẩn>`); nhóm giải tán từ chối ghi mới (`GROUP_DISBANDED`). |
| **TC_05_03** | Chat nhóm & Rate limit (`5.2.1`, `5.2.2`) | 2 thành viên cùng nhóm `active` | Gửi 5 tin liên tiếp (kết hợp chat nhóm + chat riêng) trong 10 giây, rồi gửi tin thứ 6 | 5 tin đầu thành công; tin thứ 6 bị chặn `CHAT_RATE_LIMITED`; chat riêng ghi `CHAT_PRIVATE_SEND` chỉ có metadata (không lưu nội dung tin vào `audit_logs`). |

---

## 6. Cân bằng tải, Tiến độ, Báo cáo & Thông báo (TV4 · 3.2, PH4, PH6)

| Mã TC | Tên test case | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
| --- | --- | --- | --- | --- |
| **TC_06_01** | Gợi ý, Mô phỏng & Xác nhận giao việc (`3.2`) | Leader mở **Phân công và cân bằng tải** | Nhập tên việc, số giờ, hạn → **Gợi ý người nhận** → chọn ứng viên → xem mô phỏng tải trước/sau → **Xác nhận giao việc** | Hiển thị đúng `usedHours`, `afterHours`, `loadPct`, `afterPct`; lưu task & phân công mới vào MySQL. |
| **TC_06_02** | Thông báo đẩy real-time (`6.1`) | Client A (`20KTD001`) và Client B (`20KTD002`) cùng mở | A giao việc cho B hoặc nhắn tin nhóm | Chuông thông báo trên B tự động tăng số chưa đọc (`INBOX_CHANGED`); B mở thông báo chuyển đúng tới công việc/chat và giảm số chưa đọc. |
| **TC_06_03** | Tiến độ & Xuất báo cáo (`PH4`) | Nhóm có việc hoàn thành và việc đang mở | Mở **Tổng quan** xem 3 ngưỡng cảnh báo (An toàn/Sắp hạn/Quá hạn) và xuất báo cáo PDF/DOCX | Thống kê khớp dữ liệu MySQL; xuất được file báo cáo hợp lệ. |

---

## 7. Bộ kiểm thử tự động hiện có trong repo
* **Kiểm thử TV1 (TCP + MySQL + Swing)**: chạy `python tests/tv1/run.py` (gồm `tests/tv1/Smoke.java` và `tests/tv1/SwingCheck.java`).
* **Kiểm thử quy tắc & định tuyến TV3**: chạy `vn.ktd.taskhub.server.feature.task.Tv3RulesAndRouterTest` trong `server/src/test/java`.
