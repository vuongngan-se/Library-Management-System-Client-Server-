package com.library.server.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.library.common.model.*;
import com.library.common.protocol.NetworkUtils;
import com.library.common.protocol.Request;
import com.library.common.protocol.Response;
import com.library.common.protocol.VietQRUtils;
import com.library.server.dao.InMemoryStore;
import com.library.server.net.ChatManager;
import com.library.server.net.ClientSessionManager;
import com.library.server.net.EmbeddedHttpServer;

import java.io.File;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public class LibraryService {
    private static final ObjectMapper mapper = NetworkUtils.getMapper();
    private static final Map<Integer, Borrowing> borrowingsStore = new ConcurrentHashMap<>();

    public Response handleRequest(Request request) {
        if (request == null || request.getAction() == null) {
            return Response.error("Yêu cầu không hợp lệ.");
        }

        String action = request.getAction();
        Object data = request.getData();

        try {
            switch (action) {
                case "LOGIN":
                    return handleLogin(data);
                case "VERIFY_2FA":
                    return handleVerify2Fa(data);
                case "LOGOUT":
                    return handleLogout(request);
                case "PING":
                    return handlePing(data);
                case "REGISTER":
                    return handleRegister(data);
                case "GET_2FA_STATUS":
                case "SETUP_2FA":
                case "ENABLE_2FA":
                case "DISABLE_2FA":
                    return handleTwoFactorAction(request);
                case "GET_BOOKS":
                    return Response.success("Lấy danh sách sách thành công", InMemoryStore.getAllBooks());
                case "SEARCH_BOOKS":
                    return handleSearchBooks(data);
                case "ADD_BOOK":
                case "UPDATE_BOOK":
                    return handleSaveBook(data);
                case "DELETE_BOOK":
                    return handleDeleteBook(data);
                case "GET_READERS":
                    return Response.success("Lấy danh sách độc giả thành công", InMemoryStore.getAllReaders());
                case "ADD_READER":
                case "UPDATE_READER":
                    return handleSaveReader(data);
                case "GET_CATEGORIES":
                    return Response.success("Lấy danh sách thể loại thành công", InMemoryStore.getAllCategories());
                case "BORROW_BOOKS":
                    return handleBorrowBooks(data);
                case "RETURN_BOOKS":
                    return handleReturnBooks(data);
                case "RENEW_BORROWING":
                    return handleRenewBorrowing(data);
                case "GET_BORROWINGS":
                    return Response.success("Lấy lịch sử mượn trả thành công", InMemoryStore.getAllBorrowings());
                case "GET_MY_BORROWINGS":
                    return handleGetMyBorrowings(request);
                case "SELF_BORROW_BOOK":
                    return handleSelfBorrowBook(request);
                case "SELF_RETURN_BORROWING":
                    return handleSelfReturnBorrowing(request);
                case "SELF_RESERVE_BOOK":
                    return handleSelfReserveBook(request);
                case "GET_MY_RESERVATIONS":
                    return handleGetMyReservations(request);
                case "SELF_CANCEL_RESERVATION":
                    return handleSelfCancelReservation(request);
                case "GET_MY_FINES":
                    return handleGetMyFines(request);
                case "GET_MY_PROFILE":
                    return handleGetMyProfile(request);
                case "UPDATE_MY_PROFILE":
                    return handleUpdateMyProfile(request);
                case "CHANGE_MY_PASSWORD":
                    return handleChangeMyPassword(request);
                case "GET_FINES":
                    return Response.success("Lấy danh sách phiếu phạt thành công", InMemoryStore.getAllFines());
                case "PAY_FINE":
                    return handlePayFine(data);
                case "CREATE_QR_PAYMENT":
                    return handleCreateQrPayment(data);
                case "CHECK_FINE_STATUS":
                    return handleCheckFineStatus(data);
                case "GET_PAYMENT_CONFIG":
                    return handleGetPaymentConfig();
                case "SET_PAYMENT_CONFIG":
                    return handleSetPaymentConfig(data);
                case "GET_STATS":
                    return handleGetStats();
                case "EXPORT_BOOKS_CSV":
                    return handleExportBooksCsv();
                case "EXPORT_BORROWINGS_CSV":
                    return handleExportBorrowingsCsv();
                case "EXPORT_FINES_CSV":
                    return handleExportFinesCsv();
                case "GET_RESERVATIONS":
                    return Response.success("Lấy danh sách đặt trước thành công", InMemoryStore.getAllReservations());
                case "CREATE_RESERVATION":
                    return handleCreateReservation(data);
                case "CANCEL_RESERVATION":
                    return handleCancelReservation(data);
                case "FULFILL_RESERVATION":
                    return handleFulfillReservation(data);
                case "GET_ACTIVE_SESSIONS":
                    return handleGetActiveSessions();
                case "GET_NETWORK_SIM_CONFIG":
                    return handleGetNetworkSimConfig();
                case "SET_NETWORK_SIM_CONFIG":
                    return handleSetNetworkSimConfig(data);
                case "KICK_SESSION":
                    return handleKickSession(data);
                case "GET_USERS":
                    return Response.success("Lấy danh sách người dùng thành công", InMemoryStore.getAllUsers());
                case "ADD_USER":
                    return handleAddUser(data);
                case "UPDATE_USER":
                    return handleUpdateUser(data);
                case "RESET_PASSWORD":
                    return handleResetPassword(data);
                case "DELETE_USER":
                    return handleDeleteUser(data);
                case "REGISTER_CHAT_LISTENER":
                    return Response.success("Đã đăng ký kênh Chat Listener", null);
                case "SEND_CHAT_MESSAGE":
                    return handleSendChatMessage(data);
                case "GET_CHAT_HISTORY":
                    return Response.success("Lấy lịch sử trò chuyện thành công", ChatManager.getHistory());
                case "CLEAR_CHAT_HISTORY":
                    ChatManager.clearHistory();
                    return Response.success("Đã xóa lịch sử trò chuyện", null);
                case "AI_CHAT_QUERY":
                    return handleAiChatQuery(data);
                case "GET_AI_STATUS":
                    return handleGetAiStatus();
                case "SET_GEMINI_API_KEY":
                    return handleSetGeminiApiKey(data);
                case "GET_BOOK_ASSETS_INFO":
                    return handleGetBookAssetsInfo(data);
                case "UPLOAD_FILE_INIT":
                    return handleUploadFileInit(data);
                case "UPLOAD_FILE_CHUNK":
                    return handleUploadFileChunk(data);
                case "UPLOAD_FILE_COMPLETE":
                    return handleUploadFileComplete(data);
                case "DOWNLOAD_FILE_INIT":
                    return handleDownloadFileInit(data);
                case "DOWNLOAD_FILE_CHUNK":
                    return handleDownloadFileChunk(data);
                default:
                    return Response.error("Hành động không được hỗ trợ: " + action);
            }
        } catch (Exception e) {
            e.printStackTrace();
            return Response.error("Lỗi xử lý yêu cầu trên Server: " + e.getMessage());
        }
    }

    private Response handlePing(Object data) {
        long clientTime = 0L;
        if (data instanceof Number) {
            clientTime = ((Number) data).longValue();
        } else if (data instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) data;
            if (map.containsKey("clientTime")) {
                try {
                    clientTime = Long.parseLong(map.get("clientTime").toString());
                } catch (Exception ignored) {}
            }
        }
        Map<String, Object> pongData = new HashMap<>();
        pongData.put("clientTime", clientTime);
        pongData.put("serverTime", System.currentTimeMillis());
        return Response.success("PONG", pongData);
    }

    private Response handleAiChatQuery(Object data) {
        String query = data != null ? data.toString() : "";
        String answer = AiChatbotService.answerQuery(query);
        return Response.success("AI_RESPONSE", answer);
    }

    private Response handleGetAiStatus() {
        Map<String, Object> status = new HashMap<>();
        boolean isGemini = GeminiApiClient.isConfigured();
        status.put("isGeminiConfigured", isGemini);
        status.put("mode", isGemini ? "GEMINI_API" : "LOCAL_NLP");
        status.put("model", isGemini ? "gemini-1.5-flash" : "Local NLP Engine");
        return Response.success("AI_STATUS", status);
    }

    private Response handleSetGeminiApiKey(Object data) {
        String key = data != null ? data.toString().trim() : "";
        boolean ok = GeminiApiClient.setApiKey(key);
        if (ok) {
            boolean isConfigured = GeminiApiClient.isConfigured();
            return Response.success(isConfigured ? "Đã lưu và kích hoạt Google Gemini API thành công!" : "Đã xóa API Key, chuyển về Local NLP Mode", isConfigured);
        } else {
            return Response.error("Không thể lưu API Key vào file gemini.key");
        }
    }

    private Response handleLogin(Object data) {
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        String username = map.get("username") != null ? map.get("username").toString().trim() : null;
        String password = map.get("password") != null ? map.get("password").toString() : null;

        if (username == null || password == null) {
            return Response.error("Tên đăng nhập và mật khẩu không được trống.");
        }

        User user = InMemoryStore.findUserByUsername(username);
        if (user != null && user.getPassword() != null && SecurityAuthService.verifyPassword(password, user.getPassword())) {
            // Tự động nâng cấp mật khẩu seed cũ (plaintext) sang BCrypt Hash sau lần đăng nhập hợp lệ
            if (!SecurityAuthService.isBcryptHash(user.getPassword())) {
                InMemoryStore.resetPassword(user.getUserId(), SecurityAuthService.hashPassword(password));
            }

            if (SecurityAuthService.isTwoFactorEnabled(user.getUsername())) {
                String preAuthToken = SecurityAuthService.issuePreAuth2FaToken(user);
                Map<String, Object> twoFaData = new HashMap<>();
                twoFaData.put("preAuthToken", preAuthToken);
                twoFaData.put("username", user.getUsername());
                twoFaData.put("fullName", user.getFullName());
                return new Response("2FA_REQUIRED",
                        "Tài khoản đang bật bảo mật 2 lớp (2FA). Vui lòng nhập mã OTP 6 số từ Google Authenticator.",
                        twoFaData);
            }

            User safeUser = buildAuthenticatedUserResponse(user, false);
            return Response.success("Đăng nhập thành công", safeUser);
        }
        return Response.error("Tài khoản hoặc mật khẩu không chính xác.");
    }

    private Response handleVerify2Fa(Object data) {
        if (data == null) {
            return Response.error("Thiếu dữ liệu xác thực 2FA.");
        }
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        String preAuthToken = map.get("preAuthToken") != null ? map.get("preAuthToken").toString().trim() : "";
        String code = map.get("code") != null ? map.get("code").toString().trim() : "";

        SecurityAuthService.TokenClaims claims = SecurityAuthService.verifyToken(preAuthToken, "PRE_AUTH_2FA");
        if (claims == null) {
            return Response.error("Phiên chờ xác minh 2FA đã hết hạn hoặc không hợp lệ. Vui lòng đăng nhập lại.");
        }
        if (!SecurityAuthService.verifyLoginTwoFactor(claims.username, code)) {
            return Response.error("Mã OTP 6 số không chính xác hoặc đã hết hiệu lực.");
        }

        SecurityAuthService.revokeToken(preAuthToken);
        User user = InMemoryStore.findUserByUsername(claims.username);
        if (user == null) {
            return Response.error("Không tìm thấy tài khoản người dùng.");
        }
        User safeUser = buildAuthenticatedUserResponse(user, true);
        return Response.success("Xác thực 2FA & đăng nhập thành công!", safeUser);
    }

    private Response handleLogout(Request request) {
        if (request.getToken() != null && !request.getToken().trim().isEmpty()) {
            SecurityAuthService.revokeToken(request.getToken());
        } else if (request.getData() != null) {
            SecurityAuthService.revokeToken(request.getData().toString());
        }
        return Response.success("Đã đăng xuất & thu hồi Session Token an toàn.", null);
    }

    private Response handleTwoFactorAction(Request request) {
        String action = request.getAction();
        Object data = request.getData();
        Map<?, ?> map = (data instanceof Map) ? mapper.convertValue(data, Map.class) : Collections.emptyMap();

        String username = null;
        if (request.getToken() != null && !request.getToken().trim().isEmpty()) {
            SecurityAuthService.TokenClaims claims = SecurityAuthService.verifyToken(request.getToken(), "SESSION");
            if (claims != null) {
                username = claims.username;
            }
        }
        if ((username == null || username.isEmpty()) && map.get("username") != null) {
            username = map.get("username").toString().trim();
        }
        if (username == null || username.isEmpty()) {
            return Response.error("Không xác định được tài khoản để cấu hình 2FA.");
        }

        switch (action) {
            case "GET_2FA_STATUS": {
                Map<String, Object> status = new HashMap<>();
                status.put("username", username);
                status.put("enabled", SecurityAuthService.isTwoFactorEnabled(username));
                return Response.success("Lấy trạng thái bảo mật 2FA thành công", status);
            }
            case "SETUP_2FA": {
                Map<String, Object> setupData = SecurityAuthService.beginTwoFactorSetup(username);
                return Response.success("Đã tạo khóa thiết lập 2FA Google Authenticator", setupData);
            }
            case "ENABLE_2FA": {
                String otpCode = map.get("code") != null ? map.get("code").toString().trim() : "";
                boolean ok = SecurityAuthService.confirmEnableTwoFactor(username, otpCode);
                if (ok) {
                    return Response.success("Đã kích hoạt bảo mật 2 lớp (2FA) thành công!", true);
                }
                return Response.error("Mã OTP 6 số không khớp. Vui lòng kiểm tra lại đồng hồ hoặc mã QR.");
            }
            case "DISABLE_2FA": {
                String password = map.get("password") != null ? map.get("password").toString() : "";
                String otpCode = map.get("code") != null ? map.get("code").toString().trim() : "";
                User user = InMemoryStore.findUserByUsername(username);
                boolean authorized = (!otpCode.isEmpty() && SecurityAuthService.verifyLoginTwoFactor(username, otpCode))
                        || (!password.isEmpty() && user != null && SecurityAuthService.verifyPassword(password, user.getPassword()));
                if (!authorized) {
                    return Response.error("Vui lòng nhập đúng mã OTP 6 số hiện tại hoặc mật khẩu tài khoản để tắt 2FA.");
                }
                SecurityAuthService.disableTwoFactor(username);
                return Response.success("Đã tắt bảo mật 2 lớp (2FA) cho tài khoản " + username + ".", false);
            }
            default:
                return Response.error("Lệnh 2FA không hợp lệ.");
        }
    }

    private User buildAuthenticatedUserResponse(User user, boolean twoFactorEnabled) {
        User safeUser = new User(
                user.getUserId(),
                user.getUsername(),
                null,
                user.getFullName(),
                user.getRole(),
                user.getStatus()
        );
        safeUser.setTwoFactorEnabled(twoFactorEnabled);
        safeUser.setSessionToken(SecurityAuthService.issueSessionToken(safeUser, "DIRECT"));
        return safeUser;
    }

    private Response handleRegister(Object data) {
        if (data == null) {
            return Response.error("Dữ liệu đăng ký không hợp lệ.");
        }
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        String username = map.get("username") != null ? map.get("username").toString().trim() : null;
        String password = map.get("password") != null ? map.get("password").toString() : null;
        String fullName = map.get("fullName") != null ? map.get("fullName").toString().trim() : null;
        // Đăng ký công khai chỉ dành riêng cho Độc giả (USER)
        String role = "USER";

        if (username == null || username.isEmpty() || password == null || password.isEmpty() || fullName == null || fullName.isEmpty()) {
            return Response.error("Vui lòng điền đầy đủ họ tên, tên đăng nhập và mật khẩu.");
        }

        if (username.length() < 3) {
            return Response.error("Tên đăng nhập phải có ít nhất 3 ký tự.");
        }

        if (password.length() < 6) {
            return Response.error("Mật khẩu phải có ít nhất 6 ký tự.");
        }

        // Check if username already exists
        User existing = InMemoryStore.findUserByUsername(username);
        if (existing != null) {
            return Response.error("Tên đăng nhập '" + username + "' đã được sử dụng. Vui lòng chọn tên khác.");
        }

        User newUser = new User(0, username, SecurityAuthService.hashPassword(password), fullName, role, "ACTIVE");
        boolean ok = InMemoryStore.registerUser(newUser);
        if (ok) {
            // Tự động tạo hồ sơ thẻ độc giả tương ứng trong bảng readers nếu chưa tồn tại
            boolean hasReader = InMemoryStore.getAllReaders().stream()
                    .anyMatch(r -> r.getFullName() != null && r.getFullName().equalsIgnoreCase(fullName));
            if (!hasReader) {
                Reader newReader = new Reader(0, fullName, "", "", "", "ACTIVE");
                InMemoryStore.saveReader(newReader);
            }
            User safeUser = new User(newUser.getUserId(), newUser.getUsername(), null, newUser.getFullName(), newUser.getRole(), newUser.getStatus());
            return Response.success("Đăng ký tài khoản thành công!", safeUser);
        }
        return Response.error("Đăng ký tài khoản thất bại do lỗi hệ thống.");
    }

    private Response handleSearchBooks(Object data) {
        String keyword = data != null ? data.toString().trim().toLowerCase() : "";
        List<Book> books = InMemoryStore.getAllBooks();
        if (keyword.isEmpty()) {
            return Response.success("Tìm kiếm thành công", books);
        }

        List<Book> filtered = books.stream().filter(b ->
                b.getTitle().toLowerCase().contains(keyword) ||
                b.getAuthor().toLowerCase().contains(keyword) ||
                (b.getCategoryName() != null && b.getCategoryName().toLowerCase().contains(keyword)) ||
                (b.getIsbn() != null && b.getIsbn().toLowerCase().contains(keyword))
        ).collect(Collectors.toList());

        return Response.success("Tìm kiếm thành công", filtered);
    }

    private Response handleSaveBook(Object data) {
        Book book = mapper.convertValue(data, Book.class);
        if (book.getTitle() == null || book.getTitle().trim().isEmpty()) {
            return Response.error("Tên sách không được để trống.");
        }
        boolean ok = InMemoryStore.saveBook(book);
        if (ok) {
            FileStorageService.ensureCoverForBook(book);
            ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM", "Thông tin sách '" + book.getTitle() + "' đã được cập nhật.", "SYNC_BOOKS"));
            return Response.success("Lưu thông tin sách thành công", book);
        }
        return Response.error("Thất bại khi lưu thông tin sách.");
    }

    private Response handleDeleteBook(Object data) {
        int bookId = 0;
        if (data instanceof Integer) {
            bookId = (Integer) data;
        } else if (data instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) data;
            bookId = Integer.parseInt(map.get("bookId").toString());
        }

        boolean ok = InMemoryStore.deleteBook(bookId);
        if (ok) {
            FileStorageService.deleteAssetsForBook(bookId);
            ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM", "Một đầu sách (ID: " + bookId + ") đã được xóa khỏi hệ thống.", "SYNC_BOOKS"));
            return Response.success("Xóa sách thành công", bookId);
        }
        return Response.error("Không thể xóa sách.");
    }

    private Response handleSaveReader(Object data) {
        Reader reader = mapper.convertValue(data, Reader.class);
        if (reader.getFullName() == null || reader.getFullName().trim().isEmpty()) {
            return Response.error("Tên độc giả không được để trống.");
        }
        boolean ok = InMemoryStore.saveReader(reader);
        if (ok) {
            ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM", "Thông tin độc giả '" + reader.getFullName() + "' đã được lưu.", "SYNC_READERS"));
            return Response.success("Lưu thông tin độc giả thành công", reader);
        }
        return Response.error("Thất bại khi lưu độc giả.");
    }

    private Reader ensureReaderForUser(User actor, String fallbackFullName, String fallbackUsername) {
        String displayName = (actor != null && actor.getFullName() != null && !actor.getFullName().trim().isEmpty())
                ? actor.getFullName().trim() : fallbackFullName;
        String uname = (actor != null && actor.getUsername() != null && !actor.getUsername().trim().isEmpty())
                ? actor.getUsername().trim() : fallbackUsername;

        List<Reader> allReaders = InMemoryStore.getAllReaders();
        // 1. Ưu tiên liên kết chính xác qua userId trong lịch sử mượn (an toàn kể cả khi nhiều độc giả trùng tên)
        if (actor != null && actor.getUserId() > 0) {
            for (Borrowing b : InMemoryStore.getAllBorrowings()) {
                if (b.getUserId() == actor.getUserId() && b.getReaderId() > 0) {
                    for (Reader r : allReaders) {
                        if (r.getReaderId() == b.getReaderId()) {
                            return r;
                        }
                    }
                }
            }
        }

        // 2. Liên kết theo email mặc định gắn username
        if (uname != null && !uname.isEmpty()) {
            String defaultEmail = uname + "@smartlib.local";
            for (Reader r : allReaders) {
                if (r.getEmail() != null && r.getEmail().equalsIgnoreCase(defaultEmail)) {
                    return r;
                }
            }
        }

        if (displayName != null && !displayName.isEmpty()) {
            for (Reader r : allReaders) {
                if (r.getFullName() != null && r.getFullName().equalsIgnoreCase(displayName)) {
                    return r;
                }
            }
            Reader created = new Reader(0, displayName, "",
                    uname != null && !uname.isEmpty() ? uname + "@smartlib.local" : "", "", "ACTIVE");
            InMemoryStore.saveReader(created);
            return created;
        }
        return null;
    }

    private User resolveRequestActor(Request request, Map<?, ?> fallbackMap) {
        if (request != null && request.getToken() != null && !request.getToken().trim().isEmpty()) {
            SecurityAuthService.TokenClaims claims = SecurityAuthService.verifyToken(request.getToken(), "SESSION");
            if (claims != null && claims.username != null) {
                User dbUser = InMemoryStore.findUserByUsername(claims.username);
                if (dbUser != null) return dbUser;
            }
        }
        if (fallbackMap != null && fallbackMap.get("username") != null) {
            User dbUser = InMemoryStore.findUserByUsername(fallbackMap.get("username").toString().trim());
            if (dbUser != null) return dbUser;
        }
        return null;
    }

    private Response handleGetMyBorrowings(Request request) {
        Object data = request != null ? request.getData() : null;
        Map<?, ?> map = (data instanceof Map) ? mapper.convertValue(data, Map.class) : Collections.emptyMap();
        User actor = resolveRequestActor(request, map);

        String username = actor != null && actor.getUsername() != null ? actor.getUsername()
                : (map.get("username") != null ? map.get("username").toString().trim() : "");
        String fullName = actor != null && actor.getFullName() != null ? actor.getFullName()
                : (map.get("fullName") != null ? map.get("fullName").toString().trim() : "");
        int userId = actor != null && actor.getUserId() > 0 ? actor.getUserId() : 0;
        if (userId <= 0 && map.get("userId") != null) {
            try { userId = Integer.parseInt(map.get("userId").toString()); } catch (Exception ignored) {}
        }
        if (username.isEmpty() && fullName.isEmpty() && userId <= 0) {
            return Response.error("Dữ liệu yêu cầu không hợp lệ.");
        }

        Reader reader = ensureReaderForUser(actor, fullName, username);
        int resolvedReaderId = reader != null ? reader.getReaderId() : (userId > 0 ? userId : 999);

        List<Borrowing> allBorrowings = InMemoryStore.getAllBorrowings();
        List<Borrowing> myBorrowings = new ArrayList<>();

        for (Borrowing b : allBorrowings) {
            boolean match = false;
            if (b.getReaderName() != null && !fullName.isEmpty() && b.getReaderName().equalsIgnoreCase(fullName)) {
                match = true;
            } else if (b.getUserId() == userId && userId > 0) {
                match = true;
            } else if (b.getReaderId() == resolvedReaderId && resolvedReaderId > 0) {
                match = true;
            }
            if (match) {
                myBorrowings.add(b);
            }
        }

        // Nếu độc giả mới tạo tài khoản chưa có phiếu mượn nào: tạo 1 phiếu đang mượn + 1 phiếu quá hạn mẫu để trải nghiệm ngay Gia hạn, Trả sách & Thanh toán QR
        if (myBorrowings.isEmpty() && !fullName.isEmpty()) {
            List<Book> books = InMemoryStore.getAllBooks();
            Book firstBook = books.stream().filter(x -> x.getBookId() == 145).findFirst()
                    .orElse(books.isEmpty() ? null : books.get(0));
            Book secondBook = books.stream().filter(x -> x.getBookId() == 163).findFirst()
                    .orElse(books.size() > 1 ? books.get(1) : firstBook);

            // Phiếu mẫu 2: Quá hạn 3 ngày (15.000 VNĐ) để thử ngay Thanh toán QR Phạt bên USER
            Borrowing overdueSample = new Borrowing();
            overdueSample.setReaderId(resolvedReaderId);
            overdueSample.setReaderName(fullName);
            overdueSample.setUserId(userId);
            overdueSample.setUserName(username);
            overdueSample.setBorrowDate(LocalDate.now().minusDays(17).toString());
            overdueSample.setDueDate(LocalDate.now().minusDays(3).toString());
            overdueSample.setStatus("OVERDUE");
            overdueSample.setFineAmount(15000.0);

            BorrowingDetail det2 = new BorrowingDetail();
            det2.setBookId(secondBook != null ? secondBook.getBookId() : 102);
            det2.setBookTitle(secondBook != null ? secondBook.getTitle() : "Cơ sở dữ liệu MySQL nâng cao");
            det2.setQuantity(1);
            det2.setStatus("OVERDUE");
            overdueSample.setDetails(Collections.singletonList(det2));

            InMemoryStore.saveBorrowing(overdueSample);
            det2.setBorrowingId(overdueSample.getBorrowingId());
            borrowingsStore.put(overdueSample.getBorrowingId(), overdueSample);
            Fine sampleFine = new Fine(0, overdueSample.getBorrowingId(), 15000.0, "UNPAID",
                    "Trễ hạn mẫu 3 ngày (Phiếu #" + overdueSample.getBorrowingId() + ")", LocalDate.now().toString());
            InMemoryStore.saveFine(sampleFine);
            myBorrowings.add(overdueSample);

            // Phiếu mẫu 1: Đang mượn (hạn +11 ngày, 0 VNĐ) để thử Gia hạn +7 ngày & Tải E-Book
            Borrowing activeSample = new Borrowing();
            activeSample.setReaderId(resolvedReaderId);
            activeSample.setReaderName(fullName);
            activeSample.setUserId(userId);
            activeSample.setUserName(username);
            activeSample.setBorrowDate(LocalDate.now().minusDays(3).toString());
            activeSample.setDueDate(LocalDate.now().plusDays(11).toString());
            activeSample.setStatus("BORROWED");
            activeSample.setFineAmount(0.0);

            BorrowingDetail det1 = new BorrowingDetail();
            det1.setBookId(firstBook != null ? firstBook.getBookId() : 101);
            det1.setBookTitle(firstBook != null ? firstBook.getTitle() : "Lập trình Java Socket & Mạng máy tính");
            det1.setQuantity(1);
            det1.setStatus("BORROWED");
            activeSample.setDetails(Collections.singletonList(det1));

            InMemoryStore.saveBorrowing(activeSample);
            det1.setBorrowingId(activeSample.getBorrowingId());
            borrowingsStore.put(activeSample.getBorrowingId(), activeSample);
            myBorrowings.add(activeSample);
        }

        // Sắp xếp nhất quán: BORROWED -> OVERDUE -> RETURNED, mới nhất lên đầu
        myBorrowings.sort((a, b) -> {
            int pA = "BORROWED".equalsIgnoreCase(a.getStatus()) ? 0 : ("OVERDUE".equalsIgnoreCase(a.getStatus()) ? 1 : 2);
            int pB = "BORROWED".equalsIgnoreCase(b.getStatus()) ? 0 : ("OVERDUE".equalsIgnoreCase(b.getStatus()) ? 1 : 2);
            if (pA != pB) return Integer.compare(pA, pB);
            return Integer.compare(b.getBorrowingId(), a.getBorrowingId());
        });

        return Response.success("Lấy danh sách phiếu mượn của độc giả thành công", myBorrowings);
    }

    private Response handleSelfBorrowBook(Request request) {
        if (request == null || !(request.getData() instanceof Map)) {
            return Response.error("Vui lòng chọn sách muốn mượn.");
        }
        Map<?, ?> map = mapper.convertValue(request.getData(), Map.class);
        User actor = resolveRequestActor(request, map);
        String username = actor != null ? actor.getUsername() : (map.get("username") != null ? map.get("username").toString() : "");
        String fullName = actor != null ? actor.getFullName() : (map.get("fullName") != null ? map.get("fullName").toString() : username);
        int userId = actor != null ? actor.getUserId() : (map.get("userId") != null ? Integer.parseInt(map.get("userId").toString()) : 0);

        if (fullName == null || fullName.trim().isEmpty()) {
            return Response.error("Không xác định được tài khoản độc giả để mượn sách.");
        }

        int bookId;
        int days = 14;
        try {
            bookId = Integer.parseInt(map.get("bookId").toString());
            if (map.get("days") != null) {
                days = Integer.parseInt(map.get("days").toString());
            }
        } catch (Exception e) {
            return Response.error("Mã sách hoặc số ngày mượn không hợp lệ.");
        }
        days = Math.max(1, Math.min(30, days));

        Book book = InMemoryStore.getAllBooks().stream().filter(x -> x.getBookId() == bookId).findFirst().orElse(null);
        if (book == null) {
            return Response.error("Không tìm thấy cuốn sách #" + bookId + ".");
        }
        if (book.getAvailableQuantity() <= 0) {
            return Response.error("Sách '" + book.getTitle() + "' hiện đã hết bản khả dụng. Vui lòng dùng nút '📌 Đặt trước Sách'!");
        }

        Reader reader = ensureReaderForUser(actor, fullName, username);
        if (reader == null || !"ACTIVE".equalsIgnoreCase(reader.getCardStatus())) {
            return Response.error("Thẻ độc giả của bạn đang bị khóa hoặc không hợp lệ.");
        }

        // Kiểm tra giới hạn số phiếu đang giữ (tối đa 10 phiếu) — vẫn cho mượn thêm bản khác nếu kho còn sách
        int activeCount = 0;
        for (Borrowing b : InMemoryStore.getAllBorrowings()) {
            boolean isMine = (userId > 0 && b.getUserId() == userId)
                    || b.getReaderId() == reader.getReaderId()
                    || (b.getReaderName() != null && b.getReaderName().equalsIgnoreCase(reader.getFullName()));
            if (!isMine || "RETURNED".equalsIgnoreCase(b.getStatus())) continue;
            activeCount++;
        }
        if (activeCount >= 10) {
            return Response.error("Bạn đang giữ tối đa " + activeCount + "/10 phiếu chưa trả. Vui lòng trả bớt sách trước khi mượn thêm.");
        }

        // Trừ tồn kho sách & tạo phiếu mượn
        book.setAvailableQuantity(book.getAvailableQuantity() - 1);
        InMemoryStore.saveBook(book);

        Borrowing borrowing = new Borrowing();
        borrowing.setReaderId(reader.getReaderId());
        borrowing.setReaderName(reader.getFullName());
        borrowing.setUserId(userId > 0 ? userId : 1);
        borrowing.setUserName(username);
        borrowing.setBorrowDate(LocalDate.now().toString());
        borrowing.setDueDate(LocalDate.now().plusDays(days).toString());
        borrowing.setStatus("BORROWED");
        borrowing.setFineAmount(0.0);

        BorrowingDetail detail = new BorrowingDetail();
        detail.setBookId(bookId);
        detail.setBookTitle(book.getTitle());
        detail.setQuantity(1);
        detail.setStatus("BORROWED");
        borrowing.setDetails(Collections.singletonList(detail));

        InMemoryStore.saveBorrowing(borrowing);
        detail.setBorrowingId(borrowing.getBorrowingId());
        borrowingsStore.put(borrowing.getBorrowingId(), borrowing);

        ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM",
                "Độc giả " + reader.getFullName() + " vừa tự đăng ký mượn '" + book.getTitle() + "' (" + days + " ngày).", "SYNC_BOOKS"));
        return Response.success("Mượn sách '" + book.getTitle() + "' thành công! Hạn trả: " + borrowing.getDueDate(), borrowing);
    }

    private Response handleSelfReturnBorrowing(Request request) {
        if (request == null || request.getData() == null) {
            return Response.error("Thiếu mã phiếu mượn cần trả.");
        }
        Map<?, ?> map = (request.getData() instanceof Map)
                ? mapper.convertValue(request.getData(), Map.class)
                : Collections.singletonMap("borrowingId", request.getData());
        int borrowingId;
        try {
            borrowingId = Integer.parseInt(map.get("borrowingId").toString());
        } catch (Exception e) {
            return Response.error("Mã phiếu mượn không hợp lệ.");
        }

        User actor = resolveRequestActor(request, map);
        Borrowing b = InMemoryStore.findBorrowingById(borrowingId);
        if (b == null) b = borrowingsStore.get(borrowingId);
        if (b == null) {
            return Response.error("Không tìm thấy phiếu mượn #" + borrowingId);
        }

        if (actor != null) {
            Reader reader = ensureReaderForUser(actor, actor.getFullName(), actor.getUsername());
            boolean isOwner = (actor.getUserId() > 0 && b.getUserId() == actor.getUserId())
                    || (reader != null && b.getReaderId() == reader.getReaderId())
                    || (b.getReaderName() != null && actor.getFullName() != null && b.getReaderName().equalsIgnoreCase(actor.getFullName()));
            if (!isOwner) {
                return Response.error("403 Forbidden: Bạn chỉ có thể trả phiếu mượn của chính mình.");
            }
        }
        return processReturnBorrowing(b);
    }

    private Response handleSelfReserveBook(Request request) {
        if (request == null || !(request.getData() instanceof Map)) {
            return Response.error("Thiếu thông tin đặt trước sách.");
        }
        Map<?, ?> map = mapper.convertValue(request.getData(), Map.class);
        User actor = resolveRequestActor(request, map);
        String username = actor != null ? actor.getUsername() : (map.get("username") != null ? map.get("username").toString() : "");
        String fullName = actor != null ? actor.getFullName() : (map.get("fullName") != null ? map.get("fullName").toString() : username);

        int bookId;
        try {
            bookId = Integer.parseInt(map.get("bookId").toString());
        } catch (Exception e) {
            return Response.error("Mã sách đặt trước không hợp lệ.");
        }

        Reader reader = ensureReaderForUser(actor, fullName, username);
        if (reader == null) {
            return Response.error("Không xác định được hồ sơ độc giả.");
        }

        for (Reservation existing : InMemoryStore.getAllReservations()) {
            if (existing.getReaderId() == reader.getReaderId()
                    && existing.getBookId() == bookId
                    && ("PENDING".equalsIgnoreCase(existing.getStatus()) || "NOTIFIED".equalsIgnoreCase(existing.getStatus()))) {
                return Response.error("Bạn đã có đơn đặt trước cuốn sách này rồi (Mã đơn #" + existing.getReservationId() + ").");
            }
        }

        Reservation r = new Reservation();
        r.setReaderId(reader.getReaderId());
        r.setBookId(bookId);
        r.setNotes(map.get("notes") != null ? map.get("notes").toString() : "Độc giả tự đặt trước qua SmartLib");
        return handleCreateReservation(r);
    }

    private Response handleGetMyReservations(Request request) {
        Map<?, ?> map = (request != null && request.getData() instanceof Map)
                ? mapper.convertValue(request.getData(), Map.class) : Collections.emptyMap();
        User actor = resolveRequestActor(request, map);
        String username = actor != null ? actor.getUsername() : (map.get("username") != null ? map.get("username").toString() : "");
        String fullName = actor != null ? actor.getFullName() : (map.get("fullName") != null ? map.get("fullName").toString() : username);

        Reader reader = ensureReaderForUser(actor, fullName, username);
        int readerId = reader != null ? reader.getReaderId() : 0;

        List<Reservation> mine = new ArrayList<>();
        for (Reservation r : InMemoryStore.getAllReservations()) {
            boolean match = (readerId > 0 && r.getReaderId() == readerId)
                    || (r.getReaderName() != null && !fullName.isEmpty() && r.getReaderName().equalsIgnoreCase(fullName));
            if (match) {
                mine.add(r);
            }
        }
        mine.sort((a, b) -> Integer.compare(b.getReservationId(), a.getReservationId()));
        return Response.success("Lấy danh sách đặt trước cá nhân thành công", mine);
    }

    private Response handleSelfCancelReservation(Request request) {
        if (request == null || request.getData() == null) {
            return Response.error("Thiếu mã đơn đặt trước cần hủy.");
        }
        Map<?, ?> map = (request.getData() instanceof Map)
                ? mapper.convertValue(request.getData(), Map.class)
                : Collections.singletonMap("reservationId", request.getData());
        int resId;
        try {
            resId = Integer.parseInt(map.get("reservationId").toString());
        } catch (Exception e) {
            return Response.error("Mã đơn đặt trước không hợp lệ.");
        }

        User actor = resolveRequestActor(request, map);
        String username = actor != null ? actor.getUsername() : (map.get("username") != null ? map.get("username").toString() : "");
        String fullName = actor != null ? actor.getFullName() : (map.get("fullName") != null ? map.get("fullName").toString() : username);
        Reader reader = ensureReaderForUser(actor, fullName, username);

        Reservation target = InMemoryStore.getAllReservations().stream()
                .filter(r -> r.getReservationId() == resId)
                .findFirst().orElse(null);
        if (target == null) {
            return Response.error("Không tìm thấy đơn đặt trước #" + resId);
        }
        if (reader != null) {
            boolean isOwner = (target.getReaderId() > 0 && reader.getReaderId() > 0)
                    ? (target.getReaderId() == reader.getReaderId())
                    : (target.getReaderName() != null && target.getReaderName().equalsIgnoreCase(reader.getFullName()));
            if (!isOwner) {
                return Response.error("403 Forbidden: Bạn chỉ có thể hủy đơn đặt trước của chính mình.");
            }
        }
        if ("CANCELLED".equalsIgnoreCase(target.getStatus()) || "FULFILLED".equalsIgnoreCase(target.getStatus())) {
            return Response.error("Không thể hủy đơn đặt trước đang ở trạng thái '" + target.getStatus() + "'.");
        }
        return handleCancelReservation(resId);
    }

    private Response handleGetMyFines(Request request) {
        Map<?, ?> map = (request != null && request.getData() instanceof Map)
                ? mapper.convertValue(request.getData(), Map.class) : Collections.emptyMap();
        User actor = resolveRequestActor(request, map);
        String username = actor != null ? actor.getUsername() : (map.get("username") != null ? map.get("username").toString() : "");
        String fullName = actor != null ? actor.getFullName() : (map.get("fullName") != null ? map.get("fullName").toString() : username);
        int userId = actor != null ? actor.getUserId() : (map.get("userId") != null ? Integer.parseInt(map.get("userId").toString()) : 0);

        Reader reader = ensureReaderForUser(actor, fullName, username);
        int readerId = reader != null ? reader.getReaderId() : 0;

        Set<Integer> myBorrowingIds = new HashSet<>();
        for (Borrowing b : InMemoryStore.getAllBorrowings()) {
            boolean match = (userId > 0 && b.getUserId() == userId)
                    || (readerId > 0 && b.getReaderId() == readerId)
                    || (b.getReaderName() != null && !fullName.isEmpty() && b.getReaderName().equalsIgnoreCase(fullName));
            if (match) {
                myBorrowingIds.add(b.getBorrowingId());
            }
        }

        List<Fine> myFines = new ArrayList<>();
        for (Fine f : InMemoryStore.getAllFines()) {
            boolean match = myBorrowingIds.contains(f.getBorrowingId())
                    || (readerId > 0 && f.getReaderId() == readerId)
                    || (f.getReaderName() != null && !fullName.isEmpty() && f.getReaderName().equalsIgnoreCase(fullName));
            if (match) {
                myFines.add(f);
            }
        }
        myFines.sort((a, b) -> Integer.compare(b.getFineId(), a.getFineId()));
        return Response.success("Lấy lịch sử tiền phạt cá nhân thành công", myFines);
    }

    private Response handleGetMyProfile(Request request) {
        Map<?, ?> map = (request != null && request.getData() instanceof Map)
                ? mapper.convertValue(request.getData(), Map.class) : Collections.emptyMap();
        User actor = resolveRequestActor(request, map);
        if (actor == null) {
            return Response.error("Không tìm thấy thông tin tài khoản đang đăng nhập.");
        }
        Reader reader = ensureReaderForUser(actor, actor.getFullName(), actor.getUsername());
        return Response.success("Lấy hồ sơ cá nhân thành công", buildProfileMap(actor, reader));
    }

    private Response handleUpdateMyProfile(Request request) {
        if (request == null || !(request.getData() instanceof Map)) {
            return Response.error("Dữ liệu cập nhật hồ sơ không hợp lệ.");
        }
        Map<?, ?> map = mapper.convertValue(request.getData(), Map.class);
        User actor = resolveRequestActor(request, map);
        if (actor == null) {
            return Response.error("Không xác định được tài khoản.");
        }
        String newFullName = map.get("fullName") != null ? map.get("fullName").toString().trim() : "";
        if (newFullName.isEmpty()) {
            return Response.error("Họ và tên không được để trống.");
        }
        String phone = map.get("phone") != null ? map.get("phone").toString().trim() : "";
        String email = map.get("email") != null ? map.get("email").toString().trim() : "";
        String address = map.get("address") != null ? map.get("address").toString().trim() : "";

        Reader reader = ensureReaderForUser(actor, actor.getFullName(), actor.getUsername());
        actor.setFullName(newFullName);
        InMemoryStore.updateUser(new User(actor.getUserId(), actor.getUsername(), null, newFullName, actor.getRole(), actor.getStatus()));

        if (reader != null) {
            reader.setFullName(newFullName);
            reader.setPhone(phone);
            reader.setEmail(email);
            reader.setAddress(address);
            InMemoryStore.saveReader(reader);
            ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM",
                    "Hồ sơ độc giả '" + newFullName + "' vừa được cập nhật.", "SYNC_READERS"));
        }
        return Response.success("Cập nhật hồ sơ cá nhân thành công!", buildProfileMap(actor, reader));
    }

    private Response handleChangeMyPassword(Request request) {
        if (request == null || !(request.getData() instanceof Map)) {
            return Response.error("Dữ liệu đổi mật khẩu không hợp lệ.");
        }
        Map<?, ?> map = mapper.convertValue(request.getData(), Map.class);
        User actor = resolveRequestActor(request, map);
        if (actor == null) {
            return Response.error("Không xác định được tài khoản.");
        }
        String currentPassword = map.get("currentPassword") != null ? map.get("currentPassword").toString() : "";
        String newPassword = map.get("newPassword") != null ? map.get("newPassword").toString() : "";
        if (!SecurityAuthService.verifyPassword(currentPassword, actor.getPassword())) {
            return Response.error("Mật khẩu hiện tại không chính xác.");
        }
        if (newPassword.trim().length() < 6) {
            return Response.error("Mật khẩu mới phải có ít nhất 6 ký tự.");
        }

        boolean ok = InMemoryStore.resetPassword(actor.getUserId(), SecurityAuthService.hashPassword(newPassword));
        if (ok) {
            return Response.success("Đổi mật khẩu thành công! Mật khẩu mới đã được băm BCrypt an toàn.", true);
        }
        return Response.error("Không thể cập nhật mật khẩu.");
    }

    private Map<String, Object> buildProfileMap(User user, Reader reader) {
        Map<String, Object> info = new HashMap<>();
        info.put("userId", user.getUserId());
        info.put("username", user.getUsername());
        info.put("fullName", user.getFullName());
        info.put("role", user.getRole());
        info.put("status", user.getStatus());
        if (reader != null) {
            info.put("readerId", reader.getReaderId());
            info.put("phone", reader.getPhone() != null ? reader.getPhone() : "");
            info.put("email", reader.getEmail() != null ? reader.getEmail() : "");
            info.put("address", reader.getAddress() != null ? reader.getAddress() : "");
            info.put("cardStatus", reader.getCardStatus() != null ? reader.getCardStatus() : "ACTIVE");
        }
        return info;
    }

    private Response handleBorrowBooks(Object data) {
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        int readerId = Integer.parseInt(map.get("readerId").toString());
        int userId = Integer.parseInt(map.get("userId").toString());
        int days = map.containsKey("days") ? Integer.parseInt(map.get("days").toString()) : 14;

        List<Integer> bookIds = mapper.convertValue(map.get("bookIds"), new TypeReference<List<Integer>>() {});

        if (bookIds == null || bookIds.isEmpty()) {
            return Response.error("Danh sách sách mượn không được rỗng.");
        }

        List<Book> allBooks = InMemoryStore.getAllBooks();
        for (int bId : bookIds) {
            Book b = allBooks.stream().filter(x -> x.getBookId() == bId).findFirst().orElse(null);
            if (b == null) {
                return Response.error("Mã sách " + bId + " không tồn tại.");
            }
            if (b.getAvailableQuantity() <= 0) {
                return Response.error("Sách '" + b.getTitle() + "' đã hết bản khả dụng.");
            }
        }

        // Deduct quantity
        for (int bId : bookIds) {
            Book b = allBooks.stream().filter(x -> x.getBookId() == bId).findFirst().orElse(null);
            if (b != null) {
                b.setAvailableQuantity(b.getAvailableQuantity() - 1);
                InMemoryStore.saveBook(b);
            }
        }

        Borrowing borrowing = new Borrowing();
        borrowing.setReaderId(readerId);
        borrowing.setUserId(userId);
        borrowing.setBorrowDate(LocalDate.now().toString());
        borrowing.setDueDate(LocalDate.now().plusDays(days).toString());
        borrowing.setStatus("BORROWED");

        List<BorrowingDetail> details = new ArrayList<>();
        for (int bId : bookIds) {
            Book b = allBooks.stream().filter(x -> x.getBookId() == bId).findFirst().orElse(null);
            BorrowingDetail bd = new BorrowingDetail();
            bd.setBookId(bId);
            bd.setBookTitle(b != null ? b.getTitle() : "Mã " + bId);
            bd.setQuantity(1);
            bd.setStatus("BORROWED");
            details.add(bd);
        }
        borrowing.setDetails(details);
        InMemoryStore.saveBorrowing(borrowing);
        for (BorrowingDetail bd : details) {
            bd.setBorrowingId(borrowing.getBorrowingId());
        }
        borrowingsStore.put(borrowing.getBorrowingId(), borrowing);

        ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM", "Phiếu mượn #" + borrowing.getBorrowingId() + " vừa được tạo. Kho sách đã cập nhật tự động.", "SYNC_BOOKS"));

        return Response.success("Tạo phiếu mượn sách thành công", borrowing);
    }

    private Response handleReturnBooks(Object data) {
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        int borrowingId = Integer.parseInt(map.get("borrowingId").toString());

        Borrowing b = InMemoryStore.findBorrowingById(borrowingId);
        if (b == null) {
            b = borrowingsStore.get(borrowingId);
        }
        if (b == null) {
            return Response.error("Không tìm thấy mã phiếu mượn: " + borrowingId);
        }
        return processReturnBorrowing(b);
    }

    private Response processReturnBorrowing(Borrowing b) {
        int borrowingId = b.getBorrowingId();
        if ("RETURNED".equals(b.getStatus())) {
            return Response.error("Phiếu mượn này đã được trả trước đó.");
        }

        LocalDate now = LocalDate.now();
        b.setStatus("RETURNED");
        b.setReturnDate(now.toString());

        boolean createdOrHasFine = false;
        // Chỉ tạo phạt nếu chưa từng thanh toán cho phiếu này và chưa có phiếu phạt UNPAID sẵn
        if (b.getDueDate() != null && !InMemoryStore.hasPaidFineForBorrowing(borrowingId)) {
            try {
                LocalDate dueDate = LocalDate.parse(b.getDueDate());
                if (now.isAfter(dueDate)) {
                    long overdueDays = java.time.temporal.ChronoUnit.DAYS.between(dueDate, now);
                    if (overdueDays > 0) {
                        double fineAmount = overdueDays * 5000.0;
                        Fine existingUnpaid = InMemoryStore.getAllFines().stream()
                                .filter(f -> f.getBorrowingId() == borrowingId && !"PAID".equalsIgnoreCase(f.getStatus()))
                                .findFirst().orElse(null);
                        if (existingUnpaid != null) {
                            b.setFineAmount(existingUnpaid.getAmount());
                        } else {
                            b.setFineAmount(fineAmount);
                            Fine fine = new Fine(
                                    0,
                                    borrowingId,
                                    fineAmount,
                                    "UNPAID",
                                    "Trễ hạn " + overdueDays + " ngày khi trả sách",
                                    now.toString()
                            );
                            InMemoryStore.saveFine(fine);
                        }
                        createdOrHasFine = true;
                    }
                }
            } catch (Exception ignored) {}
        } else if (InMemoryStore.hasPaidFineForBorrowing(borrowingId)) {
            b.setFineAmount(0.0);
        }

        // Restore quantity
        List<Book> allBooks = InMemoryStore.getAllBooks();
        if (b.getDetails() != null) {
            for (BorrowingDetail detail : b.getDetails()) {
                detail.setStatus("RETURNED");
                detail.setReturnedQuantity(detail.getQuantity());
                Book book = allBooks.stream().filter(x -> x.getBookId() == detail.getBookId()).findFirst().orElse(null);
                if (book != null) {
                    book.setAvailableQuantity(book.getAvailableQuantity() + detail.getQuantity());
                    InMemoryStore.saveBook(book);

                    // Auto notification hook for pending reservations
                    List<Reservation> pendingRes = InMemoryStore.findPendingReservationsByBook(book.getBookId());
                    if (pendingRes != null && !pendingRes.isEmpty()) {
                        Reservation first = pendingRes.get(0);
                        first.setStatus("NOTIFIED");
                        InMemoryStore.updateReservationStatus(first.getReservationId(), "NOTIFIED");
                        ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM",
                                "🔔 [Đặt trước] Cuốn '" + book.getTitle() + "' đã có sẵn! Ưu tiên độc giả " + first.getReaderName() + " (Mã: #" + first.getReaderId() + ") tới nhận sách.",
                                "SYNC_RESERVATIONS"));
                    }
                }
            }
        }

        InMemoryStore.updateBorrowing(b);
        borrowingsStore.put(borrowingId, b);

        ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM", "Phiếu mượn #" + borrowingId + " vừa hoàn tất trả sách. Sách đã trở lại kho.", "SYNC_BOOKS"));
        if (createdOrHasFine) {
            ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM", "Phiếu mượn #" + borrowingId + " có tiền phạt trễ hạn chưa thanh toán.", "SYNC_FINES"));
        }

        String msg = createdOrHasFine
                ? String.format("Trả sách thành công! Lưu ý: phiếu #%d có khoản phạt %.0f VNĐ chưa thanh toán (bạn có thể bấm '💳 Thanh toán QR Phạt').", borrowingId, b.getFineAmount())
                : "Xử lý trả sách thành công! Sách đã được trả về kho.";
        return Response.success(msg, b);
    }

    private Response handleRenewBorrowing(Object data) {
        if (data == null) {
            return Response.error("Dữ liệu gia hạn không hợp lệ.");
        }
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        int borrowingId = Integer.parseInt(map.get("borrowingId").toString());
        int extraDays = map.containsKey("extraDays") ? Integer.parseInt(map.get("extraDays").toString()) : 7;

        Borrowing b = InMemoryStore.findBorrowingById(borrowingId);
        if (b == null) {
            b = borrowingsStore.get(borrowingId);
        }
        if (b == null) {
            return Response.error("Không tìm thấy phiếu mượn #" + borrowingId);
        }
        if (!"BORROWED".equals(b.getStatus())) {
            return Response.error("Chỉ có thể gia hạn phiếu mượn đang trong trạng thái 'Đang mượn'.");
        }

        boolean ok = InMemoryStore.renewBorrowing(borrowingId, extraDays);
        if (ok) {
            Borrowing updated = InMemoryStore.findBorrowingById(borrowingId);
            ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM", "Phiếu mượn #" + borrowingId + " vừa được gia hạn thêm " + extraDays + " ngày.", "SYNC_BOOKS"));
            return Response.success("Gia hạn mượn sách thành công! Hạn trả mới: " + (updated != null ? updated.getDueDate() : ""), updated);
        }
        return Response.error("Không thể gia hạn phiếu mượn.");
    }

    private Response handlePayFine(Object data) {
        int fineId = 0;
        String method = "COUNTER_CASH";
        if (data instanceof Integer) {
            fineId = (Integer) data;
        } else if (data instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) data;
            if (map.get("fineId") != null) {
                fineId = Integer.parseInt(map.get("fineId").toString());
            }
            if (map.get("method") != null) {
                method = map.get("method").toString();
            }
        } else if (data != null) {
            fineId = Integer.parseInt(data.toString());
        }

        if (fineId <= 0) {
            return Response.error("Mã phiếu phạt không hợp lệ.");
        }

        boolean ok = InMemoryStore.payFine(fineId);
        if (ok) {
            PaymentConfig.markSessionPaid(fineId, method);
            ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM", "Phiếu phạt #" + fineId + " vừa được thanh toán thành công.", "SYNC_FINES"));
            return Response.success("Thu tiền phạt thành công!", fineId);
        }
        return Response.error("Không thể cập nhật trạng thái phiếu phạt.");
    }

    private Response handleCreateQrPayment(Object data) {
        int fineId = 0;
        int borrowingId = 0;

        if (data instanceof Number) {
            fineId = ((Number) data).intValue();
        } else if (data instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) data;
            if (map.get("fineId") != null) {
                try { fineId = Integer.parseInt(map.get("fineId").toString()); } catch (Exception ignored) {}
            }
            if (map.get("borrowingId") != null) {
                try { borrowingId = Integer.parseInt(map.get("borrowingId").toString()); } catch (Exception ignored) {}
            }
        }

        Fine fine = fineId > 0 ? InMemoryStore.findFineById(fineId) : null;
        if (fine == null && borrowingId > 0) {
            fine = InMemoryStore.findOrCreateUnpaidFineByBorrowingId(borrowingId);
        }

        if (fine == null) {
            return Response.error("Không tìm thấy khoản tiền phạt cần thanh toán QR.");
        }
        if ("PAID".equalsIgnoreCase(fine.getStatus())) {
            return Response.error("Phiếu phạt #" + fine.getFineId() + " đã được thanh toán trước đó.");
        }
        if (fine.getAmount() <= 0) {
            return Response.error("Số tiền phạt phải lớn hơn 0 VNĐ.");
        }

        PaymentConfig.QrPaymentSession session = PaymentConfig.createOrGetSession(fine.getFineId(), false);
        long amountVnd = Math.round(fine.getAmount());
        String transferContent = "SMARTLIB PHAT " + fine.getFineId();
        String vietQrPayload = VietQRUtils.buildVietQRPayload(
                PaymentConfig.getBankBin(),
                PaymentConfig.getAccountNo(),
                amountVnd,
                transferContent
        );

        String readerName = fine.getReaderName();
        if ((readerName == null || readerName.trim().isEmpty()) && fine.getBorrowingId() > 0) {
            Borrowing b = InMemoryStore.findBorrowingById(fine.getBorrowingId());
            if (b != null) readerName = b.getReaderName();
        }

        Map<String, Object> result = new HashMap<>();
        result.put("fineId", fine.getFineId());
        result.put("borrowingId", fine.getBorrowingId());
        result.put("readerName", readerName != null ? readerName : "Độc giả thư viện");
        result.put("amount", fine.getAmount());
        result.put("reason", fine.getReason() != null ? fine.getReason() : ("Phí phạt phiếu mượn #" + fine.getBorrowingId()));
        result.put("status", fine.getStatus());
        result.put("token", session.token);
        result.put("txRef", session.txRef);
        result.put("bankBin", PaymentConfig.getBankBin());
        result.put("bankName", PaymentConfig.getBankName());
        result.put("accountNo", PaymentConfig.getAccountNo());
        result.put("accountName", PaymentConfig.getAccountName());
        result.put("transferContent", transferContent);
        result.put("vietQrPayload", vietQrPayload);
        result.put("mobilePayPath", "/pay?fineId=" + fine.getFineId() + "&token=" + session.token);
        result.put("httpPort", EmbeddedHttpServer.HTTP_PORT);

        return Response.success("Khởi tạo cổng thanh toán QR thành công", result);
    }

    private Response handleCheckFineStatus(Object data) {
        int fineId = 0;
        if (data instanceof Number) {
            fineId = ((Number) data).intValue();
        } else if (data instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) data;
            if (map.get("fineId") != null) {
                fineId = Integer.parseInt(map.get("fineId").toString());
            }
        }
        if (fineId <= 0) {
            return Response.error("Mã phiếu phạt không hợp lệ.");
        }
        Fine fine = InMemoryStore.findFineById(fineId);
        if (fine == null) {
            return Response.error("Không tìm thấy phiếu phạt #" + fineId);
        }
        PaymentConfig.QrPaymentSession session = PaymentConfig.getSession(fineId);
        Map<String, Object> result = new HashMap<>();
        result.put("fineId", fine.getFineId());
        result.put("status", fine.getStatus());
        result.put("amount", fine.getAmount());
        result.put("txRef", session != null ? session.txRef : "");
        result.put("paymentMethod", session != null && session.paymentMethod != null ? session.paymentMethod : "");
        result.put("paidAt", session != null && session.paidAt != null ? session.paidAt : "");
        return Response.success("Kiểm tra trạng thái phiếu phạt", result);
    }

    private Response handleGetPaymentConfig() {
        Map<String, Object> cfg = new HashMap<>();
        cfg.put("bankBin", PaymentConfig.getBankBin());
        cfg.put("bankName", PaymentConfig.getBankName());
        cfg.put("accountNo", PaymentConfig.getAccountNo());
        cfg.put("accountName", PaymentConfig.getAccountName());
        cfg.put("supportedBanks", VietQRUtils.getSupportedBanks());
        return Response.success("Lấy cấu hình tài khoản nhận QR thành công", cfg);
    }

    private Response handleSetPaymentConfig(Object data) {
        if (data == null) {
            return Response.error("Dữ liệu cấu hình tài khoản không hợp lệ.");
        }
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        String bankBin = map.get("bankBin") != null ? map.get("bankBin").toString() : null;
        String accountNo = map.get("accountNo") != null ? map.get("accountNo").toString() : null;
        String accountName = map.get("accountName") != null ? map.get("accountName").toString() : null;

        if (accountNo == null || accountNo.trim().isEmpty()) {
            return Response.error("Số tài khoản nhận tiền không được để trống.");
        }
        PaymentConfig.updateBankAccount(bankBin, accountNo, accountName);
        return handleGetPaymentConfig();
    }

    // ==========================================
    // CHUNKED TCP SOCKET FILE TRANSFER HANDLERS
    // ==========================================

    private Response handleGetBookAssetsInfo(Object data) {
        if (data instanceof Number) {
            int bookId = ((Number) data).intValue();
            return Response.success("Lấy thông tin tập tin đính kèm sách", FileStorageService.getBookAssetsInfo(bookId));
        } else if (data instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) data;
            if (map.get("bookId") != null) {
                int bookId = Integer.parseInt(map.get("bookId").toString());
                return Response.success("Lấy thông tin tập tin đính kèm sách", FileStorageService.getBookAssetsInfo(bookId));
            }
        }
        return Response.success("Lấy danh sách tập tin đính kèm thư viện", FileStorageService.getAllBooksAssetsSummary());
    }

    private Response handleUploadFileInit(Object data) {
        if (data == null) return Response.error("Thiếu dữ liệu khởi tạo tải lên.");
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        int bookId = Integer.parseInt(map.get("bookId").toString());
        String assetType = map.get("assetType") != null ? map.get("assetType").toString() : "EBOOK";
        String fileName = map.get("fileName") != null ? map.get("fileName").toString() : "file.bin";
        long totalSize = map.get("totalSize") != null ? Long.parseLong(map.get("totalSize").toString()) : 0L;
        int totalChunks = map.get("totalChunks") != null ? Integer.parseInt(map.get("totalChunks").toString()) : 1;

        if (bookId <= 0) {
            return Response.error("Mã sách không hợp lệ.");
        }
        if (totalSize <= 0 || totalSize > FileStorageService.MAX_FILE_SIZE) {
            return Response.error("Kích thước tệp vượt giới hạn cho phép (Tối đa 10 MB).");
        }

        FileStorageService.UploadSession session = FileStorageService.initUploadSession(bookId, assetType, fileName, totalSize, totalChunks);
        Map<String, Object> res = new HashMap<>();
        res.put("transferId", session.transferId);
        res.put("bookId", session.bookId);
        res.put("assetType", session.assetType);
        res.put("fileName", session.safeFileName);
        return Response.success("Sẵn sàng nhận các gói chunk qua TCP Socket", res);
    }

    private Response handleUploadFileChunk(Object data) {
        if (data == null) return Response.error("Dữ liệu chunk rỗng.");
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        String transferId = map.get("transferId") != null ? map.get("transferId").toString() : "";
        String dataBase64 = map.get("dataBase64") != null ? map.get("dataBase64").toString() : "";
        int chunkIndex = map.get("chunkIndex") != null ? Integer.parseInt(map.get("chunkIndex").toString()) : 0;

        FileStorageService.UploadSession session = FileStorageService.getUploadSession(transferId);
        if (session == null) {
            return Response.error("Phiên truyền file không tồn tại hoặc đã hết hạn: " + transferId);
        }

        try {
            byte[] decoded = Base64.getDecoder().decode(dataBase64);
            synchronized (session) {
                if (session.buffer.size() + decoded.length > FileStorageService.MAX_FILE_SIZE) {
                    return Response.error("Tổng dung lượng vượt ngưỡng 10 MB.");
                }
                session.buffer.write(decoded);
                session.receivedChunks++;
            }
            Map<String, Object> res = new HashMap<>();
            res.put("transferId", transferId);
            res.put("chunkIndex", chunkIndex);
            res.put("receivedBytes", session.buffer.size());
            return Response.success("Đã nhận chunk #" + (chunkIndex + 1), res);
        } catch (Exception e) {
            return Response.error("Lỗi giải mã dữ liệu chunk: " + e.getMessage());
        }
    }

    private Response handleUploadFileComplete(Object data) {
        String transferId = "";
        if (data instanceof Map) {
            Object tid = ((Map<?, ?>) data).get("transferId");
            if (tid != null) transferId = tid.toString();
        } else if (data != null) {
            transferId = data.toString();
        }
        FileStorageService.UploadSession session = FileStorageService.getUploadSession(transferId);
        if (session == null) {
            return Response.error("Không tìm thấy phiên upload: " + transferId);
        }
        int bookId = session.bookId;
        String assetType = session.assetType;

        File saved = FileStorageService.completeUploadSession(transferId);
        if (saved == null || !saved.exists()) {
            return Response.error("Không thể lưu file lên kho máy chủ.");
        }

        String label = "COVER".equals(assetType) ? "ảnh bìa" : "E-Book";
        ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM",
                "📁 Sách #" + bookId + " vừa được tải lên " + label + " mới qua TCP Socket.", "SYNC_BOOKS"));
        return Response.success("Tải lên " + label + " thành công!", FileStorageService.getBookAssetsInfo(bookId));
    }

    private Response handleDownloadFileInit(Object data) {
        if (data == null) return Response.error("Thiếu yêu cầu tải file.");
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        int bookId = Integer.parseInt(map.get("bookId").toString());
        String assetType = map.get("assetType") != null ? map.get("assetType").toString() : "EBOOK";

        try {
            FileStorageService.DownloadSession session = FileStorageService.initDownloadSession(bookId, assetType);
            if (session == null) {
                return Response.error("Sách #" + bookId + " chưa có " + ("COVER".equalsIgnoreCase(assetType) ? "ảnh bìa" : "tài liệu E-Book") + " trên máy chủ.");
            }
            Map<String, Object> res = new HashMap<>();
            res.put("transferId", session.transferId);
            res.put("bookId", session.bookId);
            res.put("assetType", session.assetType);
            res.put("fileName", session.fileName);
            res.put("totalSize", session.data.length);
            res.put("chunkSize", session.chunkSize);
            res.put("totalChunks", session.totalChunks);
            return Response.success("Sẵn sàng truyền tải file qua TCP Socket", res);
        } catch (Exception e) {
            return Response.error("Lỗi đọc file từ máy chủ: " + e.getMessage());
        }
    }

    private Response handleDownloadFileChunk(Object data) {
        if (data == null) return Response.error("Thiếu thông tin chunk cần tải.");
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        String transferId = map.get("transferId") != null ? map.get("transferId").toString() : "";
        int chunkIndex = map.get("chunkIndex") != null ? Integer.parseInt(map.get("chunkIndex").toString()) : 0;

        FileStorageService.DownloadSession session = FileStorageService.getDownloadSession(transferId);
        if (session == null) {
            return Response.error("Phiên tải file không tồn tại hoặc đã kết thúc.");
        }
        if (chunkIndex < 0 || chunkIndex >= session.totalChunks) {
            return Response.error("Chỉ số chunk không hợp lệ: " + chunkIndex);
        }

        int offset = chunkIndex * session.chunkSize;
        int len = Math.min(session.chunkSize, session.data.length - offset);
        byte[] slice = Arrays.copyOfRange(session.data, offset, offset + len);
        boolean isLast = (chunkIndex == session.totalChunks - 1);
        if (isLast) {
            FileStorageService.removeDownloadSession(transferId);
        }

        Map<String, Object> res = new HashMap<>();
        res.put("transferId", transferId);
        res.put("chunkIndex", chunkIndex);
        res.put("totalChunks", session.totalChunks);
        res.put("bytesRead", len);
        res.put("dataBase64", Base64.getEncoder().encodeToString(slice));
        res.put("isLast", isLast);
        return Response.success("Chunk " + (chunkIndex + 1) + "/" + session.totalChunks, res);
    }

    private Response handleGetStats() {
        List<Book> books = InMemoryStore.getAllBooks();
        List<Reader> readers = InMemoryStore.getAllReaders();
        List<Borrowing> borrowings = InMemoryStore.getAllBorrowings();

        int totalBooks = books.stream().mapToInt(Book::getQuantity).sum();
        int availableBooks = books.stream().mapToInt(Book::getAvailableQuantity).sum();
        int borrowedCount = (int) borrowings.stream().filter(b -> "BORROWED".equals(b.getStatus())).count();
        int overdueCount = 0;
        LocalDate now = LocalDate.now();

        for (Borrowing b : borrowings) {
            if ("OVERDUE".equals(b.getStatus())) {
                overdueCount++;
            } else if ("BORROWED".equals(b.getStatus()) && b.getDueDate() != null) {
                try {
                    LocalDate due = LocalDate.parse(b.getDueDate());
                    if (now.isAfter(due)) overdueCount++;
                } catch (Exception ignored) {}
            }
        }

        Map<String, Object> stats = new HashMap<>();
        stats.put("totalBookTitles", books.size());
        stats.put("totalBooks", totalBooks);
        stats.put("availableBooks", availableBooks);
        stats.put("totalReaders", readers.size());
        stats.put("activeBorrowings", borrowedCount);
        stats.put("overdueBorrowings", overdueCount);
        stats.put("categoryDistribution", InMemoryStore.getCategoryDistribution());
        stats.put("topBorrowedBooks", InMemoryStore.getTopBorrowedBooks());

        return Response.success("Lấy thống kê thành công", stats);
    }

    private String escapeCsv(Object val) {
        if (val == null) return "";
        String str = String.valueOf(val);
        if (str.contains(",") || str.contains("\"") || str.contains("\n") || str.contains("\r")) {
            str = "\"" + str.replace("\"", "\"\"") + "\"";
        }
        return str;
    }

    private Response handleExportBooksCsv() {
        List<Book> list = InMemoryStore.getAllBooks();
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF'); // UTF-8 BOM for MS Excel compatibility
        sb.append("Mã sách,Tên sách,Tác giả,Thể loại,Nhà xuất bản,Năm xuất bản,Tổng số,Khả dụng,ISBN\n");
        for (Book b : list) {
            sb.append(escapeCsv(b.getBookId())).append(",")
              .append(escapeCsv(b.getTitle())).append(",")
              .append(escapeCsv(b.getAuthor())).append(",")
              .append(escapeCsv(b.getCategoryName())).append(",")
              .append(escapeCsv(b.getPublisher())).append(",")
              .append(escapeCsv(b.getPublishYear())).append(",")
              .append(escapeCsv(b.getQuantity())).append(",")
              .append(escapeCsv(b.getAvailableQuantity())).append(",")
              .append(escapeCsv(b.getIsbn())).append("\n");
        }

        Map<String, String> res = new HashMap<>();
        res.put("fileName", "danh_sach_sach_" + LocalDate.now() + ".csv");
        res.put("csvData", sb.toString());
        return Response.success("Xuất danh sách sách CSV thành công", res);
    }

    private Response handleExportBorrowingsCsv() {
        List<Borrowing> list = InMemoryStore.getAllBorrowings();
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("Mã phiếu,Mã độc giả,Tên độc giả,Thủ thư,Ngày mượn,Hạn trả,Ngày trả,Trạng thái,Tiền phạt\n");
        for (Borrowing b : list) {
            sb.append(escapeCsv(b.getBorrowingId())).append(",")
              .append(escapeCsv(b.getReaderId())).append(",")
              .append(escapeCsv(b.getReaderName())).append(",")
              .append(escapeCsv(b.getUserName())).append(",")
              .append(escapeCsv(b.getBorrowDate())).append(",")
              .append(escapeCsv(b.getDueDate())).append(",")
              .append(escapeCsv(b.getReturnDate())).append(",")
              .append(escapeCsv(b.getStatus())).append(",")
              .append(escapeCsv(b.getFineAmount())).append("\n");
        }

        Map<String, String> res = new HashMap<>();
        res.put("fileName", "lich_su_muon_tra_" + LocalDate.now() + ".csv");
        res.put("csvData", sb.toString());
        return Response.success("Xuất lịch sử mượn trả CSV thành công", res);
    }

    private Response handleExportFinesCsv() {
        List<Fine> list = InMemoryStore.getAllFines();
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("Mã phiếu phạt,Mã phiếu mượn,Mã độc giả,Tên độc giả,Số tiền (VNĐ),Trạng thái,Lý do vi phạm,Ngày tạo\n");
        for (Fine f : list) {
            sb.append(escapeCsv(f.getFineId())).append(",")
              .append(escapeCsv(f.getBorrowingId())).append(",")
              .append(escapeCsv(f.getReaderId())).append(",")
              .append(escapeCsv(f.getReaderName())).append(",")
              .append(escapeCsv(f.getAmount())).append(",")
              .append(escapeCsv(f.getStatus())).append(",")
              .append(escapeCsv(f.getReason())).append(",")
              .append(escapeCsv(f.getCreatedAt())).append("\n");
        }

        Map<String, String> res = new HashMap<>();
        res.put("fileName", "danh_sach_tien_phat_" + LocalDate.now() + ".csv");
        res.put("csvData", sb.toString());
        return Response.success("Xuất danh sách tiền phạt CSV thành công", res);
    }

    private Response handleGetActiveSessions() {
        Map<String, Object> map = new HashMap<>();
        map.put("sessions", ClientSessionManager.getAllSessions());
        map.put("activeCount", ClientSessionManager.getActiveSessionCount());
        map.put("totalRequests", ClientSessionManager.getTotalRequests());
        map.put("serverPort", 8888);
        return Response.success("Lấy danh sách phiên kết nối thành công", map);
    }

    private Response handleKickSession(Object data) {
        String sessionId = null;
        if (data instanceof String) {
            sessionId = (String) data;
        } else if (data instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) data;
            Object sid = map.get("sessionId");
            if (sid != null) sessionId = sid.toString();
        }

        if (sessionId == null || sessionId.trim().isEmpty()) {
            return Response.error("Mã phiên kết nối không hợp lệ.");
        }

        boolean ok = ClientSessionManager.kickSession(sessionId.trim());
        if (ok) {
            return Response.success("Đã ngắt kết nối thành công phiên: " + sessionId, sessionId);
        } else {
            return Response.error("Không tìm thấy phiên kết nối đang mở với mã: " + sessionId);
        }
    }

    private Response handleGetNetworkSimConfig() {
        Map<String, Object> map = new HashMap<>();
        map.put("simulatedLatencyMs", com.library.server.net.NetworkSimulationConfig.getSimulatedLatencyMs());
        map.put("jitterEnabled", com.library.server.net.NetworkSimulationConfig.isJitterEnabled());
        map.put("rateLimitEnabled", com.library.server.net.NetworkSimulationConfig.isRateLimitEnabled());
        map.put("maxRequestsPerSecond", com.library.server.net.NetworkSimulationConfig.getMaxRequestsPerSecond());
        return Response.success("Lấy cấu hình mô phỏng mạng thành công", map);
    }

    private Response handleSetNetworkSimConfig(Object data) {
        if (data == null) {
            return Response.error("Dữ liệu cấu hình không hợp lệ.");
        }
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        if (map.containsKey("simulatedLatencyMs")) {
            try {
                int lat = Integer.parseInt(map.get("simulatedLatencyMs").toString());
                com.library.server.net.NetworkSimulationConfig.setSimulatedLatencyMs(lat);
            } catch (Exception ignored) {}
        }
        if (map.containsKey("jitterEnabled")) {
            boolean jitter = Boolean.parseBoolean(map.get("jitterEnabled").toString());
            com.library.server.net.NetworkSimulationConfig.setJitterEnabled(jitter);
        }
        if (map.containsKey("rateLimitEnabled")) {
            boolean rl = Boolean.parseBoolean(map.get("rateLimitEnabled").toString());
            com.library.server.net.NetworkSimulationConfig.setRateLimitEnabled(rl);
        }
        if (map.containsKey("maxRequestsPerSecond")) {
            try {
                int maxReq = Integer.parseInt(map.get("maxRequestsPerSecond").toString());
                com.library.server.net.NetworkSimulationConfig.setMaxRequestsPerSecond(maxReq);
            } catch (Exception ignored) {}
        }

        ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "ADMIN",
                "⚙️ [Mô phỏng mạng] Độ trễ giả lập = " + com.library.server.net.NetworkSimulationConfig.getSimulatedLatencyMs() + "ms, " +
                "Chống DoS = " + (com.library.server.net.NetworkSimulationConfig.isRateLimitEnabled() ? "BẬT" : "TẮT") + " (" +
                com.library.server.net.NetworkSimulationConfig.getMaxRequestsPerSecond() + " req/s)",
                "SYNC_NETWORK"));

        return handleGetNetworkSimConfig();
    }

    private Response handleAddUser(Object data) {
        User user = mapper.convertValue(data, User.class);
        if (user.getUsername() == null || user.getUsername().trim().length() < 3) {
            return Response.error("Tên đăng nhập phải có ít nhất 3 ký tự.");
        }
        if (user.getPassword() == null || user.getPassword().trim().length() < 4) {
            return Response.error("Mật khẩu phải có ít nhất 4 ký tự.");
        }
        if (user.getFullName() == null || user.getFullName().trim().isEmpty()) {
            return Response.error("Họ và tên không được để trống.");
        }

        User existing = InMemoryStore.findUserByUsername(user.getUsername().trim());
        if (existing != null) {
            return Response.error("Tên đăng nhập '" + user.getUsername() + "' đã tồn tại!");
        }

        if (user.getRole() == null || user.getRole().trim().isEmpty()) {
            user.setRole("STAFF");
        }
        if (user.getStatus() == null || user.getStatus().trim().isEmpty()) {
            user.setStatus("ACTIVE");
        }

        user.setPassword(SecurityAuthService.hashPassword(user.getPassword()));
        boolean ok = InMemoryStore.registerUser(user);
        if (ok) {
            User safe = new User(user.getUserId(), user.getUsername(), null, user.getFullName(), user.getRole(), user.getStatus());
            return Response.success("Tạo tài khoản người dùng thành công!", safe);
        }
        return Response.error("Không thể tạo tài khoản trên máy chủ.");
    }

    private Response handleUpdateUser(Object data) {
        User user = mapper.convertValue(data, User.class);
        if (user.getUserId() <= 0) {
            return Response.error("Mã người dùng không hợp lệ.");
        }
        if (user.getFullName() == null || user.getFullName().trim().isEmpty()) {
            return Response.error("Họ và tên không được để trống.");
        }

        if (user.getPassword() != null && !user.getPassword().trim().isEmpty()) {
            user.setPassword(SecurityAuthService.hashPassword(user.getPassword().trim()));
        }
        boolean ok = InMemoryStore.updateUser(user);
        if (ok) {
            return Response.success("Cập nhật thông tin tài khoản thành công!", user);
        }
        return Response.error("Không tìm thấy người dùng để cập nhật.");
    }

    private Response handleResetPassword(Object data) {
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        Object uidObj = map.get("userId");
        Object passObj = map.get("newPassword");
        if (uidObj == null || passObj == null) {
            return Response.error("Mã người dùng và mật khẩu mới không được để trống.");
        }
        int userId = Integer.parseInt(uidObj.toString());
        String newPassword = passObj.toString().trim();
        if (newPassword.length() < 4) {
            return Response.error("Mật khẩu mới phải có ít nhất 4 ký tự.");
        }

        boolean ok = InMemoryStore.resetPassword(userId, SecurityAuthService.hashPassword(newPassword));
        if (ok) {
            return Response.success("Đổi mật khẩu người dùng thành công!", userId);
        }
        return Response.error("Không tìm thấy người dùng để đổi mật khẩu.");
    }

    private Response handleDeleteUser(Object data) {
        int userId = 0;
        if (data instanceof Integer) {
            userId = (Integer) data;
        } else if (data instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) data;
            Object idObj = map.get("userId");
            if (idObj != null) userId = Integer.parseInt(idObj.toString());
        } else if (data != null) {
            userId = Integer.parseInt(data.toString());
        }

        if (userId <= 0) {
            return Response.error("Mã người dùng không hợp lệ.");
        }
        if (userId == 1) {
            return Response.error("Không thể xóa tài khoản Quản trị viên gốc (admin)!");
        }

        boolean ok = InMemoryStore.deleteUser(userId);
        if (ok) {
            return Response.success("Đã xóa tài khoản thành công!", userId);
        }
        return Response.error("Không tìm thấy người dùng để xóa.");
    }

    private Response handleSendChatMessage(Object data) {
        if (data == null) {
            return Response.error("Dữ liệu tin nhắn rỗng.");
        }
        Map<?, ?> map = mapper.convertValue(data, Map.class);
        String sender = (String) map.get("sender");
        String senderName = (String) map.get("senderName");
        String senderRole = (String) map.get("senderRole");
        String message = (String) map.get("message");
        String type = (String) map.get("type");

        if (message == null || message.trim().isEmpty()) {
            return Response.error("Nội dung tin nhắn không được để trống.");
        }

        // Phân quyền bảo mật: Kênh chat nội bộ chỉ dành cho ADMIN và STAFF
        if (!"ADMIN".equalsIgnoreCase(senderRole) && !"STAFF".equalsIgnoreCase(senderRole)) {
            return Response.error("Từ chối truy cập: Kênh chat này là nội bộ, chỉ dành riêng cho Quản trị viên (ADMIN) và Thủ thư (STAFF).");
        }

        if (sender == null) sender = "Unknown";
        if (senderName == null) senderName = sender;
        if (senderRole == null) senderRole = "STAFF";
        if (type == null) type = "CHAT";

        ChatMessage chatMsg = new ChatMessage(sender, senderName, senderRole, message.trim(), type);
        ChatManager.broadcast(chatMsg);
        return Response.success("Gửi tin nhắn thành công", chatMsg);
    }

    private Response handleCreateReservation(Object data) {
        if (data == null) {
            return Response.error("Dữ liệu đặt trước không hợp lệ.");
        }
        Reservation r = mapper.convertValue(data, Reservation.class);
        if (r.getReaderId() <= 0) {
            return Response.error("Mã độc giả không hợp lệ.");
        }
        if (r.getBookId() <= 0) {
            return Response.error("Mã sách không hợp lệ.");
        }

        Reader reader = InMemoryStore.getAllReaders().stream()
                .filter(x -> x.getReaderId() == r.getReaderId())
                .findFirst().orElse(null);
        if (reader == null) {
            return Response.error("Không tìm thấy độc giả #" + r.getReaderId());
        }
        if (!"ACTIVE".equalsIgnoreCase(reader.getCardStatus())) {
            return Response.error("Thẻ độc giả đang bị khóa hoặc hết hạn. Không thể đặt trước!");
        }

        Book book = InMemoryStore.getAllBooks().stream()
                .filter(x -> x.getBookId() == r.getBookId())
                .findFirst().orElse(null);
        if (book == null) {
            return Response.error("Không tìm thấy cuốn sách #" + r.getBookId());
        }

        r.setReaderName(reader.getFullName());
        r.setBookTitle(book.getTitle());
        r.setStatus("PENDING");
        if (r.getReserveDate() == null || r.getReserveDate().trim().isEmpty()) {
            r.setReserveDate(LocalDate.now().toString());
        }

        boolean saved = InMemoryStore.saveReservation(r);
        if (saved) {
            ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM",
                    "Độc giả " + r.getReaderName() + " vừa đặt trước cuốn '" + r.getBookTitle() + "'.", "SYNC_RESERVATIONS"));
            return Response.success("Đặt trước sách thành công!", r);
        }
        return Response.error("Không thể lưu thông tin đặt trước.");
    }

    private Response handleCancelReservation(Object data) {
        int resId = 0;
        if (data instanceof Integer) {
            resId = (Integer) data;
        } else if (data instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) data;
            Object idObj = map.get("reservationId");
            if (idObj != null) resId = Integer.parseInt(idObj.toString());
        } else if (data != null) {
            resId = Integer.parseInt(data.toString());
        }

        if (resId <= 0) {
            return Response.error("Mã đặt trước không hợp lệ.");
        }

        boolean ok = InMemoryStore.cancelReservation(resId);
        if (ok) {
            ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM",
                    "Đơn đặt trước #" + resId + " đã bị hủy.", "SYNC_RESERVATIONS"));
            return Response.success("Hủy đặt trước thành công!", resId);
        }
        return Response.error("Không tìm thấy mã đặt trước để hủy.");
    }

    private Response handleFulfillReservation(Object data) {
        int resId = 0;
        if (data instanceof Integer) {
            resId = (Integer) data;
        } else if (data instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) data;
            Object idObj = map.get("reservationId");
            if (idObj != null) resId = Integer.parseInt(idObj.toString());
        } else if (data != null) {
            resId = Integer.parseInt(data.toString());
        }

        if (resId <= 0) {
            return Response.error("Mã đặt trước không hợp lệ.");
        }

        boolean ok = InMemoryStore.updateReservationStatus(resId, "FULFILLED");
        if (ok) {
            ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM",
                    "Đơn đặt trước #" + resId + " đã hoàn tất nhận sách.", "SYNC_RESERVATIONS"));
            return Response.success("Hoàn tất đặt trước thành công!", resId);
        }
        return Response.error("Không tìm thấy mã đặt trước để hoàn tất.");
    }
}
