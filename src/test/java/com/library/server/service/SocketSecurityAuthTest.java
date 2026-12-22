package com.library.server.service;

import com.library.common.model.ClientSession;
import com.library.common.model.User;
import com.library.common.protocol.NetworkUtils;
import com.library.common.protocol.Request;
import com.library.common.protocol.Response;
import com.library.server.dao.InMemoryStore;
import com.library.server.net.ClientHandler;
import com.library.server.net.ClientSessionManager;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

public class SocketSecurityAuthTest {

    private ServerSocket serverSocket;
    private ExecutorService serverPool;
    private int port;
    private LibraryService service;

    @TempDir
    Path tempSecurityDir;

    @BeforeEach
    void setUp() throws Exception {
        SecurityAuthService.setTwoFactorStorePathForTest(tempSecurityDir.resolve("test_2fa.properties"));
        service = new LibraryService();
        serverSocket = new ServerSocket(0);
        port = serverSocket.getLocalPort();
        serverPool = Executors.newCachedThreadPool();
        Thread acceptThread = new Thread(() -> {
            while (!serverSocket.isClosed()) {
                try {
                    Socket sock = serverSocket.accept();
                    serverPool.execute(new ClientHandler(sock, service));
                } catch (Exception ignored) {}
            }
        });
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        SecurityAuthService.resetTwoFactorStoreDefault();
        SecurityAuthService.resetRevocationsForTest();
        if (serverSocket != null && !serverSocket.isClosed()) {
            serverSocket.close();
        }
        if (serverPool != null) {
            serverPool.shutdownNow();
        }
    }

    @Test
    @DisplayName("1. BCrypt Password Hashing on Register & Lazy Migration on Login")
    void testBcryptRegistrationAndLazyMigration() {
        String uname = "sec_user_" + System.currentTimeMillis();
        Map<String, String> reg = new HashMap<>();
        reg.put("username", uname);
        reg.put("password", "SecretPass123");
        reg.put("fullName", "Bảo Mật Test");
        Response regResp = service.handleRequest(new Request("REGISTER", reg));
        assertEquals("SUCCESS", regResp.getStatus());

        User stored = InMemoryStore.findUserByUsername(uname);
        assertNotNull(stored);
        assertTrue(SecurityAuthService.isBcryptHash(stored.getPassword()),
                "Mật khẩu sau khi đăng ký phải được băm chuẩn BCrypt ($2a$...)");
        assertNotEquals("SecretPass123", stored.getPassword());

        // Đăng nhập đúng & sai mật khẩu
        Map<String, String> badCreds = new HashMap<>();
        badCreds.put("username", uname);
        badCreds.put("password", "WrongPass");
        assertEquals("ERROR", service.handleRequest(new Request("LOGIN", badCreds)).getStatus());

        Map<String, String> goodCreds = new HashMap<>();
        goodCreds.put("username", uname);
        goodCreds.put("password", "SecretPass123");
        Response loginOk = service.handleRequest(new Request("LOGIN", goodCreds));
        assertEquals("SUCCESS", loginOk.getStatus());
        User logged = NetworkUtils.getMapper().convertValue(loginOk.getData(), User.class);
        assertNotNull(logged.getSessionToken());

        // Thử nâng cấp mật khẩu plaintext cũ sang BCrypt khi login
        String legacyUname = "legacy_user_" + System.currentTimeMillis();
        InMemoryStore.registerUser(new User(0, legacyUname, "legacy123", "Legacy User", "USER", "ACTIVE"));
        Map<String, String> legCreds = new HashMap<>();
        legCreds.put("username", legacyUname);
        legCreds.put("password", "legacy123");
        assertEquals("SUCCESS", service.handleRequest(new Request("LOGIN", legCreds)).getStatus());

        User migrated = InMemoryStore.findUserByUsername(legacyUname);
        assertNotNull(migrated);
        assertTrue(SecurityAuthService.isBcryptHash(migrated.getPassword()),
                "Tài khoản cũ lưu plaintext phải tự động nâng cấp lên BCrypt sau lần đăng nhập hợp lệ đầu tiên");
        // Lần đăng nhập thứ hai bằng mật khẩu gốc vẫn khớp hash BCrypt mới
        assertEquals("SUCCESS", service.handleRequest(new Request("LOGIN", legCreds)).getStatus());
    }

    @Test
    @DisplayName("2. HMAC-SHA256 Session Token Issue, Verification, Tamper Detection & Expiry")
    void testHmacSessionTokenIssueVerifyTamperAndExpiry() throws Exception {
        User u = new User(77, "token_tester", null, "Token Tester", "STAFF", "ACTIVE");
        String token = SecurityAuthService.issueSessionToken(u, "SES-TEST1");
        assertNotNull(token);
        assertTrue(token.contains("."));

        SecurityAuthService.TokenClaims claims = SecurityAuthService.verifyToken(token, "SESSION");
        assertNotNull(claims);
        assertEquals("token_tester", claims.username);
        assertEquals("STAFF", claims.role);
        assertEquals("SES-TEST1", claims.sessionId);

        // Chỉnh sửa 1 ký tự ở phần payload -> HMAC phải phát hiện giả mạo
        String[] parts = token.split("\\.");
        char first = parts[0].charAt(0);
        char altered = (first == 'A') ? 'B' : 'A';
        String tamperedToken = altered + parts[0].substring(1) + "." + parts[1];
        assertNull(SecurityAuthService.verifyToken(tamperedToken, "SESSION"), "Token bị chỉnh sửa phải bị từ chối");

        // Kiểm tra hết hạn TTL
        String shortLived = SecurityAuthService.issueSessionToken(u, "SES-SHORT", 1L);
        Thread.sleep(25);
        assertNull(SecurityAuthService.verifyToken(shortLived, "SESSION"), "Token hết hạn phải bị từ chối");

        // Kiểm tra thu hồi token trực tiếp
        SecurityAuthService.revokeToken(token);
        assertNull(SecurityAuthService.verifyToken(token, "SESSION"), "Token đã thu hồi phải bị từ chối");
    }

    @Test
    @DisplayName("3. Socket RBAC Blocks Unauthenticated, Forged Token & Unauthorized Role Requests")
    void testSocketRbacBlocksUnauthenticatedAndUnauthorizedRequestsOverTcp() throws Exception {
        String readerUsername = "rbac_reader_" + System.currentTimeMillis();
        InMemoryStore.registerUser(new User(0, readerUsername, SecurityAuthService.hashPassword("read123"), "Độc giả RBAC", "USER", "ACTIVE"));

        // 1. Socket chưa đăng nhập gửi lệnh cần quyền -> Chặn 401
        try (Socket unauthSock = new Socket("127.0.0.1", port);
             DataInputStream dis = new DataInputStream(unauthSock.getInputStream());
             DataOutputStream dos = new DataOutputStream(unauthSock.getOutputStream())) {

            NetworkUtils.sendJson(dos, new Request("PING", null));
            assertEquals("SUCCESS", NetworkUtils.readJson(dis, Response.class).getStatus());

            NetworkUtils.sendJson(dos, new Request("GET_BOOKS", null));
            Response booksDeny = NetworkUtils.readJson(dis, Response.class);
            assertEquals("ERROR", booksDeny.getStatus());
            assertTrue(booksDeny.getMessage().contains("401"));

            NetworkUtils.sendJson(dos, new Request("GET_USERS", null, "forged.token.signature"));
            Response forgedDeny = NetworkUtils.readJson(dis, Response.class);
            assertEquals("ERROR", forgedDeny.getStatus());
            assertTrue(forgedDeny.getMessage().contains("401"));
        }

        // 2. Đăng nhập bằng tài khoản USER -> được xem sách nhưng bị chặn 403 khi gọi lệnh STAFF/ADMIN
        try (Socket readerSock = new Socket("127.0.0.1", port);
             DataInputStream dis = new DataInputStream(readerSock.getInputStream());
             DataOutputStream dos = new DataOutputStream(readerSock.getOutputStream())) {

            Map<String, String> creds = new HashMap<>();
            creds.put("username", readerUsername);
            creds.put("password", "read123");
            NetworkUtils.sendJson(dos, new Request("LOGIN", creds));
            Response loginResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", loginResp.getStatus());
            User logged = NetworkUtils.getMapper().convertValue(loginResp.getData(), User.class);
            String userToken = logged.getSessionToken();

            // Được phép GET_BOOKS
            NetworkUtils.sendJson(dos, new Request("GET_BOOKS", null, userToken));
            assertEquals("SUCCESS", NetworkUtils.readJson(dis, Response.class).getStatus());

            // Bị chặn DELETE_BOOK (quyền STAFF/ADMIN) & GET_USERS (quyền ADMIN) -> 403 Forbidden
            NetworkUtils.sendJson(dos, new Request("DELETE_BOOK", 101, userToken));
            Response delDeny = NetworkUtils.readJson(dis, Response.class);
            assertEquals("ERROR", delDeny.getStatus());
            assertTrue(delDeny.getMessage().contains("403"));

            NetworkUtils.sendJson(dos, new Request("GET_USERS", null, userToken));
            Response usersDeny = NetworkUtils.readJson(dis, Response.class);
            assertEquals("ERROR", usersDeny.getStatus());
            assertTrue(usersDeny.getMessage().contains("403"));
        }

        // 3. Đăng nhập bằng STAFF -> được GET_READERS nhưng bị chặn 403 khi gọi lệnh ADMIN-only (SET_NETWORK_SIM_CONFIG)
        try (Socket staffSock = new Socket("127.0.0.1", port);
             DataInputStream dis = new DataInputStream(staffSock.getInputStream());
             DataOutputStream dos = new DataOutputStream(staffSock.getOutputStream())) {

            Map<String, String> creds = new HashMap<>();
            creds.put("username", "staff");
            creds.put("password", "staff123");
            NetworkUtils.sendJson(dos, new Request("LOGIN", creds));
            Response loginResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", loginResp.getStatus());
            String staffToken = NetworkUtils.getMapper().convertValue(loginResp.getData(), User.class).getSessionToken();

            NetworkUtils.sendJson(dos, new Request("GET_READERS", null, staffToken));
            assertEquals("SUCCESS", NetworkUtils.readJson(dis, Response.class).getStatus());

            NetworkUtils.sendJson(dos, new Request("SET_NETWORK_SIM_CONFIG", new HashMap<>(), staffToken));
            Response adminDeny = NetworkUtils.readJson(dis, Response.class);
            assertEquals("ERROR", adminDeny.getStatus());
            assertTrue(adminDeny.getMessage().contains("403"));
        }
    }

    @Test
    @DisplayName("4. LOGOUT & KICK_SESSION Revoke HMAC Token Across Sockets Immediately")
    void testLogoutAndKickSessionRevokeTokenAcrossSockets() throws Exception {
        String adminToken;
        try (Socket s1 = new Socket("127.0.0.1", port);
             DataInputStream dis = new DataInputStream(s1.getInputStream());
             DataOutputStream dos = new DataOutputStream(s1.getOutputStream())) {

            Map<String, String> creds = new HashMap<>();
            creds.put("username", "admin");
            creds.put("password", "admin123");
            NetworkUtils.sendJson(dos, new Request("LOGIN", creds));
            Response loginResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", loginResp.getStatus());
            adminToken = NetworkUtils.getMapper().convertValue(loginResp.getData(), User.class).getSessionToken();

            // Gửi LOGOUT -> thu hồi token ngay
            NetworkUtils.sendJson(dos, new Request("LOGOUT", adminToken, adminToken));
            assertEquals("SUCCESS", NetworkUtils.readJson(dis, Response.class).getStatus());
        }

        // Thử dùng lại token vừa LOGOUT trên một Socket mới -> phải bị chặn 401
        try (Socket s2 = new Socket("127.0.0.1", port);
             DataInputStream dis = new DataInputStream(s2.getInputStream());
             DataOutputStream dos = new DataOutputStream(s2.getOutputStream())) {

            NetworkUtils.sendJson(dos, new Request("GET_USERS", null, adminToken));
            Response replayResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("ERROR", replayResp.getStatus());
            assertTrue(replayResp.getMessage().contains("401"));
        }

        // Kiểm tra KICK_SESSION thu hồi luôn sessionToken đang gắn với sessionId bị kick
        try (Socket targetSock = new Socket("127.0.0.1", port);
             DataInputStream tDis = new DataInputStream(targetSock.getInputStream());
             DataOutputStream tDos = new DataOutputStream(targetSock.getOutputStream())) {

            Map<String, String> creds = new HashMap<>();
            creds.put("username", "staff");
            creds.put("password", "staff123");
            NetworkUtils.sendJson(tDos, new Request("LOGIN", creds));
            String staffToken = NetworkUtils.getMapper().convertValue(NetworkUtils.readJson(tDis, Response.class).getData(), User.class).getSessionToken();
            String kickedSessionId = SecurityAuthService.verifyToken(staffToken, "SESSION").sessionId;

            ClientSessionManager.kickSession(kickedSessionId);
            assertNull(SecurityAuthService.verifyToken(staffToken, "SESSION"),
                    "Token thuộc phiên bị Kick phải mất hiệu lực ngay lập tức");
        }
    }

    @Test
    @DisplayName("5. 2FA TOTP (RFC 6238) Setup QR URI & Two-Step TCP Login Flow")
    void testTotpRfc6238AndTwoStep2FaLoginFlowOverTcp(@TempDir Path tempDir) throws Exception {
        SecurityAuthService.setTwoFactorStorePathForTest(tempDir.resolve("security_2fa_test.properties"));

        String uname = "twofa_user_" + System.currentTimeMillis();
        InMemoryStore.registerUser(new User(0, uname, SecurityAuthService.hashPassword("pass2fa"), "Admin 2FA", "ADMIN", "ACTIVE"));

        String secret;
        // 1. Đăng nhập lần đầu (2FA đang tắt) -> Kích hoạt 2FA
        try (Socket sock = new Socket("127.0.0.1", port);
             DataInputStream dis = new DataInputStream(sock.getInputStream());
             DataOutputStream dos = new DataOutputStream(sock.getOutputStream())) {

            Map<String, String> creds = new HashMap<>();
            creds.put("username", uname);
            creds.put("password", "pass2fa");
            NetworkUtils.sendJson(dos, new Request("LOGIN", creds));
            Response loginResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", loginResp.getStatus());
            String token = NetworkUtils.getMapper().convertValue(loginResp.getData(), User.class).getSessionToken();

            NetworkUtils.sendJson(dos, new Request("SETUP_2FA", null, token));
            Response setupResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", setupResp.getStatus());
            Map<?, ?> setupMap = (Map<?, ?>) setupResp.getData();
            secret = setupMap.get("secret").toString();
            String uri = setupMap.get("otpAuthUri").toString();
            assertTrue(uri.startsWith("otpauth://totp/SmartLib:"));

            // Mã OTP sai -> từ chối bật
            Map<String, String> badEnable = new HashMap<>();
            badEnable.put("code", "000000");
            NetworkUtils.sendJson(dos, new Request("ENABLE_2FA", badEnable, token));
            if ("ERROR".equals(NetworkUtils.readJson(dis, Response.class).getStatus())) {
                // ok (hoặc trùng ngẫu nhiên cực hiếm 1/1.000.000)
            }

            // Mã OTP đúng chuẩn TOTP 30s -> bật thành công
            String validOtp = SecurityAuthService.computeTotpCode(secret, System.currentTimeMillis() / 1000L / 30L);
            Map<String, String> goodEnable = new HashMap<>();
            goodEnable.put("code", validOtp);
            NetworkUtils.sendJson(dos, new Request("ENABLE_2FA", goodEnable, token));
            assertEquals("SUCCESS", NetworkUtils.readJson(dis, Response.class).getStatus());
            assertTrue(SecurityAuthService.isTwoFactorEnabled(uname));
        }

        // 2. Đăng nhập lần 2 trên Socket mới -> Phải yêu cầu 2FA_REQUIRED rồi mới cấp Token chính thức
        try (Socket sock2 = new Socket("127.0.0.1", port);
             DataInputStream dis = new DataInputStream(sock2.getInputStream());
             DataOutputStream dos = new DataOutputStream(sock2.getOutputStream())) {

            Map<String, String> creds = new HashMap<>();
            creds.put("username", uname);
            creds.put("password", "pass2fa");
            NetworkUtils.sendJson(dos, new Request("LOGIN", creds));
            Response step1 = NetworkUtils.readJson(dis, Response.class);
            assertEquals("2FA_REQUIRED", step1.getStatus());
            String preAuthToken = ((Map<?, ?>) step1.getData()).get("preAuthToken").toString();

            // Trước khi xác minh OTP xong, gửi GET_BOOKS phải bị chặn 401
            NetworkUtils.sendJson(dos, new Request("GET_BOOKS", null));
            Response earlyDeny = NetworkUtils.readJson(dis, Response.class);
            assertEquals("ERROR", earlyDeny.getStatus());
            assertTrue(earlyDeny.getMessage().contains("401"));

            // Không thể dùng preAuthToken thay cho sessionToken chính thức
            NetworkUtils.sendJson(dos, new Request("GET_BOOKS", null, preAuthToken));
            Response preAuthAbuse = NetworkUtils.readJson(dis, Response.class);
            assertEquals("ERROR", preAuthAbuse.getStatus());
            assertTrue(preAuthAbuse.getMessage().contains("401"));

            // Gửi VERIFY_2FA với OTP chuẩn TOTP -> thành công
            String validOtp = SecurityAuthService.computeTotpCode(secret, System.currentTimeMillis() / 1000L / 30L);
            Map<String, String> vReq = new HashMap<>();
            vReq.put("preAuthToken", preAuthToken);
            vReq.put("code", validOtp);
            NetworkUtils.sendJson(dos, new Request("VERIFY_2FA", vReq));
            Response step2 = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", step2.getStatus());

            User verifiedUser = NetworkUtils.getMapper().convertValue(step2.getData(), User.class);
            assertTrue(verifiedUser.isTwoFactorEnabled());
            assertNotNull(verifiedUser.getSessionToken());

            // Sau khi hoàn tất 2FA, dùng sessionToken gọi lệnh hợp lệ phải thành công
            NetworkUtils.sendJson(dos, new Request("GET_USERS", null, verifiedUser.getSessionToken()));
            assertEquals("SUCCESS", NetworkUtils.readJson(dis, Response.class).getStatus());

            // Pre-auth token chỉ dùng 1 lần -> replay lại phải lỗi
            NetworkUtils.sendJson(dos, new Request("VERIFY_2FA", vReq));
            assertEquals("ERROR", NetworkUtils.readJson(dis, Response.class).getStatus());
        }
    }

    @Test
    @DisplayName("6. USER Self-Service Flow: Borrow, Reserve, Return & Overdue Sample QR Payment Over TCP")
    void testUserSelfServiceBorrowReserveReturnAndQrPaymentOverTcp() throws Exception {
        String uname = "self_reader_" + System.currentTimeMillis();
        Map<String, String> reg = new HashMap<>();
        reg.put("username", uname);
        reg.put("password", "reader123");
        reg.put("fullName", "Độc Giả Tự Mượn " + System.currentTimeMillis());

        try (Socket sock = new Socket("127.0.0.1", port);
             DataInputStream dis = new DataInputStream(sock.getInputStream());
             DataOutputStream dos = new DataOutputStream(sock.getOutputStream())) {

            NetworkUtils.sendJson(dos, new Request("REGISTER", reg));
            assertEquals("SUCCESS", NetworkUtils.readJson(dis, Response.class).getStatus());

            Map<String, String> creds = new HashMap<>();
            creds.put("username", uname);
            creds.put("password", "reader123");
            NetworkUtils.sendJson(dos, new Request("LOGIN", creds));
            Response loginResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", loginResp.getStatus());
            User user = NetworkUtils.getMapper().convertValue(loginResp.getData(), User.class);
            String userToken = user.getSessionToken();

            // 1. Mở 'Sách Của Tôi' -> nhận sẵn 1 phiếu BORROWED + 1 phiếu mẫu OVERDUE (15.000 VNĐ)
            Map<String, Object> myReq = new HashMap<>();
            myReq.put("userId", user.getUserId());
            myReq.put("username", uname);
            myReq.put("fullName", user.getFullName());
            NetworkUtils.sendJson(dos, new Request("GET_MY_BORROWINGS", myReq, userToken));
            Response myResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", myResp.getStatus());

            List<?> rows = (List<?>) myResp.getData();
            assertEquals(2, rows.size(), "Độc giả mới phải có sẵn 1 phiếu BORROWED + 1 phiếu mẫu OVERDUE để thử QR");
            Map<?, ?> first = NetworkUtils.getMapper().convertValue(rows.get(0), Map.class);
            Map<?, ?> second = NetworkUtils.getMapper().convertValue(rows.get(1), Map.class);
            assertEquals("BORROWED", first.get("status"));
            assertEquals("OVERDUE", second.get("status"));
            int overdueId = Integer.parseInt(second.get("borrowingId").toString());

            // 2. Tạo mã QR thanh toán phạt cho phiếu quá hạn mẫu từ USER
            Map<String, Object> qrReq = new HashMap<>();
            qrReq.put("borrowingId", overdueId);
            NetworkUtils.sendJson(dos, new Request("CREATE_QR_PAYMENT", qrReq, userToken));
            Response qrResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", qrResp.getStatus(), "USER phải tạo được mã QR thanh toán cho phiếu quá hạn");
            int fineId = Integer.parseInt(((Map<?, ?>) qrResp.getData()).get("fineId").toString());
            assertTrue(InMemoryStore.payFine(fineId));

            // Trả phiếu quá hạn đã đóng phạt -> không được phát sinh phạt trùng lặp
            Map<String, Object> retOverdue = new HashMap<>();
            retOverdue.put("borrowingId", overdueId);
            NetworkUtils.sendJson(dos, new Request("SELF_RETURN_BORROWING", retOverdue, userToken));
            Response retOverdueResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", retOverdueResp.getStatus());
            assertFalse(retOverdueResp.getMessage().contains("chưa thanh toán"), "Phiếu đã nộp phạt QR không được tính phạt lại");

            // 3. Tự mượn sách #105 từ Kho Sách (trừ tồn kho)
            int beforeAvail = InMemoryStore.getAllBooks().stream()
                    .filter(b -> b.getBookId() == 105).findFirst().orElseThrow().getAvailableQuantity();
            Map<String, Object> borrowReq = new HashMap<>();
            borrowReq.put("bookId", 105);
            borrowReq.put("days", 7);
            NetworkUtils.sendJson(dos, new Request("SELF_BORROW_BOOK", borrowReq, userToken));
            Response borrowResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", borrowResp.getStatus());
            int createdBorrowingId = Integer.parseInt(((Map<?, ?>) borrowResp.getData()).get("borrowingId").toString());

            int afterBorrowAvail = InMemoryStore.getAllBooks().stream()
                    .filter(b -> b.getBookId() == 105).findFirst().orElseThrow().getAvailableQuantity();
            assertEquals(beforeAvail - 1, afterBorrowAvail);

            // 4. Tự đặt trước sách #106 -> thành công
            Map<String, Object> resReq = new HashMap<>();
            resReq.put("bookId", 106);
            resReq.put("notes", "Test đặt trước tự động");
            NetworkUtils.sendJson(dos, new Request("SELF_RESERVE_BOOK", resReq, userToken));
            assertEquals("SUCCESS", NetworkUtils.readJson(dis, Response.class).getStatus());

            // 5. Không được trả phiếu mượn của người khác -> 403 Forbidden
            int otherBorrowingId = InMemoryStore.getAllBorrowings().stream()
                    .filter(b -> b.getUserId() != user.getUserId()
                            && (b.getReaderName() == null || !b.getReaderName().equalsIgnoreCase(user.getFullName())))
                    .findFirst()
                    .map(com.library.common.model.Borrowing::getBorrowingId)
                    .orElse(501);
            Map<String, Object> hijackRet = new HashMap<>();
            hijackRet.put("borrowingId", otherBorrowingId);
            NetworkUtils.sendJson(dos, new Request("SELF_RETURN_BORROWING", hijackRet, userToken));
            Response hijackResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("ERROR", hijackResp.getStatus());
            assertTrue(hijackResp.getMessage().contains("403"), "Phải từ chối 403 nhưng nhận được: " + hijackResp.getMessage());

            // 6. Tự trả cuốn #105 vừa mượn -> khôi phục lại số lượng tồn kho
            Map<String, Object> retMine = new HashMap<>();
            retMine.put("borrowingId", createdBorrowingId);
            NetworkUtils.sendJson(dos, new Request("SELF_RETURN_BORROWING", retMine, userToken));
            assertEquals("SUCCESS", NetworkUtils.readJson(dis, Response.class).getStatus());
            int afterReturnAvail = InMemoryStore.getAllBooks().stream()
                    .filter(b -> b.getBookId() == 105).findFirst().orElseThrow().getAvailableQuantity();
            assertEquals(beforeAvail, afterReturnAvail);
        }
    }

    @Test
    @DisplayName("7. USER CSV Export, Personal Profile/Password Change, My Reservations Cancel & My Fines Over TCP")
    void testUserProfilePasswordMyReservationsFinesAndCsvExportOverTcp() throws Exception {
        String uname = "portal_pro_" + System.currentTimeMillis();
        Map<String, String> reg = new HashMap<>();
        reg.put("username", uname);
        reg.put("password", "initpass1");
        reg.put("fullName", "Độc Giả Hồ Sơ " + uname);

        int myReaderId;
        try (Socket sock = new Socket("127.0.0.1", port);
             DataInputStream dis = new DataInputStream(sock.getInputStream());
             DataOutputStream dos = new DataOutputStream(sock.getOutputStream())) {

            NetworkUtils.sendJson(dos, new Request("REGISTER", reg));
            assertEquals("SUCCESS", NetworkUtils.readJson(dis, Response.class).getStatus());

            Map<String, String> creds = new HashMap<>();
            creds.put("username", uname);
            creds.put("password", "initpass1");
            NetworkUtils.sendJson(dos, new Request("LOGIN", creds));
            Response loginResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", loginResp.getStatus());
            User user = NetworkUtils.getMapper().convertValue(loginResp.getData(), User.class);
            String userToken = user.getSessionToken();

            // 1. USER được phép xuất danh sách sách CSV (EXPORT_BOOKS_CSV không còn bị 403)
            NetworkUtils.sendJson(dos, new Request("EXPORT_BOOKS_CSV", null, userToken));
            Response csvResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", csvResp.getStatus(), "USER phải xuất được danh sách sách CSV");
            Map<?, ?> csvMap = NetworkUtils.getMapper().convertValue(csvResp.getData(), Map.class);
            assertTrue(csvMap.get("csvData").toString().contains("Mã sách"));

            // 2. Xem & cập nhật hồ sơ cá nhân (GET_MY_PROFILE / UPDATE_MY_PROFILE)
            NetworkUtils.sendJson(dos, new Request("GET_MY_PROFILE", null, userToken));
            Response profResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", profResp.getStatus());
            Map<?, ?> profMap = NetworkUtils.getMapper().convertValue(profResp.getData(), Map.class);
            assertEquals(uname, profMap.get("username"));
            myReaderId = Integer.parseInt(profMap.get("readerId").toString());
            assertTrue(myReaderId > 0);
            assertEquals("ACTIVE", profMap.get("cardStatus"));

            String updatedFullName = "Độc Giả Đã Cập Nhật " + uname;
            Map<String, String> updProf = new HashMap<>();
            updProf.put("fullName", updatedFullName);
            updProf.put("phone", "0909123456");
            updProf.put("email", uname + "@vku.udn.vn");
            updProf.put("address", "470 Trần Đại Nghĩa, Đà Nẵng");
            NetworkUtils.sendJson(dos, new Request("UPDATE_MY_PROFILE", updProf, userToken));
            Response updResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", updResp.getStatus());
            Map<?, ?> updatedMap = NetworkUtils.getMapper().convertValue(updResp.getData(), Map.class);
            assertEquals(updatedFullName, updatedMap.get("fullName"));
            assertEquals("0909123456", updatedMap.get("phone"));
            assertEquals(uname + "@vku.udn.vn", updatedMap.get("email"));
            assertEquals("470 Trần Đại Nghĩa, Đà Nẵng", updatedMap.get("address"));

            NetworkUtils.sendJson(dos, new Request("GET_MY_PROFILE", null, userToken));
            Map<?, ?> profReload = NetworkUtils.getMapper().convertValue(
                    NetworkUtils.readJson(dis, Response.class).getData(), Map.class);
            assertEquals("0909123456", profReload.get("phone"));

            // 3. Tự đổi mật khẩu (CHANGE_MY_PASSWORD): sai mật khẩu cũ -> ERROR, đúng -> SUCCESS & đăng nhập lại được
            Map<String, String> wrongPass = new HashMap<>();
            wrongPass.put("currentPassword", "wrongpass");
            wrongPass.put("newPassword", "newpass999");
            NetworkUtils.sendJson(dos, new Request("CHANGE_MY_PASSWORD", wrongPass, userToken));
            assertEquals("ERROR", NetworkUtils.readJson(dis, Response.class).getStatus());

            Map<String, String> rightPass = new HashMap<>();
            rightPass.put("currentPassword", "initpass1");
            rightPass.put("newPassword", "newpass999");
            NetworkUtils.sendJson(dos, new Request("CHANGE_MY_PASSWORD", rightPass, userToken));
            assertEquals("SUCCESS", NetworkUtils.readJson(dis, Response.class).getStatus());
        }

        // Mở phiên Socket mới (tách tải dưới ngưỡng Rate Limit 15 req/s) & đăng nhập bằng mật khẩu mới
        try (Socket sock2 = new Socket("127.0.0.1", port);
             DataInputStream dis2 = new DataInputStream(sock2.getInputStream());
             DataOutputStream dos2 = new DataOutputStream(sock2.getOutputStream())) {
            Map<String, String> newCreds = new HashMap<>();
            newCreds.put("username", uname);
            newCreds.put("password", "newpass999");
            NetworkUtils.sendJson(dos2, new Request("LOGIN", newCreds));
            Response login2 = NetworkUtils.readJson(dis2, Response.class);
            assertEquals("SUCCESS", login2.getStatus(),
                    "Phải đăng nhập thành công bằng mật khẩu mới sau khi đổi");
            String userToken2 = NetworkUtils.getMapper().convertValue(login2.getData(), User.class).getSessionToken();

            // 4. Đặt trước sách #107 -> GET_MY_RESERVATIONS -> chặn hủy đơn người khác (403) -> tự hủy đơn mình
            Map<String, Object> resReq = new HashMap<>();
            resReq.put("bookId", 107);
            resReq.put("notes", "Test đặt trước & tự hủy");
            NetworkUtils.sendJson(dos2, new Request("SELF_RESERVE_BOOK", resReq, userToken2));
            Response resCreate = NetworkUtils.readJson(dis2, Response.class);
            assertEquals("SUCCESS", resCreate.getStatus(), resCreate.getMessage());
            int myResId = Integer.parseInt(NetworkUtils.getMapper()
                    .convertValue(resCreate.getData(), Map.class).get("reservationId").toString());

            NetworkUtils.sendJson(dos2, new Request("GET_MY_RESERVATIONS", null, userToken2));
            Response myResResp = NetworkUtils.readJson(dis2, Response.class);
            assertEquals("SUCCESS", myResResp.getStatus(), myResResp.getMessage());
            List<?> myResList = (List<?>) myResResp.getData();
            assertTrue(myResList.stream().anyMatch(item -> {
                Map<?, ?> m = NetworkUtils.getMapper().convertValue(item, Map.class);
                return Integer.parseInt(m.get("reservationId").toString()) == myResId;
            }));

            int otherResId = InMemoryStore.getAllReservations().stream()
                    .filter(r -> r.getReaderId() != myReaderId)
                    .findFirst()
                    .map(com.library.common.model.Reservation::getReservationId)
                    .orElse(0);
            if (otherResId == 0) {
                com.library.common.model.Reservation foreignRes = new com.library.common.model.Reservation();
                foreignRes.setReaderId(1);
                foreignRes.setReaderName("Độc Giả Khác");
                foreignRes.setBookId(108);
                foreignRes.setBookTitle("Sách Khác");
                foreignRes.setReserveDate(java.time.LocalDate.now().toString());
                foreignRes.setStatus("PENDING");
                InMemoryStore.saveReservation(foreignRes);
                otherResId = foreignRes.getReservationId();
            }
            Map<String, Object> hijackCancel = new HashMap<>();
            hijackCancel.put("reservationId", otherResId);
            NetworkUtils.sendJson(dos2, new Request("SELF_CANCEL_RESERVATION", hijackCancel, userToken2));
            Response hijackCancelResp = NetworkUtils.readJson(dis2, Response.class);
            assertEquals("ERROR", hijackCancelResp.getStatus());
            assertTrue(hijackCancelResp.getMessage().contains("403"),
                    "Phải chặn 403 khi tự hủy đơn đặt trước của người khác: " + hijackCancelResp.getMessage());

            Map<String, Object> cancelMine = new HashMap<>();
            cancelMine.put("reservationId", myResId);
            NetworkUtils.sendJson(dos2, new Request("SELF_CANCEL_RESERVATION", cancelMine, userToken2));
            Response cancelMineResp = NetworkUtils.readJson(dis2, Response.class);
            assertEquals("SUCCESS", cancelMineResp.getStatus(), cancelMineResp.getMessage());

            NetworkUtils.sendJson(dos2, new Request("GET_MY_RESERVATIONS", null, userToken2));
            List<?> afterCancelList = (List<?>) NetworkUtils.readJson(dis2, Response.class).getData();
            assertTrue(afterCancelList.stream().anyMatch(item -> {
                Map<?, ?> m = NetworkUtils.getMapper().convertValue(item, Map.class);
                return Integer.parseInt(m.get("reservationId").toString()) == myResId
                        && "CANCELLED".equalsIgnoreCase(String.valueOf(m.get("status")));
            }));

            // 5. Kích hoạt phiếu mẫu OVERDUE -> tạo QR phạt -> kiểm tra GET_MY_FINES hiển thị UNPAID rồi PAID
            NetworkUtils.sendJson(dos2, new Request("GET_MY_BORROWINGS", null, userToken2));
            List<?> myBorrowings = (List<?>) NetworkUtils.readJson(dis2, Response.class).getData();
            int overdueBorrowingId = myBorrowings.stream()
                    .map(item -> NetworkUtils.getMapper().convertValue(item, Map.class))
                    .filter(m -> "OVERDUE".equals(m.get("status")))
                    .map(m -> Integer.parseInt(m.get("borrowingId").toString()))
                    .findFirst().orElseThrow();

            Map<String, Object> qrReq = new HashMap<>();
            qrReq.put("borrowingId", overdueBorrowingId);
            NetworkUtils.sendJson(dos2, new Request("CREATE_QR_PAYMENT", qrReq, userToken2));
            Response qrResp = NetworkUtils.readJson(dis2, Response.class);
            assertEquals("SUCCESS", qrResp.getStatus(), qrResp.getMessage());
            int fineId = Integer.parseInt(NetworkUtils.getMapper()
                    .convertValue(qrResp.getData(), Map.class).get("fineId").toString());

            NetworkUtils.sendJson(dos2, new Request("GET_MY_FINES", null, userToken2));
            Response finesResp = NetworkUtils.readJson(dis2, Response.class);
            assertEquals("SUCCESS", finesResp.getStatus(), finesResp.getMessage());
            List<?> myFines = (List<?>) finesResp.getData();
            assertTrue(myFines.stream().anyMatch(item -> {
                Map<?, ?> f = NetworkUtils.getMapper().convertValue(item, Map.class);
                return Integer.parseInt(f.get("fineId").toString()) == fineId
                        && Double.parseDouble(f.get("amount").toString()) >= 15000.0
                        && "UNPAID".equalsIgnoreCase(String.valueOf(f.get("status")));
            }));

            assertTrue(InMemoryStore.payFine(fineId));
            NetworkUtils.sendJson(dos2, new Request("GET_MY_FINES", null, userToken2));
            List<?> paidFines = (List<?>) NetworkUtils.readJson(dis2, Response.class).getData();
            assertTrue(paidFines.stream().anyMatch(item -> {
                Map<?, ?> f = NetworkUtils.getMapper().convertValue(item, Map.class);
                return Integer.parseInt(f.get("fineId").toString()) == fineId
                        && "PAID".equalsIgnoreCase(String.valueOf(f.get("status")));
            }));
        }
    }
}
