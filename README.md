# 📚 Hệ Thống Quản Lý Thư Viện Client–Server (Java Socket, JavaFX & MySQL)

> **Đồ án Môn học**: Lập Trình Mạng (Network Programming)  
> **Kiến trúc**: Mô hình Client–Server Đa Luồng (Multi-Threaded Socket Architecture)  
> **Công nghệ**: Java 17, JavaFX 17 Modern Flat UI, TCP/UDP Socket, Embedded HTTP Server, Hybrid Cryptography (RSA + AES), MySQL & In-Memory Fallback.

---

## 📌 1. Tổng Quan & Sơ Đồ Kiến Trúc Hệ Thống

Hệ thống được thiết kế theo mô hình Client–Server phân tán, tối ưu hóa cho môi trường mạng LAN trường đại học hoặc doanh nghiệp. Toàn bộ các tương tác nghiệp vụ, quản lý trạng thái phiên làm việc và bảo mật đều được truyền tải qua các giao thức mạng tầng Transport (TCP, UDP) và Application (HTTP, Custom JSON Protocol).

```
                            +-------------------------------------------------------------+
                            |                 CÁC THIẾT BỊ CLIENT TRUY CẬP                |
                            +-------------------------------------------------------------+
                                      |                                       |
                   TCP Socket Cổng 8888 (Plaintext / AES-256)      HTTP Cổng 8080 (REST / HTML5)
                   UDP Broadcast Cổng 8889 (Auto-Discovery)        Mã QR Code quét bằng Camera
                                      |                                       |
                                      v                                       v
+----------------------------------------------------------------------------------------------------+
|                                    MÁY CHỦ TRUNG TÂM (JAVA SERVER)                                 |
|                                                                                                    |
|  [UDP Discovery Server]  [Embedded HTTP Server]  [TCP ServerSocket (Port 8888)]                     |
|     (Cổng UDP 8889)         (Cổng HTTP 8080)        (Multi-threaded ClientHandler Pool)            |
|                                                              |                                     |
|  [Security & QoS Layer]                                      |                                     |
|     • Hybrid Cryptography (RSA-2048 Handshake + AES-256 CBC) |                                     |
|     • DoS Defense / Token Bucket Rate Limiter (15 req/s)     |                                     |
|     • Network Latency & Jitter Simulator (0 - 500ms)         |                                     |
|                                                              v                                     |
|  [Dịch vụ Nghiệp vụ (LibraryService)] <----------------------+                                     |
|     • Auth & RBAC  • Quản lý Sách  • Mượn/Trả  • Đặt trước  • Tiền phạt  • Chat Broadcast Event   |
|                               |                                                                    |
|                               v                                                                    |
|  [Tầng CSDL Kép Linh Hoạt]                                                                        |
|     • MySQL Database (HikariCP Connection Pool)  <====>  • In-Memory Store (Tự động Fallback)      |
+----------------------------------------------------------------------------------------------------+
```

---

## 🚀 2. Danh Sách Đầy Đủ Các Chức Năng Đã Triển Khai

Hệ thống được chia thành 2 phân hệ lớn: **Phân Hệ Lập Trình Mạng & Bảo Mật Nâng Cao** và **Phân Hệ Nghiệp Vụ Quản Lý Thư Viện**.

### A. Phân Hệ Lập Trình Mạng & Bảo Mật Socket (Network Core & Security)

1. **Kiến trúc Đa Luồng (Multi-Threaded Server & Thread Pool)**:
   - Server sử dụng `ServerSocket` kết hợp `ExecutorService (newCachedThreadPool)` để lắng nghe và phục vụ đồng thời hàng trăm máy Client mà không gây nghẽn tiến trình.
   - Mỗi Client kết nối được quản lý bằng một tiến trình `ClientHandler` riêng biệt.

2. **Giao thức Truyền tin Tùy biến (Custom Framing JSON Protocol)**:
   - Thiết kế giao thức chuẩn hóa theo cặp đối tượng `Request(action, data)` và `Response(status, message, data)`.
   - Cơ chế đóng khung gói tin: Gửi 4 bytes độ dài `Int` + mảng byte `UTF-8 JSON`, xử lý triệt để hiện tượng dính gói (Packet Framing / Fragmentation) trên luồng TCP.

3. **Tự động Dò tìm Máy chủ bằng UDP Broadcast (UDP Auto-Discovery - Cổng 8889)**:
   - Client không cần phải gõ địa chỉ IP thủ công: Chỉ cần nhấn **"🔍 Dò tìm Server"**, Client sẽ gửi gói tin UDP Broadcast (`DISCOVER_LIBRARY_SERVER`) tới địa chỉ `255.255.255.255:8889`.
   - Máy chủ `DiscoveryServer` lắng nghe trên cổng UDP 8889 lập tức phản hồi gói tin chứa IP và cổng TCP 8888 để Client tự động điền và kết nối tức thì.

4. **Kiểm tra Nhịp Tim Socket & Đo Độ Trễ Mạng Khứ Hồi (RTT Ping/Pong Heartbeat)**:
   - Luồng ngầm định kỳ gửi gói tin `PING` mang timestamp của client đến Server và nhận gói tin `PONG` phản hồi.
   - Đo đạc chính xác thời gian khứ hồi (Round-Trip Time - RTT tính bằng mili-giây) và hiển thị trực tiếp bằng huy hiệu màu (Xanh: `<50ms`, Vàng: `50-150ms`, Đỏ: `>150ms`) ngay trên thanh tiêu đề ứng dụng.

5. **Bộ Soi Gói Tin Mạng Thời Gian Thực (Mini-Wireshark Packet Inspector)**:
   - Bảng giám sát tích hợp trực tiếp ngay trong ứng dụng JavaFX, tự động bắt tất cả các gói tin mạng chạy qua tầng Socket:
     - Giao thức: `TCP`, `UDP`, `HTTP`.
     - Chiều truyền: `TX ➔` (Truyền đi) và `RX ⬅` (Nhận về).
     - Chi tiết: Timestamp chính xác mili-giây, Endpoint (IP:Port), Tên lệnh tóm tắt, Kích thước gói tin (Bytes).
     - Bộ lọc nhanh: Tất cả, Chỉ TCP, Chỉ UDP, ô tìm kiếm từ khóa payload theo thời gian thực.
     - Khung xem chi tiết **Packet Inspector Detail**: Giao diện Terminal tối màu font `Consolas` hiển thị cấu trúc chuỗi JSON hoặc Ciphertext thực tế chạy trên đường truyền.
     - Nút **Tạm dừng / Tiếp tục soi** và nút **Xóa log**.

6. **Mã Hóa Đường Truyền & Chống Nghe Lén (Hybrid Cryptography: RSA-2048 + AES-256)**:
   - Bảo mật kênh truyền Socket theo tiêu chuẩn TLS/HTTPS:
     - **Handshake Bắt tay RSA-2048**: Server khởi tạo cặp khóa RSA; Client gửi lệnh `HANDSHAKE_INIT` để lấy Public Key, sinh khóa phiên đối xứng ngẫu nhiên AES-256, mã hóa khóa này bằng RSA Public Key và gửi về Server qua `HANDSHAKE_EXCHANGE`.
     - **Mã hóa Dòng Dữ liệu AES-256 CBC**: Mỗi gói tin Request/Response được mã hóa khối đối xứng với vector khởi tạo **Random IV 16 bytes** riêng biệt cho từng gói tin (chống tấn công Replay / Pattern Analysis).
     - **Công tắc Toggle trực quan**: Cho phép Bật/Tắt chế độ mã hóa trực tiếp trên tab Mạng:
       - Khi *Tắt (Plaintext)*: Mini-Wireshark soi thấy chuỗi JSON rõ ràng.
       - Khi *Bật (Encrypted)*: Mọi gói tin đổi thành `🔒 ENCRYPTED`, payload trở thành chuỗi Ciphertext vô nghĩa, ngăn chặn hoàn toàn việc bắt trộm mật khẩu và dữ liệu bằng Wireshark trên mạng LAN.

7. **Cổng Web Di Động Tích Hợp (Embedded HTTP Server - Cổng 8080), REST API & Mã QR**:
   - Máy chủ tích hợp sẵn Web Server nội bộ (sử dụng `com.sun.net.httpserver.HttpServer`) chạy độc lập trên cổng `8080`.
   - Cung cấp trang Web Responsive HTML5/CSS3 tương thích hoàn hảo với điện thoại Smartphone (tra cứu danh mục sách, xem ảnh bìa, tải E-Book PDF, kiểm tra tồn kho khả dụng, hỏi Trợ lý AI, thanh toán tiền phạt QR và xem số socket đang online) mà **không cần cài đặt JavaFX Client**.
   - Cung cấp các endpoint REST API & Web: `/`, `/pay`, `/api/stats`, `/api/books`, `/api/books/assets`, `/api/books/cover`, `/api/books/ebook`, `/api/sessions`, `/api/ai-chat`, `/api/fines/status` và `/api/fines/pay`.
   - Tích hợp thư viện `ZXing` tạo **Mã QR Code** động chứa đường dẫn LAN của Server: Người dùng chỉ cần đưa camera điện thoại quét mã QR là mở được trang Web hoặc Cổng Thanh Toán Di Động ngay lập tức.

8. **Trợ Lý AI Chatbot Tra Cứu Sách Thông Minh (SmartLib AI Assistant - Hybrid Architecture)**:
   - **Kiến trúc AI Kép (Hybrid Dual-Engine)**:
     - **Google Gemini 1.5 Flash (Chế độ Toàn Năng)**: Khi cấu hình API Key (miễn phí), AI được cấp toàn bộ Context dữ liệu thực tế từ CSDL thư viện để trả lời câu hỏi về sách với độ chính xác 100%, đồng thời có khả năng đàm thoại tự do, trả lời mọi kiến thức mở rộng ngoài sách (lập trình, khoa học, đời sống, học tập,...).
     - **Local NLP Engine (Chế độ Offline An Toàn)**: Khi không có internet hoặc chưa có key, hệ thống tự động fallback về bộ máy phân tích ý định (Intent Classification) nội bộ, tra cứu trực tiếp MySQL/InMemoryStore mà không cần mạng.
   - **Cấu hình API Key Tiện Lợi**:
     - Dán key trực tiếp qua nút **"🔑 Cài đặt Gemini API"** trên giao diện ứng dụng.
     - Hoặc lưu vào file `gemini.key` tại thư mục gốc / biến môi trường `GEMINI_API_KEY`.
   - **Giao thức Mạng Socket**: Toàn bộ luồng hỏi đáp AI truyền qua TCP Socket (`Request("AI_CHAT_QUERY", prompt)` và `Response.success("AI_RESPONSE", answer)`).
   - **Tích hợp An ninh Mạng**: Gói tin AI được Mini-Wireshark Packet Inspector ghi nhận đầy đủ và tự động mã hóa AES-256 khi kích hoạt chế độ bảo mật chống nghe lén.
   - **Giao diện Trực quan**: Hỗ trợ mọi vai trò (Đặc biệt là Độc giả - USER), có thanh câu hỏi gợi ý nhanh (Quick Pills), huy hiệu hiển thị trạng thái `✨ Google Gemini 1.5 Flash (Online)` hoặc `🟢 Local NLP Engine (Offline)` và hiệu ứng đang xử lý.

9. **Mô Phỏng Môi Trường Mạng & Độ Trễ Jitter (Network Latency Simulator)**:
   - Thanh trượt điều khiển mô phỏng độ trễ đường truyền từ `0 ms` đến `500 ms` và dao động `Jitter (±20ms)` thời gian thực.
   - Thể hiện trực quan sự thay đổi của mạng LAN thực tế và tác động tức thì lên huy hiệu RTT của các máy Client đang kết nối.

10. **Cơ Chế Phòng Thủ DoS & Giới Hạn Tần Suất Yêu Cầu (Rate Limiting Defense)**:
   - Tự động kiểm soát tần suất gửi yêu cầu của từng IP/Session trong cửa sổ thời gian 1 giây.
   - Giới hạn an toàn: Tối đa **15 requests/giây**. Nếu Client spam yêu cầu vượt ngưỡng (Request Flooding), Server sẽ tự động chặn và trả về lỗi `429 Too Many Requests` an toàn.
   - Đi kèm nút **"⚡ Test bắn DoS thử"** gửi 25 yêu cầu dồn dập trong 200ms để minh họa trực quan tính năng phòng vệ trước giảng viên.

11. **Bảng Theo Dõi & Quản Lý Phiên Socket Trực Tiếp (Active TCP Sessions Table)**:
    - Bảng giám sát chi tiết danh sách tất cả các Socket Client đang kết nối: Session ID, Địa chỉ IP, Cổng Port, Tên đăng nhập, Vai trò, Thời gian kết nối, Tổng số Request đã thực hiện, Lệnh mạng gần nhất.
    - Tính năng **"⛔ Ngắt kết nối Client (Kick Session)"**: Cho phép Quản trị viên đóng Socket của một Client bất kỳ từ xa.

12. **Kênh Chat Nội Bộ & Phát Sóng Sự Kiện Đa Luồng Theo Vai Trò (Role-Based Live Event Broadcast)**:
    - Kênh lắng nghe thời gian thực qua Socket riêng (`ChatClientListener` - `REGISTER_CHAT_LISTENER`) tự động nhận diện vai trò thực tế của người dùng trên `ChatManager`:
      - **`ADMIN` & `STAFF`**: Nhận toàn bộ tin nhắn chat nội bộ ca trực (`CHAT`) và sự kiện hệ thống (`SYSTEM`, `SYNC_*`).
      - **`USER` (Độc giả)**: Tự động nhận các sự kiện đồng bộ thời gian thực (`SYNC_BOOKS`, `SYNC_FINES`, `SYNC_RESERVATIONS`, `SYNC_READERS`) để cập nhật kho sách/trạng thái thanh toán QR tức thì, đồng thời lọc bỏ hoàn toàn tin nhắn chat nội bộ của nhân viên.

13. **Truyền Tải Tệp Tin Nhị Phân Qua TCP Socket (Chunked File Streaming - E-Book PDF & Ảnh Bìa Sách)**:
    - **Quản lý lưu trữ tập trung (`FileStorageService`)**: Lưu trữ ảnh bìa sách (`covers/`) và bản đọc thử E-Book PDF (`ebooks/`) tại thư mục `library_files/` trên Server; tự động khởi tạo ảnh bìa PNG chuyên biệt (`300×420`, thiết kế theo **15 bảng màu thể loại**) cho **toàn bộ 105+ đầu sách** (và tự động tạo bìa khi thêm đầu sách mới) cùng E-Book PDF mẫu nhiều trang trên cả 15 thể loại.
    - **Giao thức Streaming phân mảnh (`UPLOAD_FILE_INIT`, `UPLOAD_FILE_CHUNK`, `UPLOAD_FILE_COMPLETE`, `DOWNLOAD_FILE_INIT`, `DOWNLOAD_FILE_CHUNK`, `GET_BOOK_ASSETS_INFO`)**: Chia nhỏ tệp tin thành các chunk (`2 KB` - `32 KB` theo kích thước tệp), truyền tải an toàn qua kênh TCP Socket có hỗ trợ mã hóa **AES-256**, được ghi nhận trực quan trên **Mini-Wireshark (`PacketInspector`)** và miễn đếm ngưỡng giới hạn DoS 15 req/s cho các chunk đã xác thực.
    - **Hiển thị trực quan trên JavaFX & Mobile Web Portal**: Thanh tiến trình (`ProgressBar`) cùng tốc độ truyền thực tế (`KB/s`) ngay trên giao diện, hỗ trợ nhấn vào ảnh bìa thu nhỏ để **phóng to xem chi tiết**, đồng thời cấp phát trực tiếp ảnh bìa và E-Book PDF qua HTTP `/api/books/cover` & `/api/books/ebook` trên Cổng Web Di Động.

14. **Bảo Mật Phiên 3 Lớp: Băm Mật Khẩu BCrypt + Session Token HMAC-SHA256 (RBAC Socket) + 2FA TOTP QR**:
    - **Băm mật khẩu một chiều (`BCrypt` kèm Salt)**: Tự động băm mật khẩu khi đăng ký (`REGISTER`), tạo/sửa/đặt lại mật khẩu tài khoản; đồng thời nâng cấp ngầm các tài khoản seed cũ sang `$2a$10$...` ngay sau lần đăng nhập hợp lệ đầu tiên (*Lazy Migration*).
    - **Token phiên ký số (`HMAC-SHA256 Session Token`) & Phân quyền RBAC tầng Socket (`ClientHandler`)**:
      - Mỗi lần đăng nhập cấp `SessionToken` ký HMAC-SHA256 có thời hạn (`TTL`) gắn chặt với `sessionId` và đính kèm tự động qua `Request.token` trên `SocketClient` (soi thấy trực tiếp trên **Mini-Wireshark**).
      - Chặn ngay ở tầng Socket các kết nối chưa xác thực (`401 Unauthorized`), token giả mạo/hết hạn/đã thu hồi (`LOGOUT` hoặc bị `KICK_SESSION`), và chặn lệnh vượt quyền (`403 Forbidden` khi `USER` gọi lệnh `STAFF`/`ADMIN` hoặc `STAFF` gọi lệnh `ADMIN`).
    - **Xác thực 2 lớp 2FA TOTP chuẩn RFC 6238 (Google Authenticator)**: Nút **`🛡️ 2FA`** ngay trên thanh công cụ cho phép bật/tắt tùy chọn (mặc định tắt để tiện demo nhanh), hiển thị **mã QR Code** chuẩn `otpauth://totp/SmartLib:...` để quét bằng **Google Authenticator / Microsoft Authenticator** và xác thực 2 bước (`LOGIN` ➔ `2FA_REQUIRED` ➔ `VERIFY_2FA`).

---

### B. Phân Hệ Nghiệp Vụ Quản Lý Thư Viện (Library Management System)

1. **Xác Thực & Phân Quyền 3 Cấp Độ (Role-Based Access Control - RBAC)**:
   - **`ADMIN` (Quản trị viên)**: Toàn quyền truy cập tất cả các phân hệ, bao gồm Giám sát Mạng, Quản lý Nhân viên, Cấu hình Giả lập Mạng & DoS.
   - **`STAFF` (Thủ thư)**: Quản lý sách, quản lý độc giả, lập phiếu mượn/trả, đặt trước sách, thu tiền phạt và tham gia Chat nội bộ.
   - **`USER` (Độc giả)**: Chỉ truy cập màn hình Cổng Độc Giả riêng ("Sách Của Tôi"), tra cứu danh mục sách cá nhân và gia hạn mượn; tự động ẩn toàn bộ thanh điều hướng nội bộ.

2. **Đăng Ký Độc Giả Tự Động (Reader Self-Registration)**:
   - Màn hình Đăng nhập tích hợp tab chuyên biệt **"ĐĂNG KÝ ĐỘC GIẢ"**, cho phép bạn đọc tự tạo tài khoản mới (vai trò mặc định `USER`) và tự động liên kết thẻ thư viện.

3. **Cổng Độc Giả (USER Portal - Tự Phục Vụ: Mượn, Đặt Trước, Gia Hạn, Trả Sách, Hóa Đơn QR & Hồ Sơ Cá Nhân)**:
   - Tại **`📖 Kho Sách & E-Book`**: Độc giả (`USER`) có thể bấm **`📚 Mượn Sách Này`** (chọn thời hạn 7/14/30 ngày, tự động trừ tồn kho và tạo phiếu mượn gắn với thẻ độc giả), **`📌 Đặt Trước Sách`**, hoặc xuất danh sách sách CSV (**`📥 Xuất CSV`** qua `EXPORT_BOOKS_CSV`).
   - Tại **`📖 Sách Của Tôi`** (giao diện 3 Tab trực quan):
     - **Tab `📚 Phiếu Mượn & Gia Hạn`**: Tổng hợp các sách đang mượn, quá hạn hoặc đã trả (tài khoản mới có sẵn 1 phiếu đang mượn + 1 phiếu quá hạn mẫu `15.000 VNĐ`), hỗ trợ **`🔄 Gia hạn +7 ngày`**, **`↩ Trả Sách`**, **`📥 Tải E-Book PDF`** và **`💳 Thanh toán QR Phạt`**.
     - **Tab `📌 Đơn Đặt Trước Của Tôi`**: Theo dõi trạng thái đơn đặt trước (`PENDING` / `NOTIFIED` / `FULFILLED` / `CANCELLED`) và nút **`❌ Hủy Đặt Trước`** chính chủ (`SELF_CANCEL_RESERVATION`, Server chặn chéo quyền `403`).
     - **Tab `🧾 Lịch Sử Phạt & Hóa Đơn QR`**: Xem toàn bộ các khoản phạt (`UNPAID` / `PAID`), lý do trễ hạn và bấm **`💳 Thanh Toán QR`** trực tiếp cho các khoản phạt chưa đóng.
   - Tại **`👤 Hồ sơ`** (thanh Topbar, hỗ trợ mọi vai trò `USER` / `STAFF` / `ADMIN`): Cho phép xem/cập nhật Họ tên, SĐT, Email, Địa chỉ (đồng bộ cả bảng `users` và `readers`) và **Đổi mật khẩu an toàn** (`CHANGE_MY_PASSWORD`, xác thực mật khẩu cũ + băm BCrypt).

4. **Quản Lý Danh Mục Sách & Tài Nguyên Số (Book Management & Digital Assets)**:
   - Thêm, sửa, xóa đầu sách với đầy đủ thuộc tính: Mã sách, Tiêu đề, Tác giả, Thể loại, Năm xuất bản, Mã ISBN, Tổng số lượng và Số lượng khả dụng (`availableCopies`).
   - Tìm kiếm sách thời gian thực theo từ khóa Tiêu đề, Tác giả hoặc Thể loại.
   - **Xem trước Ảnh bìa & Truyền tải E-Book qua Socket**: Hỗ trợ Thủ thư/Admin tải lên ảnh bìa (`PNG/JPG`) và file `E-Book PDF` lên Server qua TCP Socket phân mảnh; mọi tài khoản (bao gồm Độc giả `USER`) đều xem được ảnh bìa và tải E-Book kèm thanh tiến trình tốc độ `KB/s`.

5. **Quản Lý Độc Giả (Reader Management)**:
   - Quản lý hồ sơ độc giả: Mã thẻ, Họ tên, Số điện thoại, Email, Địa chỉ, Ngày tạo thẻ và Trạng thái thẻ (`ACTIVE`, `SUSPENDED`).
   - Thêm mới, chỉnh sửa thông tin và tìm kiếm độc giả nhanh chóng.

6. **Quản Lý Mượn & Trả Sách (Circulation Management)**:
   - **Lập phiếu mượn**: Cho phép mượn nhiều sách cùng lúc trên một phiếu mượn; hệ thống tự động kiểm tra số lượng tồn và trừ `availableCopies` trong CSDL.
   - **Trả sách**: Nhận lại sách, tự động khôi phục số lượng tồn kho và cập nhật ngày trả thực tế.
   - **Gia hạn sách tại quầy**: Gia hạn thêm 7 ngày chỉ với 1 click.

7. **Quản Lý Đặt Trước Sách (Reservation Engine)**:
   - Khi một đầu sách đã hết bản khả dụng (`availableCopies == 0`), độc giả có thể gửi yêu cầu đặt trước sách.
   - Khi có độc giả khác trả cuốn sách đó về kho, hệ thống tự động phát hiện và gửi thông báo ưu tiên tới người đặt trước qua kênh thông báo nội bộ.

8. **Quản Lý Tiền Phạt & Cổng Thanh Toán Mã Quét QR (`SmartLib QR Pay`)**:
   - Tự động tính tiền phạt khi trả sách quá hạn quy định (mặc định: **5.000 VNĐ / ngày trễ**).
   - Lập phiếu phạt vi phạm và hỗ trợ 2 hình thức thu phí:
     - **Thu tiền mặt tại quầy** (`💵 Thu tiền phạt`).
     - **Thanh toán qua Mã Quét QR Kép (`📲 Thanh toán QR`)**:
       - *Chế độ QR Thanh toán LAN (Tự đồng bộ)*: Sinh mã QR mở trang Mobile Checkout (`/pay?fineId=...&token=...`) qua Embedded HTTP Server cổng `8080`. Khi người dùng quét bằng điện thoại và xác nhận thanh toán, Server lập tức cập nhật CSDL và phát sóng sự kiện `SYNC_FINES` qua TCP Socket để giao diện JavaFX Desktop tự động chuyển trạng thái `PAID` theo thời gian thực.
       - *Chế độ VietQR Ngân hàng 24/7 (EMVCo NAPAS)*: Tự động sinh chuỗi QR chuyển khoản chuẩn EMVCo + CRC-16/CCITT-FALSE tương thích mọi ứng dụng ngân hàng Việt Nam (MB Bank, VCB, BIDV, Techcombank, ACB...), điền sẵn số tiền và nội dung chuyển khoản; hỗ trợ cấu hình tài khoản ngân hàng nhận tiền qua nút **`⚙️ TK Nhận QR`**.

9. **Bảng Thống Kê Dashboard & Biểu Đồ Trực Quan (Analytics Dashboard)**:
   - 4 Thẻ số liệu tổng quan: Tổng đầu sách, Số sách đang sẵn sàng cho mượn, Tổng số độc giả, Số phiếu mượn đang hoạt động.
   - **Biểu đồ tròn (PieChart)**: Phân bổ cơ cấu sách theo từng thể loại văn học, khoa học, kỹ thuật, lịch sử...
   - **Biểu đồ cột (BarChart)**: Top các cuốn sách được bạn đọc mượn nhiều nhất trong hệ thống kèm Tooltip hiển thị số lượt mượn.
   - Bảng theo dõi các giao dịch mượn/trả phát sinh gần đây nhất.

10. **Chế Độ Giao Diện Kép (Dark Mode / Light Mode)**:
    - Nút chuyển đổi giao diện **Sáng / Tối (Dark Palette)** trên thanh Navigation Bar với bộ màu hiện đại, êm mắt, chuẩn phẳng (Flat UI).

11. **Cơ Chế Cơ Sở Dữ Liệu Kép Linh Hoạt (MySQL + In-Memory Fallback)**:
    - Tự động kết nối cơ sở dữ liệu MySQL qua connection pool `HikariCP`.
    - **Cơ chế Fallback thông minh**: Nếu máy tính chưa bật MySQL Server hoặc sai mật khẩu, hệ thống tự động chuyển sang chế độ dữ liệu trong bộ nhớ (`InMemoryStore`) mà **không làm sập phần mềm**, giúp sinh viên dễ dàng demo ngay cả khi gặp sự cố CSDL!

---

## 📂 3. Cấu Trúc Thư Mục Dự Án

```
.
├── pom.xml                                      # Quản lý thư viện Maven (JavaFX, Jackson, ZXing, HikariCP, JUnit 5)
├── sql/
│   └── schema.sql                               # Kịch bản DDL MySQL: Tạo bảng & dữ liệu mẫu hoàn chỉnh
└── src/
    ├── main/
    │   ├── java/com/library/
    │   │   ├── client/                          # [PHÂN HỆ CLIENT - JAVAFX]
    │   │   │   ├── ClientApp.java               # Lớp khởi chạy ứng dụng JavaFX Client
    │   │   │   ├── controller/
    │   │   │   │   ├── LoginController.java     # Điều khiển Đăng nhập, Đăng ký độc giả & UDP Discovery
    │   │   │   │   └── MainController.java      # Điều khiển toàn bộ màn hình Dashboard, Sách, Mạng, Chat, Soi gói tin
    │   │   │   ├── net/
    │   │   │   │   ├── SocketClient.java        # TCP Client: Quản lý Socket, Bắt tay RSA/AES, Đo Ping RTT
    │   │   │   │   ├── DiscoveryClient.java     # UDP Client: Broadcast tìm Server trong mạng LAN
    │   │   │   │   ├── PacketInspector.java     # Engine thu thập gói tin thời gian thực (Mini-Wireshark)
    │   │   │   │   └── ChatClientListener.java  # Luồng lắng nghe thông điệp Chat đẩy từ Server
    │   │   │   └── util/
    │   │   │       └── QRCodeUtils.java         # Tiện ích sinh ảnh mã QR Code bằng ZXing
    │   │   │
    │   │   ├── common/                          # [GIAO THỨC & MÔ HÌNH CHUNG]
    │   │   │   ├── model/                       # Data Models (Book, Reader, Borrowing, Reservation, Fine, NetworkPacket,...)
    │   │   │   └── protocol/
    │   │   │       ├── Request.java             # Cấu trúc gói tin Yêu cầu
    │   │   │       ├── Response.java            # Cấu trúc gói tin Phản hồi
    │   │   │       ├── NetworkUtils.java        # Xử lý đóng gói mảng byte JSON qua DataStream
    │   │   │       ├── CryptoUtils.java         # Mật mã học: Cặp khóa RSA-2048 & Mã hóa đối xứng AES-256 CBC
    │   │   │       └── VietQRUtils.java         # Sinh mã VietQR chuẩn EMVCo/NAPAS 247 (CRC-16) & SVG QR
    │   │   │
    │   │   └── server/                          # [PHÂN HỆ SERVER - MÁY CHỦ SOCKET]
    │   │       ├── ServerApp.java               # Lớp khởi chạy TCP Server, UDP Server & Embedded HTTP Server
    │   │       ├── config/
    │   │       │   └── DatabaseConfig.java      # Cấu hình kết nối MySQL và cơ chế chuyển đổi InMemory
    │   │       ├── dao/
    │   │       │   └── InMemoryStore.java       # Bộ nhớ giả lập CSDL tự động khi không có MySQL
    │   │       ├── net/
    │   │       │   ├── ClientHandler.java       # Xử lý đa luồng, Bắt tay RSA, Giải mã AES, Xác thực Token HMAC/RBAC & Rate Limiting
    │   │       │   ├── ClientSessionManager.java# Quản lý danh sách các Socket Client đang trực tuyến & thu hồi phiên khi Kick
    │   │       │   ├── DiscoveryServer.java     # UDP Server: Lắng nghe broadcast cổng 8889 và trả lời IP/Port
    │   │       │   ├── EmbeddedHttpServer.java  # HTTP Server: Cấp phát Web Portal, Ảnh bìa/E-Book (/api/books/*), Checkout QR (/pay) & REST API cổng 8080
    │   │       │   ├── ChatManager.java         # Quản lý phòng chat và phát sóng sự kiện đa luồng theo vai trò
    │   │       │   └── NetworkSimulationConfig.java # Cấu hình độ trễ mạng giả lập & chống DoS
    │   │       └── service/
    │   │           ├── LibraryService.java      # Xử lý toàn bộ logic nghiệp vụ thư viện, 2FA & truyền tải chunked file
    │   │           ├── SecurityAuthService.java # Băm BCrypt, ký/thu hồi HMAC-SHA256 Token, RBAC Socket & 2FA TOTP RFC 6238
    │   │           ├── FileStorageService.java  # Lưu trữ Ảnh bìa/E-Book PDF, sinh tệp mẫu & phiên upload/download phân mảnh
    │   │           ├── PaymentConfig.java       # Cấu hình tài khoản VietQR nhận tiền & phiên giao dịch QR Pay
    │   │           ├── AiChatbotService.java    # Xử lý ngôn ngữ tự nhiên (NLP) & tra cứu sách thông minh cho AI
    │   │           └── GeminiApiClient.java     # Kết nối Google Gemini API (REST v1beta) & quản lý Key
    │   │
    │   └── resources/
    │       ├── css/
    │       │   ├── style.css                    # Bộ giao diện Modern Flat UI (Chế độ Sáng)
    │       │   └── style-dark.css               # Bộ giao diện Dark Palette (Chế độ Tối)
    │       └── com/library/client/views/
    │           ├── LoginView.fxml               # Màn hình Đăng nhập, Xác thực 2FA, Đăng ký Độc giả & Dò tìm Server
    │           └── MainView.fxml                # Màn hình chính Dashboard, Quản lý, 2FA QR, QR Pay, Chatbot AI & Mini-Wireshark
    │
    └── test/java/com/library/                   # [BỘ KIỂM THỬ TỰ ĐỘNG - 67/67 TESTS PASS]
        ├── client/
        │   ├── MainViewLoadTest.java            # Kiểm tra tải và ánh xạ FXML an toàn
        │   ├── net/
        │   │   ├── PacketInspectorTest.java     # Kiểm tra động cơ thu thập gói tin mạng
        │   │   └── SocketEncryptionTest.java    # Kiểm tra vòng lặp Plaintext ➔ Handshake RSA ➔ Mã hóa AES
        │   └── util/
        │       └── QRCodeUtilsTest.java         # Kiểm tra tạo ma trận mã QR Code
        ├── common/protocol/
        │   ├── CryptoUtilsTest.java             # Kiểm tra thuật toán RSA-2048, AES-256 và Random IV
        │   ├── NetworkUtilsTest.java            # Kiểm tra tuần tự hóa dữ liệu JSON qua luồng mạng
        │   └── VietQRUtilsTest.java             # 4 bài test chuẩn EMVCo NAPAS 247, CRC-16/CCITT & QR SVG
        └── server/
            ├── SeedDatabaseTest.java            # Kiểm tra nạp CSDL và cơ chế In-Memory fallback
            ├── net/
            │   ├── DiscoveryNetTest.java        # Kiểm tra mạng UDP Discovery tự động
            │   ├── EmbeddedHttpServerTest.java  # Kiểm tra HTTP Server, Mobile Checkout /pay, Ảnh bìa/E-Book & REST API (6 tests)
            │   └── SocketFileTransferAndBroadcastTest.java # Kiểm tra truyền tải file phân mảnh AES & lọc Broadcast theo vai trò (3 tests)
            └── service/
                ├── AiChatbotServiceTest.java    # 7 bài test NLP AI: Tồn kho, Tác giả, Thể loại, Top sách, Quy chế phạt,...
                ├── GeminiApiClientTest.java     # 3 bài test Google Gemini API: Key management, Mock handling & Fallback
                ├── LibraryServiceTest.java      # 23 bài test nghiệp vụ mượn, trả, gia hạn, QR Payment & phạt,...
                └── SocketSecurityAuthTest.java  # 7 bài test BCrypt, HMAC Token/Tamper, RBAC Socket 401/403, Kick/Logout, 2FA TOTP, USER Self-Service & Hồ sơ/Đặt trước/Phạt/CSV (7 tests)
```

---

## ⚙️ 4. Hướng Dẫn Cài Đặt & Khởi Chạy

### Yêu cầu môi trường:
* **JDK**: Java 17 trở lên.
* **Build Tool**: Apache Maven 3.8+.
* **Cơ sở dữ liệu**: MySQL 8.0+ (Tùy chọn: Nếu không bật MySQL, hệ thống tự chạy In-Memory mượt mà).

---

### Cách 1: Chạy Thử Nghiệm Trên 1 Máy (Localhost)

1. **Khởi tạo CSDL MySQL (Nếu có)**:
   - Mở MySQL Workbench hoặc CLI.
   - Mở và chạy file [`sql/schema.sql`](file:///d:/VKU/VKU/5/LTM/Project/Final/sql/schema.sql) để tạo CSDL `library_db` cùng tài khoản và dữ liệu mẫu.

2. **Khởi chạy Server**:
   Mở cửa sổ Terminal thứ nhất:
   ```bash
   mvn exec:java
   ```
   *(Hoặc chỉ định rõ class chính: `mvn exec:java "-Dexec.mainClass=com.library.server.ServerApp"`)*  
   *(Nếu mật khẩu MySQL khác `123456`, truyền tham số: `"-Ddb.user=root"` `"-Ddb.pass=mat_khau_cua_ban"`)*

3. **Khởi chạy Client**:
   Mở cửa sổ Terminal thứ hai:
   ```bash
   mvn javafx:run
   ```

4. **Tài khoản mặc định đăng nhập hệ thống**:
   | Vai trò | Tên đăng nhập | Mật khẩu | Phân quyền truy cập |
   | :--- | :--- | :--- | :--- |
   | **Quản Trị Viên (ADMIN)** | `admin` | `admin123` | Toàn quyền (Quản trị hệ thống, Quản lý nhân viên, Giám sát mạng & Giả lập DoS) |
   | **Thủ Thư (STAFF)** | `staff` | `staff123` | Nghiệp vụ thư viện (Sách, Độc giả, Mượn trả, Đặt trước, Tiền phạt, Chat nội bộ) |
   | **Độc Giả (USER)** | Tự đăng ký hoặc `reader` | Tự đặt | Cổng độc giả "Sách Của Tôi" (Tra cứu sách đang mượn, Gia hạn mượn trực tuyến) |

---

### Cách 2: Chạy Trên 2 Máy Khác Nhau Qua Mạng LAN / Wi-Fi

1. **Chuẩn bị mạng**: Kết nối cả Máy 1 (Server) và Máy 2 (Client) vào cùng một mạng Wi-Fi hoặc trạm phát Hotspot từ điện thoại.
2. **Kiểm tra IP Máy 1 (Server)**:
   - Trên Máy 1, mở PowerShell/CMD và gõ: `ipconfig`.
   - Tìm dòng `IPv4 Address` (Ví dụ: `192.168.1.15`).
3. **Mở tường lửa Firewall**: Cho phép cổng TCP `8888`, UDP `8889` và HTTP `8080` giao tiếp qua Windows Firewall trên Máy 1.
4. **Khởi chạy Server trên Máy 1**:
   ```bash
   mvn exec:java
   ```
5. **Khởi chạy Client trên Máy 2**:
   ```bash
   mvn javafx:run
   ```
   - Tại màn hình Đăng nhập của Máy 2: Nhấn ngay nút **"🔍 Dò tìm Server"**.
   - Client tự động gửi gói tin UDP broadcast trong mạng LAN, tìm ra Máy 1 (`192.168.1.15:8888`) và tự điền vào form mà **không cần người dùng phải gõ tay**!
   - Nhập tài khoản và nhấn Đăng nhập để sử dụng.

---

## 🎬 5. Kịch Bản Demo Nổi Bật Khi Báo Cáo Trước Giảng Viên

Dưới đây là 7 kịch bản demo mẫu thể hiện trọn vẹn toàn bộ các tính năng cốt lõi của môn học Lập Trình Mạng:

### Kịch bản 1: Tự động phát hiện Máy chủ qua UDP Broadcast (Port 8889)
* **Thao tác**: Tại màn hình Đăng nhập của Client, để trống ô Host và Port. Nhấn nút **"🔍 Dò tìm Server"**.
* **Hiện tượng**: Client phát gói tin UDP Broadcast tìm Server trong mạng LAN. Trong chưa đầy 0.5 giây, địa chỉ IP và Cổng của máy chủ tự động xuất hiện trên màn hình kèm thông báo màu xanh.

### Kịch bản 2: Bảng Soi Gói Tin Mạng Thời Gian Thực (Mini-Wireshark Packet Inspector)
* **Thao tác**: Đăng nhập tài khoản `admin`. Nhấn vào tab **"Mạng"**, cuộn xuống bảng **Mini-Wireshark Packet Inspector**.
* **Hiện tượng**: Mọi thao tác click chuột trên ứng dụng (như tra cứu sách, làm mới danh sách, đăng nhập, đo ping) đều lập tức xuất hiện từng dòng gói tin TCP `TX ➔` (gửi đi) và `RX ⬅` (nhận về).
* **Điểm nhấn**: Nhấp vào một gói tin bất kỳ để giảng viên xem toàn bộ cấu trúc chuỗi JSON thực tế đang chạy trên đường dây mạng ở khung Terminal phía dưới. Thử bấm lọc `TCP`, `UDP`, tìm kiếm từ khóa hoặc bấm Tạm dừng/Tiếp tục.

### Kịch bản 3: Mã Hóa Đường Truyền Socket Hybrid RSA-2048 + AES-256 & Chống Nghe Lén
* **Thao tác**:
  1. Ban đầu để chế độ mặc định *Plaintext*: Bấm tra cứu sách hoặc đăng nhập, chỉ cho giảng viên xem trên bảng Mini-Wireshark các gói tin hiển thị rõ từng trường dữ liệu JSON (nếu có kẻ nghe lén trên mạng LAN sẽ đọc được mật khẩu).
  2. Bấm nút **"🔒 Kích hoạt Mã hóa AES-256"**: Ứng dụng thực hiện Bắt tay Handshake (Server cấp RSA Public Key ➔ Client sinh khóa AES-256 mã hóa gửi về Server). Trạng thái chuyển sang màu xanh: `[🔒 ĐÃ BẢO MẬT (RSA-2048 + AES-256)]`.
  3. Bấm nút **"🧪 Gửi thử Gói tin"** hoặc thử mượn/trả sách: Trên bảng Mini-Wireshark, các gói tin đổi thành `🔒 ENCRYPTED`. Khi nhấp vào xem chi tiết, toàn bộ dữ liệu đã được mã hóa thành Ciphertext bí mật với Random IV 16-byte, kẻ nghe lén trên mạng LAN hoàn toàn không thể giải mã được!

### Kịch bản 4: Cổng Web Di Động (HTTP Server 8080) & Quét Mã QR Bằng Điện Thoại
* **Thao tác**: Mở tab **"Mạng"**, nhấn nút **"📲 QR Di Động"**.
* **Hiện tượng**: Một cửa sổ hiển thị **Mã QR Code** động chứa địa chỉ LAN của máy chủ (ví dụ `http://192.168.1.15:8080`).
* **Trình diễn**: Lấy camera điện thoại di động quét mã QR: Trình duyệt điện thoại lập tức mở ra trang Web Responsive tra cứu đầu sách trực tuyến, xem số lượng sách khả dụng và số socket đang online thời gian thực mà không cần cài đặt JavaFX Client!

### Kịch bản 5: Giả Lập Môi Trường Mạng (Latency Slider) & Phòng Vệ Tấn Công DoS (Rate Limiting)
* **Thao tác 1 (Giả lập trễ)**: Kéo thanh trượt **Độ trễ mạng** lên `250 ms`, tích chọn `Mô phỏng Jitter (±20ms)` và bấm **"⚙️ Áp dụng cấu hình"**. Quan sát huy hiệu Ping trên góc phải ứng dụng chuyển từ màu xanh `<5ms` sang màu đỏ `~260ms`.
* **Thao tác 2 (Phòng vệ DoS)**: Bấm nút **"⚡ Test bắn DoS thử"**: Ứng dụng gửi liên tục 25 request trong tích tắc. Server kích hoạt thuật toán Rate Limiting (chặn trên 15 req/s) và trả về thông báo lỗi phòng vệ an toàn `429 Too Many Requests`, chứng minh hệ thống không bị treo hoặc sập.

### Kịch bản 6: Tính Đồng Bộ Dữ Liệu & Đa Luồng Song Song Giữa 2 Máy Client
* **Thao tác**: Chạy 2 Client trên 2 máy tính khác nhau (hoặc mở 2 cửa sổ Client).
  - Máy 1 (Thủ thư) thực hiện cho mượn 1 cuốn sách (ví dụ cuốn "Lập trình Java Socket").
  - Máy 2 (Độc giả) mở xem danh mục sách: Số lượng khả dụng ngay lập tức giảm đi 1 cuốn.
  - Đồng thời, kênh **Chat nội bộ** ở cả hai máy lập tức nhận được thông báo phát sóng từ hệ thống: *"Phiếu mượn #505 vừa được tạo. Kho sách đã cập nhật tự động"*.

### Kịch bản 7: Quản Lý Socket Đang Hoạt Động & Ngắt Kết Nối Client Từ Xa (Kick Session)
* **Thao tác**: Trên tab **"Mạng"** của tài khoản Admin, xem bảng **Active TCP Sockets**. Chọn một phiên làm việc của máy Client khác và nhấn **"⛔ Ngắt kết nối Client"**.
* **Hiện tượng**: Socket của máy Client đó bị Server đóng an toàn lập tức, danh sách phiên tự động cập nhật giảm đi 1, chứng minh khả năng quản trị kết nối tập trung của máy chủ.

### Kịch bản 8: Trợ Lý AI Chatbot Tra Cứu Sách Thông Minh Qua Socket (NLP Intent Engine)
* **Thao tác**:
  1. Đăng nhập với bất kỳ tài khoản nào (kể cả Độc giả `USER`), chọn tab **"🤖 Trợ lý AI Hỏi Sách"**.
  2. Bấm thử các nút gợi ý nhanh:
     - *"🔍 Sách Clean Code"*: AI phản hồi chi tiết sách, số lượng còn trong kho và tác giả Robert C. Martin.
     - *"🏆 Top sách mượn nhiều"*: AI liệt kê bảng xếp hạng 5 cuốn sách có lượt mượn cao nhất.
     - *"📜 Quy chế mượn & phạt"*: AI trình bày quy định mượn tối đa 3 cuốn/14 ngày, phí phạt 5.000 VNĐ/ngày trễ.
  3. Nhập câu hỏi tự do bằng ngôn ngữ tự nhiên: *"Thư viện có sách nào về Lập trình Mạng không?"* hoặc *"Cuốn Web Spring Boot còn sách không?"*.
* **Hiện tượng**: AI phân tích intent, truy vấn trực tiếp CSDL/InMemoryStore qua Socket TCP và phản hồi câu trả lời trực quan kèm tình trạng 🟢 CÒN SÁCH hoặc 🔴 TẠM HẾT SÁCH (kèm hướng dẫn Đặt trước).
* **Điểm nhấn môn Mạng**:
  - Mở tab **"Mạng"**, trên bảng **Mini-Wireshark** sẽ thấy ngay gói tin TCP `AI_CHAT_QUERY` và phản hồi `AI_RESPONSE`.
  - Khi bật **"Mã hóa AES-256"**, toàn bộ câu hỏi và câu trả lời AI đều được mã hóa đối xứng an toàn, ngăn chặn việc theo dõi dữ liệu hỏi đáp trên đường truyền LAN!
  - Trên điện thoại quét mã QR mở **Mobile Web Portal (Cổng 8080)**, người dùng cũng có thể nhập câu hỏi vào ô Trợ lý AI và nhận phản hồi tức thì qua REST API `/api/ai-chat`.

### Kịch bản 9: Thanh Toán Tiền Phạt Qua Mã Quét QR (`SmartLib QR Pay` - VietQR & Đồng Bộ Real-Time)
* **Thao tác**:
  1. Đăng nhập tài khoản `admin` hoặc `staff` vào tab **"💰 Quản lý Tiền phạt"** (hoặc đăng nhập tài khoản Độc giả vào **"📖 Sách Của Tôi"**).
  2. Chọn một phiếu phạt đang ở trạng thái `UNPAID` (ví dụ Phiếu phạt `#6` - `50.000 VNĐ`). Nhấn nút **"📲 Thanh toán QR"**.
  3. Trên hộp thoại **SmartLib QR Pay**:
     - Chế độ **`📱 QR Thanh toán LAN (Tự đồng bộ)`**: Dùng Camera điện thoại hoặc Zalo quét mã QR trên màn hình (hoặc bấm *"🌐 Mở trang thanh toán thử trên trình duyệt"*).
     - Trang Web di động `/pay?fineId=6&token=...` hiện lên kèm thông tin hóa đơn và nút **"✅ XÁC NHẬN THANH TOÁN NGAY"**.
  4. Nhấn xác nhận thanh toán trên điện thoại:
     - Hoặc chuyển sang tab **`🏦 VietQR Ngân hàng 24/7`** để trình diễn mã QR chuẩn EMVCo/NAPAS tương thích App Ngân hàng (cấu hình STK nhận qua **`⚙️ TK Nhận QR`**).
* **Hiện tượng**:
  - Ngay khi điện thoại bấm xác nhận thanh toán qua HTTP `POST /api/fines/pay`, Server cập nhật CSDL, phát sóng sự kiện `SYNC_FINES` qua TCP Socket, hộp thoại trên máy tính **tự động chuyển sang màu xanh `"✅ THANH TOÁN QR THÀNH CÔNG!"`** và bảng tiền phạt lập tức đổi thành `PAID` theo thời gian thực!

### Kịch bản 10: Truyền Tải Ảnh Bìa Sách & E-Book PDF Qua TCP Socket (Chunked File Streaming)
* **Thao tác**:
  1. Đăng nhập tài khoản `admin` hoặc `staff` vào tab **"📚 Quản lý Sách"**, chọn bất kỳ đầu sách nào trong **105+ sách**. Quan sát khung **Kho Tài Nguyên Socket** tự động tải ảnh bìa PNG qua Socket và nhấn thẳng vào ảnh bìa nhỏ để mở hộp thoại **phóng to xem chi tiết**.
  2. Thử nhấn **"🖼️ Up Bìa"** hoặc **"📤 Up E-Book"** để chọn một tệp ảnh/PDF từ máy tính. Quan sát thanh `ProgressBar` và thông số tốc độ truyền (`KB/s`) cập nhật theo từng chunk.
  3. Đăng nhập ở một Client thứ hai bằng tài khoản Độc giả (`USER`) hoặc xem trên **Mobile Web Portal (`8080`)**: vào **"📚 Danh mục Sách"** hoặc **"📖 Sách Của Tôi"**, nhấn **"📥 Tải E-Book"** để tải tệp PDF về máy qua TCP Socket (hoặc nhấn **"📥 Đọc E-Book PDF"** trên trình duyệt điện thoại).
* **Hiện tượng**:
  - Client tự động chia nhỏ tệp thành các chunk (`2 KB` - `32 KB`), gửi qua các lệnh `UPLOAD_FILE_INIT` ➔ `UPLOAD_FILE_CHUNK` ➔ `UPLOAD_FILE_COMPLETE`.
  - Server lưu tệp xuống `library_files/` và phát sóng sự kiện `SYNC_BOOKS` qua `ChatManager`: mọi Client đang kết nối (kể cả tài khoản `USER` qua `ChatClientListener`) tự động làm mới ảnh bìa & thông tin E-Book theo thời gian thực.
  - Trên tab **"🔍 Mạng (Mini-Wireshark)"**, các gói tin chunk hiển thị rõ kích thước và tự động được mã hóa `🔒 AES-256` nếu bật chế độ bảo mật.

### Kịch bản 11: Bảo Mật Phiên 3 Lớp (BCrypt, HMAC Session Token & 2FA Google Authenticator)
* **Thao tác**:
  1. Đăng nhập tài khoản `admin` / `admin123`. Mở tab **"🌐 Giám sát Mạng"** (bảng Mini-Wireshark) khi ở chế độ Plaintext và click vào một gói tin bất kỳ (`GET_BOOKS`, `GET_STATS`...) để quan sát trường `"token": "eyJ..."` được gắn kèm.
  2. Nhấn nút **`🛡️ 2FA: Tắt`** trên thanh tiêu đề trên cùng. Mở ứng dụng **Google Authenticator** (hoặc Microsoft Authenticator) trên điện thoại, quét mã QR hiển thị trên hộp thoại và nhập mã OTP 6 số đang chạy để kích hoạt **`🛡️ 2FA: Bật`**.
  3. Nhấn **"Đăng xuất"** (gửi lệnh `LOGOUT` thu hồi token cũ trên Server) rồi đăng nhập lại `admin` / `admin123`: hộp thoại **Xác Thực 2 Lớp (2FA)** hiện lên yêu cầu nhập 6 số OTP mới nhất trên điện thoại.
* **Hiện tượng**:
  - Nhập đúng 6 số OTP qua lệnh `VERIFY_2FA` mới nhận được `SessionToken` chính thức và truy cập hệ thống; các lệnh gửi trái phép không có token hoặc sai vai trò bị `ClientHandler` chặn tức thì (`401 Unauthorized` / `403 Forbidden`).

---

## 🏆 6. Kết Quả Kiểm Thử Tự Động (Automated Test Suite)

Dự án được xây dựng với bộ kiểm thử tự động toàn diện bằng **JUnit 5**, bao phủ toàn bộ các tầng Mạng, Mật mã, Bảo mật Phiên/2FA, Giao thức, Truyền tải File Socket, Phát sóng đa luồng, Web Server, QR Payment, NLP Chatbot AI và Nghiệp vụ CSDL:

```bash
mvn test
```

```
[INFO] -------------------------------------------------------
[INFO]  T E S T S
[INFO] -------------------------------------------------------
[INFO] Running com.library.client.MainViewLoadTest (1 test)
[INFO] Running com.library.client.net.PacketInspectorTest (3 tests)
[INFO] Running com.library.client.net.SocketEncryptionTest (1 test)
[INFO] Running com.library.client.util.QRCodeUtilsTest (2 tests)
[INFO] Running com.library.common.protocol.CryptoUtilsTest (3 tests)
[INFO] Running com.library.common.protocol.NetworkUtilsTest (2 tests)
[INFO] Running com.library.common.protocol.VietQRUtilsTest (4 tests)
[INFO] Running com.library.server.net.DiscoveryNetTest (1 test)
[INFO] Running com.library.server.net.EmbeddedHttpServerTest (6 tests)
[INFO] Running com.library.server.net.SocketFileTransferAndBroadcastTest (3 tests)
[INFO] Running com.library.server.SeedDatabaseTest (1 test)
[INFO] Running com.library.server.service.AiChatbotServiceTest (7 tests)
[INFO] Running com.library.server.service.GeminiApiClientTest (3 tests)
[INFO] Running com.library.server.service.LibraryServiceTest (23 tests)
[INFO] Running com.library.server.service.SocketSecurityAuthTest (7 tests)
[INFO] 
[INFO] Results:
[INFO] 
[INFO] Tests run: 67, Failures: 0, Errors: 0, Skipped: 0
[INFO] 
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
```
🎯 **Kết quả**: **67/67 bài test vượt qua thành công (100% Pass)**.
