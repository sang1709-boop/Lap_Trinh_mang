# KTD Task Hub

Ứng dụng desktop quản lý công việc nhóm sinh viên gồm một Server Swing và các Client Swing kết nối bằng TCP/TLS 1.3.

| Thư mục | Trách nhiệm |
| --- | --- |
| `shared/` | Giao thức và DTO dùng chung giữa client và server |
| `client/` | Giao diện, điều hướng, phiên đăng nhập và kết nối mạng |
| `server/` | Xử lý lệnh, kiểm tra quyền, nghiệp vụ và truy cập MySQL |
| `database/` | Schema trong `ktd_task_hub.sql` và vị trí dành cho dữ liệu mẫu |
| `docs/` | [Giao thức](docs/protocol.md) và [kịch bản kiểm thử](docs/test-scenarios.md) |
| `giao_dien_demo/` | Giao diện mẫu của dự án |

Đặc tả nghiệp vụ nằm trong [bảng phân hệ](Bao_cao/KTD_Phan_he_V13.xlsx), [sơ đồ luồng dữ liệu](DataFlow/KTD_Dataflow_V13.drawio) và [sơ đồ quy trình](WorkFlow/KTD_Workflow_V13.drawio).

## Mở bản trình diễn trên máy này

Sau khi đã build và tạo chứng chỉ theo hướng dẫn bên dưới, chạy từ thư mục gốc trên Windows có Python 3 và MySQL Server 8.0:

```powershell
python scripts/demo_windows.py
```

Chương trình mở Server ở `127.0.0.1:5050` và một Client. Lần đầu, chương trình tạo MySQL riêng trên loopback, nạp schema, migration, hai tài khoản và nhóm **TV4 - Demo**. Dữ liệu được giữ lại trong `.taskhub-demo/` giữa các lần chạy. Nếu MySQL được cài ở vị trí khác, đặt `MYSQL_BIN` trỏ tới thư mục chứa `mysqld.exe` và `mysql.exe`.

| Vai trò trong nhóm demo | MSSV | Mật khẩu demo |
| --- | --- | --- |
| Trưởng nhóm | `TV40001` | `TaskHubDemo!26` |
| Thành viên | `TV40002` | `TaskHubDemo!26` |

Để mở Client thứ hai, dùng lệnh chạy `AccountDesktop` bên dưới. Đăng nhập bằng hai MSSV khác nhau. Giao một việc từ Client trưởng nhóm, mở thông báo trên Client thành viên, rồi đối chiếu `requestId` ở hai dòng RX/TX trên cửa sổ Server. Khi kết thúc, đóng cửa sổ Server để trình khởi chạy dừng cả MySQL demo.

## Khởi chạy trên Windows với cơ sở dữ liệu của nhóm

Dùng JDK 17+ và Maven. Từ thư mục gốc, tạo khóa riêng trên máy Server một lần. Lệnh dưới minh họa chạy hai ứng dụng trên cùng máy. Nếu trình diễn qua LAN, thêm IP thật của Server vào SAN (ví dụ `IP:192.168.1.20`), đặt `server.host` trong cấu hình Server và Client thành IP đó trước khi build.

```powershell
New-Item -ItemType Directory -Force cert
$env:KTD_TLS_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Mật khẩu kho khóa (ít nhất 6 ký tự)' -AsSecureString)).Password
keytool -genkeypair -alias taskhub -keyalg EC -groupname secp256r1 -validity 365 -dname "CN=TaskHub" -ext "SAN=DNS:localhost,IP:127.0.0.1" -storetype PKCS12 -keystore cert/server.p12 -storepass:env KTD_TLS_PASSWORD
keytool -exportcert -rfc -alias taskhub -keystore cert/server.p12 -storepass:env KTD_TLS_PASSWORD -file cert/server.pem
mvn package dependency:copy-dependencies
```

Giữ `server.p12` và mật khẩu tại máy Server. Cấp bản sao `server.pem` trực tiếp cho từng Client, đặt trong thư mục `cert/` tại nơi chạy. Có thể đặt đường dẫn bằng `KTD_KEYSTORE` trên Server hoặc `KTD_SERVER_CERT` trên Client. Mỗi lần chạy Server cần có `KTD_TLS_PASSWORD` trong môi trường của tiến trình. Với VS Code, khai báo biến này trong file `.env` được cấu hình **TV1 - Login Server** đọc.

Nạp schema MySQL và các migration của dự án trên máy Server. Chạy Server với `--login` để bật nghiệp vụ, nhập mật khẩu MySQL khi được hỏi hoặc đặt `KTD_DB_PASSWORD`. Server đọc `server.properties.example` mặc định và nhận đường dẫn cấu hình riêng sau `--login`. Mở Client trong một terminal khác.

```powershell
java -cp "server/target/classes;shared/target/classes;server/target/dependency/*" vn.ktd.taskhub.server.ServerMain --login
java -cp "client/target/classes;shared/target/classes;client/target/dependency/*" vn.ktd.taskhub.client.AccountDesktop
```

Để thử riêng đường truyền, bỏ đối số `--login` và chạy `vn.ktd.taskhub.client.ClientMain` với cùng classpath Client. Kết quả mong đợi là PONG. Mở hai cửa sổ AccountDesktop để xem hai kết nối đồng thời sau khi gửi yêu cầu. Trên Server, đối chiếu requestId trong nhật ký RX/TX rồi nhấn **Dừng Server** để ngắt các kết nối và giải phóng cổng. Khởi chạy lại Server để nghe trên cùng IP/port.

OTP đăng ký, đổi email và khôi phục mật khẩu xuất hiện trong thẻ quản trị riêng của Server. Quản trị viên kiểm tra danh tính người nhận rồi trao mã trực tiếp. [Kịch bản tài khoản](docs/tv1-chay-thu.md)

## Chạy phần TV4

Nạp migration 015 vào MySQL 8, chạy **TV1 - Login Server**, rồi mở hai **TV4 - Cong viec nhom**. Đăng nhập và chọn **Công việc nhóm** để xem tải, mô phỏng phân công, xem tiến độ hoặc mở hộp thông báo. [Chuẩn bị dữ liệu và kiểm thử hai client](docs/tv4.md).
