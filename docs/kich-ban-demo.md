# Kịch bản demo KTD Task Hub

**Thời lượng:** 7 phút. **Tình huống:** Trưởng nhóm giao cho thành viên chuẩn bị slide. Thành viên nhận việc, mở thông báo và nhắn lại bằng tiếng Việt. Trong lúc hai người thao tác, người trình bày đối chiếu từng bước với nhật ký Socket trên Server.

## Chuẩn bị trước khi trình bày

Chạy trên một máy Windows đã build dự án và tạo chứng chỉ theo [README](../README.md). Mở PowerShell tại thư mục dự án. Nếu cửa sổ Server đã hiển thị `Listening TCP 127.0.0.1:5050`, dùng ngay phiên đang chạy. Nếu Server chưa mở, chạy:

```powershell
python scripts/demo_windows.py
```

Lệnh trên mở Server và Client A. Để mở Client B, chạy lệnh sau trong cửa sổ PowerShell thứ hai, cũng tại thư mục dự án:

```powershell
java -cp "client/target/classes;shared/target/classes;client/target/dependency/*" vn.ktd.taskhub.client.AccountDesktop
```

| Cửa sổ | Vai trò trong nhóm TV4 - Demo | MSSV | Mật khẩu demo |
| --- | --- | --- | --- |
| Client A | Trưởng nhóm | `TV40001` | `TaskHubDemo!26` |
| Client B | Thành viên | `TV40002` | `TaskHubDemo!26` |

Đặt cửa sổ Server cạnh Client đang thao tác. Giữ cả hai Client ở màn hình đăng nhập để giảng viên thấy danh sách kết nối thay đổi.

## 1. Chỉ ra địa chỉ lắng nghe · 0:00–0:45

**Thao tác.** Trên Server, chỉ vào dòng `Listening TCP 127.0.0.1:5050`, danh sách **Client đang kết nối** và thẻ **Nhật ký JSON**.

**Lời dẫn.** “Đây là máy chủ của nhóm. Chương trình gắn Socket vào IP 127.0.0.1, cổng 5050 và chờ kết nối. Trong buổi demo, hai ứng dụng Client chạy trên cùng máy nên dùng địa chỉ loopback này.”

## 2. Đăng nhập từ hai Client · 0:45–2:00

1. Đăng nhập trên A. Chỉ vào dòng địa chỉ Client vừa xuất hiện trên Server. Trong nhật ký, tìm dòng **RX** chứa `LOGIN`, rồi chỉ dòng **TX** có cùng `requestId` và `"ok":true`.
2. Giữ A đang đăng nhập. Đăng nhập trên B. Chỉ vào hai kết nối đang tồn tại cùng lúc. Hai Client có cùng IP loopback và hai cổng nguồn khác nhau.

**Lời dẫn.** “Server gọi `accept()` cho từng kết nối và giao Socket cho một luồng xử lý. Client gửi request JSON, Server xử lý rồi trả response. Mã requestId cho phép ghép đúng câu trả lời với yêu cầu vừa gửi.”

## 3. Giao một công việc thật · 2:00–4:00

1. Trên A, chọn nhóm **TV4 - Demo**, mở **Công việc → Phân công và cân bằng tải**.
2. Nhập **Tên việc** là **Chuẩn bị slide báo cáo**, **Giờ dự kiến** là **2**. Chọn ngày mai cho cả **Ngày trong kỳ** và **Hạn**, nhập theo dạng `yyyy-MM-dd`.
3. Bấm **Gợi ý người nhận**. Trong thẻ **Ứng viên**, chọn thành viên tương ứng với B, rồi bấm **Chọn người nhận**. Chỉ vào kết quả mô phỏng số giờ trước và sau khi giao.
4. Bấm **Xác nhận giao việc** một lần. Trên Server, đối chiếu dòng RX của `TASK_ASSIGN_CONFIRM` và dòng TX có cùng `requestId`. Ghi lại mã việc trả về trong trường `taskId` để nhận ra việc vừa tạo.

**Lời dẫn.** “Bước mô phỏng cho trưởng nhóm xem trước tải công việc. Khi tôi bấm xác nhận, Server kiểm tra quyền, lưu phân công vào MySQL và trả mã công việc cho Client A.”

## 4. Nhận thông báo và trả lời bằng tiếng Việt · 4:00–5:30

1. Chuyển sang B. Mở **chuông thông báo**, chọn thông báo giao **Chuẩn bị slide báo cáo** và mở chi tiết. Chỉ ra tên việc vừa tạo trên A. Trong nhật ký Server, tìm sự kiện gửi đi `INBOX_CHANGED` của B.
2. Trên B, vào **Trao đổi** của nhóm, nhập **Mình đã nhận việc, chiều nay mình sẽ gửi bản nháp.** rồi bấm **Gửi**.
3. Trên A, mở **Trao đổi** cùng nhóm và bấm **Làm mới**. Đọc lại câu vừa gửi, đặc biệt các chữ **đã**, **chiều**, **nháp**. Trên Server, chỉ hai thao tác `GROUP_CHAT_SEND` và `GROUP_CHAT_LIST`.

**Lời dẫn.** “Thông báo đến qua Socket B đang giữ. Tin nhắn đi từ B đến Server rồi được A đọc lại. Các dấu tiếng Việt được giữ nguyên qua hai lượt truyền.”

## 5. Giải thích JSON, TLS và mật khẩu · 5:30–6:15

Giữ màn hình ở **Nhật ký JSON**. Chỉ vào `action`, `data` và `requestId` của một request, rồi chỉ vào `ok` của response tương ứng.

**Lời dẫn.** “Cửa sổ này hiển thị bản tóm tắt JSON ở phía Server sau khi nhận và giải mã. Trên đường truyền TCP, TLS 1.3 mã hóa dữ liệu và Client kiểm tra chứng chỉ Server. Khi lưu tài khoản, Server băm mật khẩu bằng bcrypt.”

Nếu giảng viên yêu cầu xem mã nguồn, mở [SecureSockets.java](../shared/src/main/java/vn/ktd/taskhub/shared/protocol/SecureSockets.java) cho phần TLS, [MessageCodec.java](../shared/src/main/java/vn/ktd/taskhub/shared/protocol/MessageCodec.java) cho khung độ dài và JSON UTF-8, hoặc [LoginService.java](../server/src/main/java/vn/ktd/taskhub/server/security/LoginService.java) cho bước đối chiếu bcrypt.

## 6. Đóng kết nối và giải phóng cổng · 6:15–7:00

1. Bấm **Đăng xuất** trên B. Chờ danh sách Client của Server mất dòng tương ứng với B. A vẫn còn kết nối.
2. Giữ A đang mở, bấm **Dừng Server**. Chỉ trạng thái **Stopped** và danh sách kết nối đã trống.
3. Để xác nhận ở mức hệ điều hành, chạy lệnh sau trong PowerShell. Sau khi Server đã dừng, kết quả mong đợi là **không có dòng nào**.

```powershell
Get-NetTCPConnection -LocalPort 5050 -State Listen -ErrorAction SilentlyContinue
```

**Lời kết.** “Nhóm vừa thực hiện trọn vòng đời Socket: lắng nghe, chấp nhận hai kết nối, nhận yêu cầu, xử lý nghiệp vụ, trả kết quả và đóng kết nối. Cổng 5050 đã được giải phóng.”

Đóng cửa sổ Server để trình khởi chạy dừng MySQL demo. Để trình bày lại, chạy lại lệnh Python ở đầu tài liệu. Dữ liệu nhóm và công việc được giữ giữa các lần chạy.
