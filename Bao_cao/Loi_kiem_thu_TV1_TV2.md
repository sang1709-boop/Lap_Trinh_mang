# Báo cáo lỗi kiểm thử TV1 và TV2

Ngày kiểm thử **29/11/2026**. Hai nhánh được kiểm tra riêng qua TCP với MySQL 8. Luồng OTP dùng hộp thư SMTP cục bộ. Phạm vi kiểm thử chưa bao gồm giao diện Swing và bản gộp hai nhánh.

| Thành viên | Phân hệ | Nhánh và commit đã kiểm tra | Kết quả |
|---|---|---|---|
| TV1 | Tài khoản, phiên và nhật ký | `codex/tv1-tcp` · `d325c08` | Chưa ghi nhận lỗi trong các luồng đã thử |
| TV2 | Quản lý nhóm | `TV2-NGP` · `e91038c` | Xác nhận 2 lỗi khi chạy với MySQL |

## TV1 — Tài khoản, phiên và nhật ký

Nhánh build thành công. Repo chưa có bài test tự động cho TV1. Các luồng sau đã được kiểm tra qua TCP:

- Đăng ký, nhận và xác minh OTP, đổi email, đặt lại mật khẩu và đăng nhập bằng mật khẩu mới.
- Đăng nhập đồng thời trên hai kết nối, sửa và đọc lại hồ sơ. Sau khi đổi mật khẩu trên một kết nối, kết nối còn lại nhận `SESSION_EXPIRED` khi gửi heartbeat.
- Tra nhật ký cá nhân và xuất CSV của nhóm. Trưởng nhóm xuất được CSV, còn thành viên nhận `PERMISSION_DENIED`.

## TV2 — Quản lý nhóm

Nhánh build thành công và đạt 6/6 bài test tự động. Hai trường hợp dưới đây được phát hiện khi kiểm tra thêm qua TCP và đối chiếu kết quả trong MySQL.

### TV2-01 · Giải tán được nhóm còn công việc mở chưa có người phụ trách

1. Tạo một nhóm với tư cách trưởng nhóm.
2. Trong MySQL thử nghiệm, thêm một công việc thuộc nhóm có trạng thái `not_started` và chưa có bản ghi phân công trong `task_assignments`.
3. Gửi `GROUP_DISBAND` với tên nhóm chính xác và `confirmed=true`.

**Mong đợi.** Server trả `OPEN_TASKS_EXIST` và nhóm vẫn hoạt động.

**Thực tế.** Server báo thành công. Trong MySQL, nhóm chuyển thành `disbanded` trong khi công việc vẫn là `not_started`. Khi công việc có người phụ trách, cùng thao tác giải tán bị chặn đúng.

**Nguyên nhân.** Hàm `hasOpenTasks` dùng `JOIN task_assignments` cả khi kiểm tra toàn nhóm. Công việc chưa có phân công bị loại khỏi kết quả truy vấn. [GroupDao.java, dòng 129](https://github.com/sang1709-boop/Lap_Trinh_mang/blob/e91038c87a16fd3c56dbaba0f559084965c528c4/server/src/main/java/vn/ktd/taskhub/server/feature/group/dao/GroupDao.java#L129)

### TV2-02 · Danh sách nhóm bị trùng sau khi thành viên gia nhập lại

1. Thêm một thành viên vào nhóm, sau đó dùng tài khoản trưởng nhóm để xóa thành viên đó.
2. Gỡ chặn, cho thành viên gửi yêu cầu gia nhập lại bằng mã nhóm và duyệt yêu cầu.
3. Dùng tài khoản vừa gia nhập lại để gọi `GROUP_LIST`.

**Mong đợi.** Danh sách trả về một dòng cho nhóm đó với trạng thái thành viên hiện tại là `active`.

**Thực tế.** Phản hồi chứa hai dòng có cùng `groupId`. Một dòng mang trạng thái `removed` của lần tham gia trước, dòng kia mang trạng thái `active` của lần hiện tại.

**Nguyên nhân.** Hàm `listGroups` lấy tất cả bản ghi thành viên của người dùng và nhóm kết quả theo cả `membership_status`. Hai lần tham gia có trạng thái khác nhau tạo thành hai dòng. [GroupDao.java, dòng 19–20](https://github.com/sang1709-boop/Lap_Trinh_mang/blob/e91038c87a16fd3c56dbaba0f559084965c528c4/server/src/main/java/vn/ktd/taskhub/server/feature/group/dao/GroupDao.java#L19-L20)
