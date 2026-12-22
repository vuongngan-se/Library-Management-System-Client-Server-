package com.library.server.service;

import com.library.common.model.Book;
import com.library.common.model.Reservation;
import com.library.common.model.User;
import com.library.common.protocol.Request;
import com.library.common.protocol.Response;
import com.library.server.net.ClientSessionManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class LibraryServiceTest {

    private LibraryService service;

    @TempDir
    Path tempSecurityDir;

    @BeforeEach
    public void setUp() {
        SecurityAuthService.setTwoFactorStorePathForTest(tempSecurityDir.resolve("test_2fa.properties"));
        service = new LibraryService();
    }

    @AfterEach
    public void tearDownSecurity() {
        SecurityAuthService.resetTwoFactorStoreDefault();
    }

    @Test
    @DisplayName("Test Login Success")
    public void testLoginSuccess() {
        Map<String, String> data = new HashMap<>();
        data.put("username", "admin");
        data.put("password", "admin123");
        Request req = new Request("LOGIN", data);

        Response res = service.handleRequest(req);
        assertEquals("SUCCESS", res.getStatus());
        assertNotNull(res.getData());

        // Test second consecutive login (checks password is not wiped in memory)
        Response res2 = service.handleRequest(req);
        assertEquals("SUCCESS", res2.getStatus());
        assertNotNull(res2.getData());
    }

    @Test
    @DisplayName("Test Login Failure - Wrong Password")
    public void testLoginFailure() {
        Map<String, String> data = new HashMap<>();
        data.put("username", "admin");
        data.put("password", "wrongpass");
        Request req = new Request("LOGIN", data);

        Response res = service.handleRequest(req);
        assertEquals("ERROR", res.getStatus());
    }

    @Test
    @DisplayName("Test Search Books")
    public void testSearchBooks() {
        Request req = new Request("SEARCH_BOOKS", "Java");
        Response res = service.handleRequest(req);
        assertEquals("SUCCESS", res.getStatus());
        assertTrue(res.getData() instanceof List);
    }

    @Test
    @DisplayName("Test Add and Delete Book")
    public void testAddAndDeleteBook() {
        Book book = new Book();
        book.setBookId(999);
        book.setTitle("Test Unit Book");
        book.setAuthor("Test Author");
        book.setQuantity(5);
        book.setAvailableQuantity(5);

        Request addReq = new Request("ADD_BOOK", book);
        Response addRes = service.handleRequest(addReq);
        assertEquals("SUCCESS", addRes.getStatus());

        Request deleteReq = new Request("DELETE_BOOK", 999);
        Response deleteRes = service.handleRequest(deleteReq);
        assertEquals("SUCCESS", deleteRes.getStatus());
    }

    @Test
    @DisplayName("Test Borrow and Return Books Cycle")
    public void testBorrowAndReturnBooks() {
        // Prepare borrowing request
        Map<String, Object> borrowData = new HashMap<>();
        borrowData.put("readerId", 1);
        borrowData.put("userId", 1);
        borrowData.put("days", 7);
        borrowData.put("bookIds", Arrays.asList(101));

        Request borrowReq = new Request("BORROW_BOOKS", borrowData);
        Response borrowRes = service.handleRequest(borrowReq);
        assertEquals("SUCCESS", borrowRes.getStatus());

        // Extract borrowingId
        Map<?, ?> borrowingObj = (Map<?, ?>) com.library.common.protocol.NetworkUtils.getMapper().convertValue(borrowRes.getData(), Map.class);
        int borrowingId = Integer.parseInt(borrowingObj.get("borrowingId").toString());

        // Return borrowing
        Map<String, Object> returnData = new HashMap<>();
        returnData.put("borrowingId", borrowingId);
        Request returnReq = new Request("RETURN_BOOKS", returnData);
        Response returnRes = service.handleRequest(returnReq);
        assertEquals("SUCCESS", returnRes.getStatus());
    }

    @Test
    @DisplayName("Test Get Dashboard Statistics")
    public void testGetStats() {
        Request req = new Request("GET_STATS", null);
        Response res = service.handleRequest(req);
        assertEquals("SUCCESS", res.getStatus());
        assertNotNull(res.getData());
    }

    @Test
    @DisplayName("Test User Registration Success & Login")
    public void testRegisterSuccess() {
        String testUser = "testuser_" + System.currentTimeMillis();
        Map<String, String> regData = new HashMap<>();
        regData.put("fullName", "Người Dùng Thử Nghiệm");
        regData.put("username", testUser);
        regData.put("password", "pass1234");
        regData.put("role", "STAFF");

        Request regReq = new Request("REGISTER", regData);
        Response regRes = service.handleRequest(regReq);
        assertEquals("SUCCESS", regRes.getStatus());

        // Attempt duplicate register
        Response dupRes = service.handleRequest(regReq);
        assertEquals("ERROR", dupRes.getStatus());

        // Login with newly registered user
        Map<String, String> loginData = new HashMap<>();
        loginData.put("username", testUser);
        loginData.put("password", "pass1234");
        Request loginReq = new Request("LOGIN", loginData);
        Response loginRes = service.handleRequest(loginReq);
        assertEquals("SUCCESS", loginRes.getStatus());
    }

    @Test
    @DisplayName("Test User Registration Validation")
    public void testRegisterValidation() {
        // Missing fields
        Map<String, String> regData = new HashMap<>();
        regData.put("username", "ab");
        regData.put("password", "123");
        Request regReq = new Request("REGISTER", regData);
        Response res = service.handleRequest(regReq);
        assertEquals("ERROR", res.getStatus());
    }

    @Test
    @DisplayName("Test Get Fines and Pay Fine")
    public void testGetFinesAndPayFine() {
        Request req = new Request("GET_FINES", null);
        Response res = service.handleRequest(req);
        assertEquals("SUCCESS", res.getStatus());
        assertTrue(res.getData() instanceof List);

        Request payReq = new Request("PAY_FINE", 1);
        Response payRes = service.handleRequest(payReq);
        assertEquals("SUCCESS", payRes.getStatus());
    }

    @Test
    @DisplayName("Test Renew Borrowing")
    public void testRenewBorrowing() {
        Map<String, Object> renewData = new HashMap<>();
        renewData.put("borrowingId", 501);
        renewData.put("extraDays", 7);
        Request renewReq = new Request("RENEW_BORROWING", renewData);
        Response renewRes = service.handleRequest(renewReq);
        assertEquals("SUCCESS", renewRes.getStatus());
    }

    @Test
    @DisplayName("Test Dashboard Stats with Category Distribution and Top Borrowed Books")
    public void testDashboardStatsAndCharts() {
        Request req = new Request("GET_STATS", null);
        Response res = service.handleRequest(req);
        assertEquals("SUCCESS", res.getStatus());
        assertTrue(res.getData() instanceof Map);

        Map<?, ?> stats = (Map<?, ?>) res.getData();
        assertNotNull(stats.get("totalBooks"));
        assertNotNull(stats.get("availableBooks"));
        assertNotNull(stats.get("totalReaders"));
        assertNotNull(stats.get("activeBorrowings"));

        Object catDist = stats.get("categoryDistribution");
        assertNotNull(catDist);
        assertTrue(catDist instanceof Map);
        Map<?, ?> catMap = (Map<?, ?>) catDist;
        assertFalse(catMap.isEmpty(), "Category distribution should not be empty");

        Object topBooks = stats.get("topBorrowedBooks");
        assertNotNull(topBooks);
        assertTrue(topBooks instanceof Map);
        Map<?, ?> topMap = (Map<?, ?>) topBooks;
        assertFalse(topMap.isEmpty(), "Top borrowed books should not be empty");
    }

    @Test
    @DisplayName("Test Export Books CSV")
    public void testExportBooksCsv() {
        Request req = new Request("EXPORT_BOOKS_CSV", null);
        Response res = service.handleRequest(req);
        assertEquals("SUCCESS", res.getStatus());
        assertTrue(res.getData() instanceof Map);

        Map<?, ?> map = (Map<?, ?>) res.getData();
        assertNotNull(map.get("fileName"));
        String csv = (String) map.get("csvData");
        assertNotNull(csv);
        assertTrue(csv.startsWith("\uFEFF"), "CSV must include UTF-8 BOM");
        assertTrue(csv.contains("Mã sách,Tên sách,Tác giả"));
    }

    @Test
    @DisplayName("Test Export Borrowings CSV")
    public void testExportBorrowingsCsv() {
        Request req = new Request("EXPORT_BORROWINGS_CSV", null);
        Response res = service.handleRequest(req);
        assertEquals("SUCCESS", res.getStatus());
        assertTrue(res.getData() instanceof Map);

        Map<?, ?> map = (Map<?, ?>) res.getData();
        assertNotNull(map.get("fileName"));
        String csv = (String) map.get("csvData");
        assertNotNull(csv);
        assertTrue(csv.startsWith("\uFEFF"), "CSV must include UTF-8 BOM");
        assertTrue(csv.contains("Mã phiếu,Mã độc giả,Tên độc giả"));
    }

    @Test
    @DisplayName("Test Export Fines CSV")
    public void testExportFinesCsv() {
        Request req = new Request("EXPORT_FINES_CSV", null);
        Response res = service.handleRequest(req);
        assertEquals("SUCCESS", res.getStatus());
        assertTrue(res.getData() instanceof Map);

        Map<?, ?> map = (Map<?, ?>) res.getData();
        assertNotNull(map.get("fileName"));
        String csv = (String) map.get("csvData");
        assertNotNull(csv);
        assertTrue(csv.startsWith("\uFEFF"), "CSV must include UTF-8 BOM");
        assertTrue(csv.contains("Mã phiếu phạt,Mã phiếu mượn"));
    }

    @Test
    @DisplayName("Test Active Sessions and Kick Session")
    public void testActiveSessionsAndKickSession() {
        ClientSessionManager.register("TEST-SES-001", "192.168.1.50", 61234, null);
        ClientSessionManager.updateUser("TEST-SES-001", "staff_test", "Staff Tester", "STAFF");
        ClientSessionManager.recordRequest("TEST-SES-001", "GET_BOOKS");

        Request req = new Request("GET_ACTIVE_SESSIONS", null);
        Response res = service.handleRequest(req);
        assertEquals("SUCCESS", res.getStatus());
        assertTrue(res.getData() instanceof Map);

        Map<?, ?> data = (Map<?, ?>) res.getData();
        assertTrue(((Number) data.get("activeCount")).intValue() >= 1);
        assertTrue(((Number) data.get("totalRequests")).intValue() >= 1);

        // Test Kick session
        Request kickReq = new Request("KICK_SESSION", "TEST-SES-001");
        Response kickRes = service.handleRequest(kickReq);
        assertEquals("SUCCESS", kickRes.getStatus());

        // Kick non-existent session
        Request kickInvalid = new Request("KICK_SESSION", "NON-EXISTENT");
        Response invalidRes = service.handleRequest(kickInvalid);
        assertEquals("ERROR", invalidRes.getStatus());
    }

    @Test
    @DisplayName("Test User Management Lifecycle (CRUD, Reset Password, Role check)")
    public void testUserManagementLifecycle() {
        // 1. Get all users
        Request getReq = new Request("GET_USERS", null);
        Response getRes = service.handleRequest(getReq);
        assertEquals("SUCCESS", getRes.getStatus());
        assertTrue(getRes.getData() instanceof List);
        List<?> userList = (List<?>) getRes.getData();
        assertTrue(userList.size() >= 5);

        // 2. Add new user
        User newUser = new User(0, "staff_crud", "pass1234", "Thủ thư Thử nghiệm", "STAFF", "ACTIVE");
        Request addReq = new Request("ADD_USER", newUser);
        Response addRes = service.handleRequest(addReq);
        assertEquals("SUCCESS", addRes.getStatus());
        Map<?, ?> createdMap = (Map<?, ?>) com.library.common.protocol.NetworkUtils.getMapper().convertValue(addRes.getData(), Map.class);
        int createdId = Integer.parseInt(createdMap.get("userId").toString());
        assertTrue(createdId > 0);

        // 3. Test duplicate add fails
        Response dupRes = service.handleRequest(addReq);
        assertEquals("ERROR", dupRes.getStatus());

        // 4. Update user
        User toUpdate = new User(createdId, "staff_crud", null, "Thủ thư Cập nhật", "ADMIN", "LOCKED");
        Request updateReq = new Request("UPDATE_USER", toUpdate);
        Response updateRes = service.handleRequest(updateReq);
        assertEquals("SUCCESS", updateRes.getStatus());

        // 5. Reset password
        Map<String, Object> resetData = new HashMap<>();
        resetData.put("userId", createdId);
        resetData.put("newPassword", "newpass999");
        Request resetReq = new Request("RESET_PASSWORD", resetData);
        Response resetRes = service.handleRequest(resetReq);
        assertEquals("SUCCESS", resetRes.getStatus());

        // 6. Delete user 1 (root admin) should fail
        Request delAdminReq = new Request("DELETE_USER", 1);
        Response delAdminRes = service.handleRequest(delAdminReq);
        assertEquals("ERROR", delAdminRes.getStatus());

        // 7. Delete created user
        Request delReq = new Request("DELETE_USER", createdId);
        Response delRes = service.handleRequest(delReq);
        assertEquals("SUCCESS", delRes.getStatus());
    }

    @Test
    @DisplayName("Test Live Chat Broadcast and History Lifecycle")
    public void testLiveChatBroadcastAndHistory() {
        // 1. Send valid chat message
        Map<String, Object> chatMsg = new HashMap<>();
        chatMsg.put("sender", "admin");
        chatMsg.put("senderName", "Quản Trị Viên");
        chatMsg.put("senderRole", "ADMIN");
        chatMsg.put("message", "Xin chào toàn thể thủ thư ca trực sáng!");
        chatMsg.put("type", "CHAT");

        Request sendReq = new Request("SEND_CHAT_MESSAGE", chatMsg);
        Response sendRes = service.handleRequest(sendReq);
        assertEquals("SUCCESS", sendRes.getStatus());
        assertNotNull(sendRes.getData());

        // 2. Fetch history
        Request histReq = new Request("GET_CHAT_HISTORY", null);
        Response histRes = service.handleRequest(histReq);
        assertEquals("SUCCESS", histRes.getStatus());
        List<?> messages = (List<?>) histRes.getData();
        assertNotNull(messages);
        assertFalse(messages.isEmpty());

        // 3. Send empty chat message should fail
        Map<String, Object> emptyMsg = new HashMap<>();
        emptyMsg.put("senderRole", "ADMIN");
        emptyMsg.put("message", "   ");
        Request emptyReq = new Request("SEND_CHAT_MESSAGE", emptyMsg);
        Response emptyRes = service.handleRequest(emptyReq);
        assertEquals("ERROR", emptyRes.getStatus());

        // 3.1. Send chat message from regular USER role should fail with permission error
        Map<String, Object> userMsg = new HashMap<>();
        userMsg.put("sender", "regular_user");
        userMsg.put("senderName", "Bạn Đọc");
        userMsg.put("senderRole", "USER");
        userMsg.put("message", "Tin nhắn từ tài khoản không phải staff");
        Response userRes = service.handleRequest(new Request("SEND_CHAT_MESSAGE", userMsg));
        assertEquals("ERROR", userRes.getStatus());
        assertTrue(userRes.getMessage().contains("Từ chối"));

        // 3.2. Send chat message from STAFF role should succeed
        Map<String, Object> staffMsg = new HashMap<>();
        staffMsg.put("sender", "staff1");
        staffMsg.put("senderName", "Thủ Thư");
        staffMsg.put("senderRole", "STAFF");
        staffMsg.put("message", "Tin nhắn từ nhân viên thư viện");
        Response staffRes = service.handleRequest(new Request("SEND_CHAT_MESSAGE", staffMsg));
        assertEquals("SUCCESS", staffRes.getStatus());

        // 4. Clear chat history
        Request clearReq = new Request("CLEAR_CHAT_HISTORY", null);
        Response clearRes = service.handleRequest(clearReq);
        assertEquals("SUCCESS", clearRes.getStatus());
    }

    @Test
    @DisplayName("Test Real-time Reactive Broadcast on Borrow and Return")
    public void testRealtimeBroadcastOnBorrowAndReturn() {
        // Clear history first
        service.handleRequest(new Request("CLEAR_CHAT_HISTORY", null));

        // Borrow a book
        Map<String, Object> borrowData = new HashMap<>();
        borrowData.put("readerId", 1);
        borrowData.put("userId", 1);
        borrowData.put("bookIds", Arrays.asList(101));
        borrowData.put("days", 14);
        Request borrowReq = new Request("BORROW_BOOKS", borrowData);
        Response borrowRes = service.handleRequest(borrowReq);
        assertEquals("SUCCESS", borrowRes.getStatus());

        // Verify broadcast event was generated
        List<com.library.common.model.ChatMessage> history = com.library.server.net.ChatManager.getHistory();
        assertFalse(history.isEmpty());
        com.library.common.model.ChatMessage latestMsg = history.get(history.size() - 1);
        assertEquals("SYNC_BOOKS", latestMsg.getType());
        assertTrue(latestMsg.getMessage().contains("Kho sách đã cập nhật tự động"));

        // Extract borrowingId and return book
        Map<?, ?> borrowingObj = (Map<?, ?>) com.library.common.protocol.NetworkUtils.getMapper().convertValue(borrowRes.getData(), Map.class);
        int borrowingId = Integer.parseInt(borrowingObj.get("borrowingId").toString());
        Map<String, Object> returnData = new HashMap<>();
        returnData.put("borrowingId", borrowingId);
        Request returnReq = new Request("RETURN_BOOKS", returnData);
        Response returnRes = service.handleRequest(returnReq);
        assertEquals("SUCCESS", returnRes.getStatus());

        // Verify return broadcast event
        List<com.library.common.model.ChatMessage> updatedHistory = com.library.server.net.ChatManager.getHistory();
        com.library.common.model.ChatMessage returnMsg = updatedHistory.get(updatedHistory.size() - 1);
        assertEquals("SYNC_BOOKS", returnMsg.getType());
        assertTrue(returnMsg.getMessage().contains("Sách đã trở lại kho"));
    }

    @Test
    @DisplayName("Test Book Reservation Lifecycle and Auto Return Notification Hook")
    public void testBookReservationLifecycleAndReturnHook() {
        // 1. Get initial reservations
        Response getRes = service.handleRequest(new Request("GET_RESERVATIONS", null));
        assertEquals("SUCCESS", getRes.getStatus());
        assertNotNull(getRes.getData());

        // 2. Create a new reservation for Reader 2 and Book 105
        Map<String, Object> newRes = new HashMap<>();
        newRes.put("readerId", 2);
        newRes.put("bookId", 105);
        newRes.put("notes", "Cần mượn gấp làm đồ án");
        Response createRes = service.handleRequest(new Request("CREATE_RESERVATION", newRes));
        assertEquals("SUCCESS", createRes.getStatus());
        assertNotNull(createRes.getData());

        Reservation created = com.library.common.protocol.NetworkUtils.getMapper().convertValue(createRes.getData(), Reservation.class);
        int resId = created.getReservationId();
        assertTrue(resId > 0);
        assertEquals("PENDING", created.getStatus());

        // 3. Borrow book 105 first so we can return it
        Map<String, Object> borrowData = new HashMap<>();
        borrowData.put("readerId", 1);
        borrowData.put("userId", 1);
        borrowData.put("bookIds", Arrays.asList(105));
        borrowData.put("days", 14);
        Response borrowRes = service.handleRequest(new Request("BORROW_BOOKS", borrowData));
        assertEquals("SUCCESS", borrowRes.getStatus());
        Map<?, ?> borrowObj = (Map<?, ?>) com.library.common.protocol.NetworkUtils.getMapper().convertValue(borrowRes.getData(), Map.class);
        int borrowingId = Integer.parseInt(borrowObj.get("borrowingId").toString());

        // Clear chat history to isolate return notifications
        service.handleRequest(new Request("CLEAR_CHAT_HISTORY", null));

        // 4. Return book 105 -> Trigger automatic reservation notification hook
        Map<String, Object> returnData = new HashMap<>();
        returnData.put("borrowingId", borrowingId);
        Response returnRes = service.handleRequest(new Request("RETURN_BOOKS", returnData));
        assertEquals("SUCCESS", returnRes.getStatus());

        // Verify that chat broadcast contains notification hook for the pending reservation
        List<com.library.common.model.ChatMessage> history = com.library.server.net.ChatManager.getHistory();
        boolean foundHookNotice = history.stream().anyMatch(m ->
                "SYNC_RESERVATIONS".equals(m.getType()) && m.getMessage().contains("🔔 [Đặt trước]"));
        assertTrue(foundHookNotice, "Phải có broadcast SYNC_RESERVATIONS thông báo đặt trước sách đã sẵn sàng!");

        // 5. Verify the reservation status changed to NOTIFIED
        Response listRes = service.handleRequest(new Request("GET_RESERVATIONS", null));
        List<?> allRes = (List<?>) listRes.getData();
        boolean notified = false;
        for (Object item : allRes) {
            Reservation r = com.library.common.protocol.NetworkUtils.getMapper().convertValue(item, Reservation.class);
            if (r.getReservationId() == resId) {
                assertEquals("NOTIFIED", r.getStatus());
                notified = true;
                break;
            }
        }
        assertTrue(notified, "Trạng thái đơn đặt trước phải được chuyển sang NOTIFIED sau khi sách được trả về kho.");

        // 6. Fulfill reservation
        Response fulfillRes = service.handleRequest(new Request("FULFILL_RESERVATION", resId));
        assertEquals("SUCCESS", fulfillRes.getStatus());

        // 7. Cancel another reservation test
        Map<String, Object> cancelResData = new HashMap<>();
        cancelResData.put("readerId", 4);
        cancelResData.put("bookId", 106);
        cancelResData.put("notes", "Đăng ký thử nghiệm");
        Response resToCancel = service.handleRequest(new Request("CREATE_RESERVATION", cancelResData));
        assertEquals("SUCCESS", resToCancel.getStatus());
        Reservation cancelObj = com.library.common.protocol.NetworkUtils.getMapper().convertValue(resToCancel.getData(), Reservation.class);

        Response cancelResult = service.handleRequest(new Request("CANCEL_RESERVATION", cancelObj.getReservationId()));
        assertEquals("SUCCESS", cancelResult.getStatus());
    }

    @Test
    @DisplayName("Test Heartbeat PING / PONG Latency Request")
    public void testPingHeartbeat() {
        long now = System.currentTimeMillis();
        Map<String, Object> pingData = new HashMap<>();
        pingData.put("clientTime", now);

        Response res = service.handleRequest(new Request("PING", pingData));
        assertEquals("SUCCESS", res.getStatus());
        assertEquals("PONG", res.getMessage());

        assertNotNull(res.getData());
        Map<?, ?> map = (Map<?, ?>) res.getData();
        assertEquals(now, Long.parseLong(map.get("clientTime").toString()));
        assertTrue(Long.parseLong(map.get("serverTime").toString()) >= now);
    }

    @Test
    @DisplayName("Test USER Portal: Get My Borrowings & Online Renewal Cycle")
    public void testGetMyBorrowingsAndRenewCycle() {
        // 1. Kiểm tra lấy danh sách sách của độc giả (tự động tạo phiếu mẫu nếu tài khoản mới)
        Map<String, Object> reqData = new HashMap<>();
        reqData.put("userId", 888);
        reqData.put("username", "docgia_lan");
        reqData.put("fullName", "Nguyễn Hương Lan");

        Response res = service.handleRequest(new Request("GET_MY_BORROWINGS", reqData));
        assertEquals("SUCCESS", res.getStatus());
        assertNotNull(res.getData());
        assertTrue(res.getData() instanceof List);
        List<?> list = (List<?>) res.getData();
        assertFalse(list.isEmpty(), "Danh sách mượn của độc giả không được rỗng");

        // 2. Lấy borrowingId để thực hiện gia hạn
        Map<?, ?> firstBorrowing = com.library.common.protocol.NetworkUtils.getMapper().convertValue(list.get(0), Map.class);
        int bId = Integer.parseInt(firstBorrowing.get("borrowingId").toString());
        String oldDueDate = firstBorrowing.get("dueDate").toString();

        // 3. Thực hiện gia hạn online thêm 7 ngày
        Map<String, Object> renewData = new HashMap<>();
        renewData.put("borrowingId", bId);
        renewData.put("extraDays", 7);

        Response renewRes = service.handleRequest(new Request("RENEW_BORROWING", renewData));
        assertEquals("SUCCESS", renewRes.getStatus());
        assertTrue(renewRes.getMessage().contains("thành công"));

        // 4. Kiểm tra lại danh sách đã cập nhật hạn trả mới
        Response resAfter = service.handleRequest(new Request("GET_MY_BORROWINGS", reqData));
        List<?> listAfter = (List<?>) resAfter.getData();
        Map<?, ?> updatedBorrowing = com.library.common.protocol.NetworkUtils.getMapper().convertValue(listAfter.get(0), Map.class);
        assertNotEquals(oldDueDate, updatedBorrowing.get("dueDate").toString(), "Hạn trả mới phải khác hạn trả cũ");
    }

    @Test
    @DisplayName("Test Network Simulation & Security Config (Latency, Jitter, Rate Limiting)")
    public void testNetworkSimulationConfigGetAndSet() {
        // 1. Set configuration
        Map<String, Object> setReq = new HashMap<>();
        setReq.put("simulatedLatencyMs", 150);
        setReq.put("jitterEnabled", true);
        setReq.put("rateLimitEnabled", true);
        setReq.put("maxRequestsPerSecond", 20);

        Response setRes = service.handleRequest(new Request("SET_NETWORK_SIM_CONFIG", setReq));
        assertEquals("SUCCESS", setRes.getStatus());

        // 2. Get configuration and assert
        Response getRes = service.handleRequest(new Request("GET_NETWORK_SIM_CONFIG", null));
        assertEquals("SUCCESS", getRes.getStatus());
        assertNotNull(getRes.getData());

        Map<?, ?> config = (Map<?, ?>) getRes.getData();
        assertEquals(150, Integer.parseInt(config.get("simulatedLatencyMs").toString()));
        assertTrue(Boolean.parseBoolean(config.get("jitterEnabled").toString()));
        assertTrue(Boolean.parseBoolean(config.get("rateLimitEnabled").toString()));
        assertEquals(20, Integer.parseInt(config.get("maxRequestsPerSecond").toString()));

        // 3. Reset back to 0 for subsequent unit tests
        setReq.put("simulatedLatencyMs", 0);
        setReq.put("jitterEnabled", false);
        setReq.put("maxRequestsPerSecond", 15);
        service.handleRequest(new Request("SET_NETWORK_SIM_CONFIG", setReq));
    }

    @Test
    @DisplayName("Test QR Payment Protocol Lifecycle & Bank Account Config")
    public void testQrPaymentLifecycleAndConfig() {
        PaymentConfig.setPersistenceEnabledForTest(false);
        // 1. Lấy cấu hình tài khoản ngân hàng mặc định
        Response getCfgRes = service.handleRequest(new Request("GET_PAYMENT_CONFIG", null));
        assertEquals("SUCCESS", getCfgRes.getStatus());
        Map<?, ?> origCfg = (Map<?, ?>) getCfgRes.getData();
        String origBin = origCfg.get("bankBin").toString();
        String origAcc = origCfg.get("accountNo").toString();
        String origName = origCfg.get("accountName").toString();

        assertEquals("970436", origBin);
        assertEquals("1037124080", origAcc);
        assertEquals("VUONG LE BAO NGAN", origName);

        try {
            // 2. Cập nhật cấu hình ngân hàng mới
            Map<String, Object> newCfg = new HashMap<>();
            newCfg.put("bankBin", "970422");
            newCfg.put("accountNo", "1029384756");
            newCfg.put("accountName", "NGUYEN VAN TEST");
            Response setCfgRes = service.handleRequest(new Request("SET_PAYMENT_CONFIG", newCfg));
            assertEquals("SUCCESS", setCfgRes.getStatus());
            Map<?, ?> savedCfg = (Map<?, ?>) setCfgRes.getData();
            assertEquals("970422", savedCfg.get("bankBin"));
            assertEquals("1029384756", savedCfg.get("accountNo"));

            // 3. Tạo phiếu phạt test độc lập
            com.library.common.model.Fine testFine = new com.library.common.model.Fine(
                    0, 504, 35000.0, "UNPAID", "Test QR Payment Socket Flow", null);
            assertTrue(com.library.server.dao.InMemoryStore.saveFine(testFine));
            int fineId = testFine.getFineId();

            // 4. Tạo phiên thanh toán QR qua Socket
            Map<String, Object> qrReq = new HashMap<>();
            qrReq.put("fineId", fineId);
            Response qrRes = service.handleRequest(new Request("CREATE_QR_PAYMENT", qrReq));
            assertEquals("SUCCESS", qrRes.getStatus());
            Map<?, ?> qrData = (Map<?, ?>) qrRes.getData();
            assertEquals(fineId, Integer.parseInt(qrData.get("fineId").toString()));
            assertTrue(qrData.get("vietQrPayload").toString().startsWith("000201010212"));
            assertTrue(qrData.get("mobilePayPath").toString().startsWith("/pay?fineId=" + fineId));
            assertEquals("1029384756", qrData.get("accountNo"));

            // 5. Kiểm tra trạng thái hiện tại là UNPAID
            Response checkRes = service.handleRequest(new Request("CHECK_FINE_STATUS", fineId));
            assertEquals("SUCCESS", checkRes.getStatus());
            assertEquals("UNPAID", ((Map<?, ?>) checkRes.getData()).get("status"));

            // 6. Thanh toán thành công và kiểm tra lại trạng thái PAID
            Map<String, Object> payReq = new HashMap<>();
            payReq.put("fineId", fineId);
            payReq.put("method", "VIETQR_BANK");
            Response payRes = service.handleRequest(new Request("PAY_FINE", payReq));
            assertEquals("SUCCESS", payRes.getStatus());

            Response afterCheck = service.handleRequest(new Request("CHECK_FINE_STATUS", fineId));
            Map<?, ?> afterMap = (Map<?, ?>) afterCheck.getData();
            assertEquals("PAID", afterMap.get("status"));
            assertEquals("VIETQR_BANK", afterMap.get("paymentMethod"));

            // 7. Không cho phép tạo QR lại đối với phiếu đã PAID
            Response dupQrRes = service.handleRequest(new Request("CREATE_QR_PAYMENT", qrReq));
            assertEquals("ERROR", dupQrRes.getStatus());
        } finally {
            // Khôi phục cấu hình tài khoản ngân hàng ban đầu
            Map<String, Object> restore = new HashMap<>();
            restore.put("bankBin", origBin);
            restore.put("accountNo", origAcc);
            restore.put("accountName", origName);
            service.handleRequest(new Request("SET_PAYMENT_CONFIG", restore));
            PaymentConfig.setPersistenceEnabledForTest(true);
        }
    }
}


