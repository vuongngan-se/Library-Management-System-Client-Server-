package com.library.server.net;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.library.common.model.Book;
import com.library.common.model.Borrowing;
import com.library.common.model.ChatMessage;
import com.library.common.model.Fine;
import com.library.common.model.Reader;
import com.library.common.protocol.NetworkUtils;
import com.library.common.protocol.VietQRUtils;
import com.library.server.dao.InMemoryStore;
import com.library.server.service.FileStorageService;
import com.library.server.service.PaymentConfig;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * Embedded HTTP Server (Cổng 8080): Cung cấp Mini Web Portal cho điện thoại di động
 * và REST API tra cứu dữ liệu thư viện mà không cần cài ứng dụng Client.
 */
public class EmbeddedHttpServer {
    public static final int HTTP_PORT = 8080;
    private static final ObjectMapper mapper = NetworkUtils.getMapper();
    private final int port;
    private volatile int actualPort;
    private HttpServer server;
    private volatile boolean running = false;

    public EmbeddedHttpServer() {
        this(HTTP_PORT);
    }

    public EmbeddedHttpServer(int port) {
        this.port = port;
    }

    public int getPort() {
        if (actualPort > 0) return actualPort;
        return port > 0 ? port : HTTP_PORT;
    }

    public synchronized void start() {
        if (running) return;
        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
            actualPort = server.getAddress().getPort();
            server.setExecutor(Executors.newFixedThreadPool(6));

            // Đăng ký các Web Handlers
            server.createContext("/", new RootWebHandler());
            server.createContext("/pay", new PayFineWebHandler());
            server.createContext("/api/stats", new StatsApiHandler());
            server.createContext("/api/books", new BooksApiHandler());
            server.createContext("/api/books/assets", new BookAssetsApiHandler());
            server.createContext("/api/books/cover", new BookFileServeHandler("COVER"));
            server.createContext("/api/books/ebook", new BookFileServeHandler("EBOOK"));
            server.createContext("/api/sessions", new SessionsApiHandler());
            server.createContext("/api/ai-chat", new AiChatApiHandler());
            server.createContext("/api/fines/status", new FineStatusApiHandler());
            server.createContext("/api/fines/pay", new PayFineApiHandler());

            server.start();
            running = true;
            System.out.println("[HTTP Web Server] Đã kích hoạt Cổng Web Di Động tại http://localhost:" + getPort() + " (Cổng HTTP: " + getPort() + ")");
        } catch (IOException e) {
            System.err.println("[HTTP Web Server] Không thể khởi động cổng HTTP " + HTTP_PORT + ": " + e.getMessage());
        }
    }

    public synchronized void stop() {
        if (!running || server == null) return;
        server.stop(1);
        running = false;
        System.out.println("[HTTP Web Server] Đã dừng Cổng Web Di Động.");
    }

    public static String getLocalIpAddress() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (iface.isLoopback() || !iface.isUp()) continue;
                Enumeration<InetAddress> addresses = iface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (!addr.isLoopbackAddress() && addr.getHostAddress().indexOf(':') == -1) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {}
        return "127.0.0.1";
    }

    // ==========================================
    // HANDLERS
    // ==========================================

    /**
     * Handler trả về trang Web HTML5 Responsive dành cho Mobile & Desktop
     */
    private static class RootWebHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            if (!"/".equals(path) && !"/index.html".equals(path)) {
                sendResponse(exchange, 404, "text/plain", "404 Not Found");
                return;
            }

            String html = generateMobilePortalHtml();
            sendResponse(exchange, 200, "text/html; charset=UTF-8", html);
        }
    }

    /**
     * REST API trả về JSON thống kê
     */
    private static class StatsApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");

            List<Book> books = InMemoryStore.getAllBooks();
            List<Reader> readers = InMemoryStore.getAllReaders();
            List<Borrowing> borrowings = InMemoryStore.getAllBorrowings();

            int totalBooks = books.stream().mapToInt(Book::getQuantity).sum();
            int availableBooks = books.stream().mapToInt(Book::getAvailableQuantity).sum();
            long activeBorrowings = borrowings.stream().filter(b -> "BORROWED".equals(b.getStatus())).count();

            Map<String, Object> stats = new HashMap<>();
            stats.put("totalBooks", totalBooks);
            stats.put("availableBooks", availableBooks);
            stats.put("totalReaders", readers.size());
            stats.put("activeBorrowings", activeBorrowings);
            stats.put("activeSockets", ClientSessionManager.getActiveSessionCount());
            stats.put("serverTime", LocalDate.now().toString());

            String json = mapper.writeValueAsString(stats);
            sendResponse(exchange, 200, "application/json; charset=UTF-8", json);
        }
    }

    /**
     * REST API tìm kiếm và lấy danh sách sách
     */
    private static class BooksApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");

            String query = exchange.getRequestURI().getQuery();
            String search = "";
            if (query != null && query.contains("search=")) {
                for (String param : query.split("&")) {
                    String[] pair = param.split("=");
                    if (pair.length == 2 && "search".equals(pair[0])) {
                        try {
                            search = java.net.URLDecoder.decode(pair[1], StandardCharsets.UTF_8).trim().toLowerCase();
                        } catch (Exception ignored) {}
                    }
                }
            }

            List<Book> list = InMemoryStore.getAllBooks();
            if (!search.isEmpty()) {
                final String q = search;
                list = list.stream().filter(b ->
                        (b.getTitle() != null && b.getTitle().toLowerCase().contains(q)) ||
                        (b.getAuthor() != null && b.getAuthor().toLowerCase().contains(q)) ||
                        (b.getCategoryName() != null && b.getCategoryName().toLowerCase().contains(q))
                ).collect(Collectors.toList());
            }

            String json = mapper.writeValueAsString(list);
            sendResponse(exchange, 200, "application/json; charset=UTF-8", json);
        }
    }

    /**
     * REST API trả về bản đồ thông tin ảnh bìa / E-Book của toàn bộ sách
     */
    private static class BookAssetsApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            String json = mapper.writeValueAsString(FileStorageService.getAllBooksAssetsSummary());
            sendResponse(exchange, 200, "application/json; charset=UTF-8", json);
        }
    }

    /**
     * HTTP Handler phục vụ Ảnh bìa sách và Tải/Đọc trực tiếp E-Book PDF trên điện thoại
     */
    private static class BookFileServeHandler implements HttpHandler {
        private final String assetType;

        public BookFileServeHandler(String assetType) {
            this.assetType = assetType;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            Map<String, String> params = parseQueryParams(exchange.getRequestURI().getQuery());
            int bookId = parseIntSafe(params.get("bookId"));
            java.io.File file = bookId > 0 ? FileStorageService.findAssetFile(bookId, assetType) : null;
            if (file == null || !file.exists()) {
                sendResponse(exchange, 404, "text/plain; charset=UTF-8", "File not found for book #" + bookId);
                return;
            }
            byte[] bytes = java.nio.file.Files.readAllBytes(file.toPath());
            String lower = file.getName().toLowerCase();
            String contentType = "COVER".equals(assetType)
                    ? (lower.endsWith(".jpg") || lower.endsWith(".jpeg") ? "image/jpeg" : "image/png")
                    : (lower.endsWith(".pdf") ? "application/pdf" : "application/octet-stream");

            exchange.getResponseHeaders().set("Content-Type", contentType);
            if ("EBOOK".equals(assetType)) {
                FileStorageService.BookAssetsInfo meta = FileStorageService.getBookAssetsInfo(bookId);
                String fname = meta.ebookFileName != null ? meta.ebookFileName : ("ebook_" + bookId + ".pdf");
                exchange.getResponseHeaders().set("Content-Disposition", "inline; filename=\"" + fname + "\"");
            }
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    /**
     * REST API lấy danh sách phiên socket
     */
    private static class SessionsApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");

            Map<String, Object> data = new HashMap<>();
            data.put("activeCount", ClientSessionManager.getActiveSessionCount());
            data.put("totalRequests", ClientSessionManager.getTotalRequests());
            data.put("sessions", ClientSessionManager.getAllSessions());

            String json = mapper.writeValueAsString(data);
            sendResponse(exchange, 200, "application/json; charset=UTF-8", json);
        }
    }

    /**
     * REST API Trợ lý AI Hỏi Sách qua HTTP (/api/ai-chat?query=...)
     */
    private static class AiChatApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type");
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");

            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 204, "application/json; charset=UTF-8", "");
                return;
            }

            String query = "";
            if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                String rawQuery = exchange.getRequestURI().getQuery();
                if (rawQuery != null && rawQuery.contains("query=")) {
                    for (String param : rawQuery.split("&")) {
                        String[] pair = param.split("=");
                        if (pair.length == 2 && "query".equals(pair[0])) {
                            try {
                                query = java.net.URLDecoder.decode(pair[1], StandardCharsets.UTF_8).trim();
                            } catch (Exception ignored) {}
                        }
                    }
                }
            } else if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                try {
                    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).trim();
                    if (body.startsWith("{")) {
                        Map<?, ?> map = mapper.readValue(body, Map.class);
                        Object qObj = map.get("query");
                        if (qObj != null) query = qObj.toString().trim();
                    } else {
                        query = body;
                    }
                } catch (Exception ignored) {}
            }

            if (query.isEmpty()) {
                Map<String, Object> err = new HashMap<>();
                err.put("status", "ERROR");
                err.put("message", "Vui lòng truyền tham số 'query' qua URL query string hoặc JSON POST body.");
                sendResponse(exchange, 400, "application/json; charset=UTF-8", mapper.writeValueAsString(err));
                return;
            }

            String answer = com.library.server.service.AiChatbotService.answerQuery(query);
            Map<String, Object> result = new HashMap<>();
            result.put("status", "SUCCESS");
            result.put("query", query);
            result.put("answer", answer);

            String json = mapper.writeValueAsString(result);
            sendResponse(exchange, 200, "application/json; charset=UTF-8", json);
        }
    }

    /**
     * Trang Web Di Động Thanh Toán Tiền Phạt qua QR (/pay?fineId=...&token=...)
     */
    private static class PayFineWebHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Map<String, String> params = parseQueryParams(exchange.getRequestURI().getQuery());
            int fineId = parseIntSafe(params.get("fineId"));
            String token = params.getOrDefault("token", "");

            Fine fine = fineId > 0 ? InMemoryStore.findFineById(fineId) : null;
            if (fine == null) {
                String notFoundHtml = "<!DOCTYPE html><html lang='vi'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width,initial-scale=1.0'><title>Không tìm thấy hóa đơn</title></head>" +
                        "<body style='font-family:sans-serif;background:#f1f5f9;padding:30px;text-align:center;'>" +
                        "<div style='max-width:420px;margin:40px auto;background:white;padding:24px;border-radius:16px;box-shadow:0 4px 12px rgba(0,0,0,0.08);'>" +
                        "<div style='font-size:42px;margin-bottom:10px;'>🔍</div>" +
                        "<h2 style='color:#0f172a;margin-bottom:8px;'>Không tìm thấy phiếu phạt</h2>" +
                        "<p style='color:#64748b;font-size:14px;margin-bottom:18px;'>Mã phiếu phạt #" + fineId + " không tồn tại trong hệ thống.</p>" +
                        "<a href='/' style='display:inline-block;background:#2563eb;color:white;padding:10px 18px;border-radius:8px;text-decoration:none;font-weight:bold;'>Về trang chủ Mobile Portal</a>" +
                        "</div></body></html>";
                sendResponse(exchange, 404, "text/html; charset=UTF-8", notFoundHtml);
                return;
            }

            if (!PaymentConfig.isValidToken(fineId, token)) {
                String invalidHtml = "<!DOCTYPE html><html lang='vi'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width,initial-scale=1.0'><title>Phiên thanh toán không hợp lệ</title></head>" +
                        "<body style='font-family:sans-serif;background:#f1f5f9;padding:30px;text-align:center;'>" +
                        "<div style='max-width:420px;margin:40px auto;background:white;padding:24px;border-radius:16px;box-shadow:0 4px 12px rgba(0,0,0,0.08);'>" +
                        "<div style='font-size:42px;margin-bottom:10px;'>⚠️</div>" +
                        "<h2 style='color:#b91c1c;margin-bottom:8px;'>Mã QR đã hết hạn</h2>" +
                        "<p style='color:#64748b;font-size:14px;'>Token giao dịch không khớp. Vui lòng tạo lại mã QR mới trên ứng dụng.</p>" +
                        "</div></body></html>";
                sendResponse(exchange, 403, "text/html; charset=UTF-8", invalidHtml);
                return;
            }

            String html = generateMobilePaymentHtml(fine, token);
            sendResponse(exchange, 200, "text/html; charset=UTF-8", html);
        }
    }

    /**
     * REST API kiểm tra trạng thái thanh toán của phiếu phạt (/api/fines/status?fineId=...)
     */
    private static class FineStatusApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            Map<String, String> params = parseQueryParams(exchange.getRequestURI().getQuery());
            int fineId = parseIntSafe(params.get("fineId"));
            Fine fine = fineId > 0 ? InMemoryStore.findFineById(fineId) : null;
            if (fine == null) {
                Map<String, Object> err = new HashMap<>();
                err.put("status", "ERROR");
                err.put("message", "Không tìm thấy phiếu phạt #" + fineId);
                sendResponse(exchange, 404, "application/json; charset=UTF-8", mapper.writeValueAsString(err));
                return;
            }

            PaymentConfig.QrPaymentSession session = PaymentConfig.getSession(fineId);
            Map<String, Object> res = new HashMap<>();
            res.put("status", "SUCCESS");
            res.put("fineId", fine.getFineId());
            res.put("paymentStatus", fine.getStatus());
            res.put("amount", fine.getAmount());
            res.put("readerName", fine.getReaderName());
            res.put("reason", fine.getReason());
            res.put("txRef", session != null ? session.txRef : "");
            res.put("paymentMethod", session != null && session.paymentMethod != null ? session.paymentMethod : "");
            res.put("paidAt", session != null && session.paidAt != null ? session.paidAt : "");

            sendResponse(exchange, 200, "application/json; charset=UTF-8", mapper.writeValueAsString(res));
        }
    }

    /**
     * REST API xác nhận thanh toán phiếu phạt từ điện thoại (/api/fines/pay)
     */
    private static class PayFineApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type");

            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 204, "application/json; charset=UTF-8", "");
                return;
            }

            Map<String, String> params = parseQueryParams(exchange.getRequestURI().getQuery());
            int fineId = parseIntSafe(params.get("fineId"));
            String token = params.getOrDefault("token", "");
            String method = params.getOrDefault("method", "QR_MOBILE");

            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                try {
                    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).trim();
                    if (body.startsWith("{")) {
                        Map<?, ?> map = mapper.readValue(body, Map.class);
                        if (map.get("fineId") != null) fineId = parseIntSafe(map.get("fineId").toString());
                        if (map.get("token") != null) token = map.get("token").toString();
                        if (map.get("method") != null) method = map.get("method").toString();
                    }
                } catch (Exception ignored) {}
            }

            Fine fine = fineId > 0 ? InMemoryStore.findFineById(fineId) : null;
            if (fine == null) {
                Map<String, Object> err = new HashMap<>();
                err.put("status", "ERROR");
                err.put("message", "Không tìm thấy phiếu phạt #" + fineId);
                sendResponse(exchange, 404, "application/json; charset=UTF-8", mapper.writeValueAsString(err));
                return;
            }

            if (!PaymentConfig.isValidToken(fineId, token)) {
                Map<String, Object> err = new HashMap<>();
                err.put("status", "ERROR");
                err.put("message", "Token giao dịch không hợp lệ.");
                sendResponse(exchange, 403, "application/json; charset=UTF-8", mapper.writeValueAsString(err));
                return;
            }

            boolean alreadyPaid = "PAID".equalsIgnoreCase(fine.getStatus());
            if (!alreadyPaid) {
                InMemoryStore.payFine(fineId);
                PaymentConfig.markSessionPaid(fineId, method);
                ChatManager.broadcast(new ChatMessage(
                        "SYSTEM",
                        "Hệ thống",
                        "SYSTEM",
                        "💳 [QR Pay] Phiếu phạt #" + fineId + " (" + String.format("%,.0f VNĐ", fine.getAmount()) + ") vừa được thanh toán qua Mã QR!",
                        "SYNC_FINES"
                ));
                System.out.println("[HTTP QR Pay] Phiếu phạt #" + fineId + " đã được thanh toán qua " + method);
            }

            PaymentConfig.QrPaymentSession session = PaymentConfig.getSession(fineId);
            Map<String, Object> res = new HashMap<>();
            res.put("status", "SUCCESS");
            res.put("message", alreadyPaid ? "Phiếu phạt đã được thanh toán trước đó." : "Thanh toán QR thành công!");
            res.put("fineId", fineId);
            res.put("paymentStatus", "PAID");
            res.put("alreadyPaid", alreadyPaid);
            res.put("txRef", session != null ? session.txRef : ("SLPAY-" + fineId));
            res.put("paidAt", session != null && session.paidAt != null ? session.paidAt : LocalDate.now().toString());
            res.put("paymentMethod", session != null && session.paymentMethod != null ? session.paymentMethod : method);

            sendResponse(exchange, 200, "application/json; charset=UTF-8", mapper.writeValueAsString(res));
        }
    }

    private static Map<String, String> parseQueryParams(String query) {
        Map<String, String> map = new HashMap<>();
        if (query == null || query.isEmpty()) return map;
        for (String param : query.split("&")) {
            int idx = param.indexOf('=');
            if (idx > 0) {
                String k = param.substring(0, idx);
                String v = param.substring(idx + 1);
                try {
                    map.put(
                            java.net.URLDecoder.decode(k, StandardCharsets.UTF_8),
                            java.net.URLDecoder.decode(v, StandardCharsets.UTF_8)
                    );
                } catch (Exception ignored) {}
            }
        }
        return map;
    }

    private static int parseIntSafe(String raw) {
        if (raw == null) return 0;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static void sendResponse(HttpExchange exchange, int statusCode, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    /**
     * Sinh mã HTML/CSS/JS cho trang Web Portal Di Động
     */
    private static String generateMobilePortalHtml() {
        return "<!DOCTYPE html>\n" +
                "<html lang=\"vi\">\n" +
                "<head>\n" +
                "  <meta charset=\"UTF-8\">\n" +
                "  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n" +
                "  <title>SmartLib Mobile Portal - Quản Lý Thư Viện</title>\n" +
                "  <style>\n" +
                "    * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; }\n" +
                "    body { background-color: #f1f5f9; color: #1e293b; padding-bottom: 40px; }\n" +
                "    header { background: linear-gradient(135deg, #1e3c72 0%, #2a5298 100%); color: white; padding: 24px 16px; text-align: center; box-shadow: 0 4px 12px rgba(0,0,0,0.1); }\n" +
                "    header h1 { font-size: 22px; margin-bottom: 6px; }\n" +
                "    header p { font-size: 13px; opacity: 0.9; }\n" +
                "    .container { max-width: 800px; margin: 0 auto; padding: 16px; }\n" +
                "    .metrics-grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 12px; margin-bottom: 20px; }\n" +
                "    .metric-card { background: white; border-radius: 12px; padding: 16px; box-shadow: 0 2px 8px rgba(0,0,0,0.05); text-align: center; border-left: 4px solid #3b82f6; }\n" +
                "    .metric-card:nth-child(2) { border-left-color: #10b981; }\n" +
                "    .metric-card:nth-child(3) { border-left-color: #f59e0b; }\n" +
                "    .metric-card:nth-child(4) { border-left-color: #8b5cf6; }\n" +
                "    .metric-val { font-size: 24px; font-weight: bold; color: #0f172a; margin-top: 4px; }\n" +
                "    .metric-lbl { font-size: 12px; color: #64748b; font-weight: 600; text-transform: uppercase; }\n" +
                "    .search-box { position: relative; margin-bottom: 20px; }\n" +
                "    .search-box input { width: 100%; padding: 14px 18px; border-radius: 30px; border: 1px solid #cbd5e1; font-size: 15px; outline: none; box-shadow: 0 2px 6px rgba(0,0,0,0.04); transition: border-color 0.2s; }\n" +
                "    .search-box input:focus { border-color: #2563eb; }\n" +
                "    .section-title { font-size: 16px; font-weight: bold; color: #334155; margin-bottom: 12px; display: flex; justify-content: space-between; align-items: center; }\n" +
                "    .book-list { display: flex; flex-direction: column; gap: 12px; }\n" +
                "    .book-card { background: white; border-radius: 12px; padding: 14px 16px; box-shadow: 0 2px 6px rgba(0,0,0,0.04); display: flex; gap: 14px; align-items: center; }\n" +
                "    .book-icon { width: 44px; height: 44px; border-radius: 8px; background: #e0f2fe; color: #0284c7; display: flex; align-items: center; justify-content: center; font-size: 22px; flex-shrink: 0; }\n" +
                "    .book-info { flex: 1; min-width: 0; }\n" +
                "    .book-title { font-size: 15px; font-weight: 600; color: #0f172a; margin-bottom: 4px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }\n" +
                "    .book-author { font-size: 13px; color: #64748b; margin-bottom: 4px; }\n" +
                "    .book-badge { display: inline-block; padding: 2px 8px; border-radius: 12px; font-size: 11px; font-weight: 600; }\n" +
                "    .badge-avail { background: #dcfce7; color: #166534; }\n" +
                "    .badge-empty { background: #fee2e2; color: #991b1b; }\n" +
                "    .footer-note { text-align: center; font-size: 12px; color: #94a3b8; margin-top: 24px; }\n" +
                "  </style>\n" +
                "</head>\n" +
                "<body>\n" +
                "  <header>\n" +
                "    <h1>📚 SMARTLIB MOBILE PORTAL</h1>\n" +
                "    <p>Hệ thống Thư viện Client-Server • Cổng Tra Cứu Di Động</p>\n" +
                "  </header>\n" +
                "  <div class=\"container\">\n" +
                "    <div class=\"metrics-grid\">\n" +
                "      <div class=\"metric-card\"><div class=\"metric-lbl\">Tổng Bản Sách</div><div class=\"metric-val\" id=\"mTotalBooks\">--</div></div>\n" +
                "      <div class=\"metric-card\"><div class=\"metric-lbl\">Sách Khả Dụng</div><div class=\"metric-val\" id=\"mAvailBooks\">--</div></div>\n" +
                "      <div class=\"metric-card\"><div class=\"metric-lbl\">Độc Giả Đăng Ký</div><div class=\"metric-val\" id=\"mReaders\">--</div></div>\n" +
                "      <div class=\"metric-card\"><div class=\"metric-lbl\">Socket Đang Online</div><div class=\"metric-val\" id=\"mSockets\">--</div></div>\n" +
                "    </div>\n" +
                "    <div class=\"ai-box\" style=\"background: white; border-radius: 12px; padding: 14px 16px; margin-bottom: 16px; box-shadow: 0 2px 8px rgba(0,0,0,0.05); border-left: 4px solid #6366f1;\">\n" +
                "      <div style=\"font-size: 15px; font-weight: bold; color: #312e81; margin-bottom: 4px;\">🤖 Trợ Lý AI Hỏi Sách Thông Minh</div>\n" +
                "      <div style=\"font-size: 12px; color: #64748b; margin-bottom: 10px;\">Hỏi AI về tình trạng sách còn/hết, tác giả, top sách mượn hoặc quy chế thư viện:</div>\n" +
                "      <div style=\"display: flex; gap: 8px;\">\n" +
                "        <input type=\"text\" id=\"txtAiWeb\" placeholder=\"VD: Thư viện còn sách Clean Code không?...\" onkeydown=\"if(event.key==='Enter') askAiWeb()\" style=\"flex: 1; padding: 10px 14px; border: 1px solid #cbd5e1; border-radius: 8px; font-size: 13px; outline: none;\">\n" +
                "        <button onclick=\"askAiWeb()\" style=\"background: #4f46e5; color: white; border: none; border-radius: 8px; padding: 10px 14px; font-weight: bold; cursor: pointer; font-size: 13px;\">Hỏi AI 🚀</button>\n" +
                "      </div>\n" +
                "      <div id=\"aiWebResult\" style=\"margin-top: 10px; font-size: 13px; color: #1e293b; background: #f8fafc; border-radius: 8px; padding: 10px 14px; display: none; white-space: pre-line; border: 1px solid #e2e8f0; line-height: 1.5;\"></div>\n" +
                "    </div>\n" +
                "    <div style=\"background: white; border-radius: 12px; padding: 14px 16px; margin-bottom: 16px; box-shadow: 0 2px 8px rgba(0,0,0,0.05); border-left: 4px solid #10b981;\">\n" +
                "      <div style=\"font-size: 15px; font-weight: bold; color: #065f46; margin-bottom: 4px;\">💳 Cổng Thanh Toán Tiền Phạt QR Pay</div>\n" +
                "      <div style=\"font-size: 12px; color: #64748b; margin-bottom: 10px;\">Nhập Mã phiếu phạt (ví dụ: 6) để mở hóa đơn &amp; thanh toán chuyển khoản VietQR ngay:</div>\n" +
                "      <div style=\"display: flex; gap: 8px;\">\n" +
                "        <input type=\"number\" id=\"txtFineIdPay\" placeholder=\"Nhập mã phiếu phạt (VD: 1, 2, 6)...\" onkeydown=\"if(event.key==='Enter') goPayFine()\" style=\"flex: 1; padding: 10px 14px; border: 1px solid #cbd5e1; border-radius: 8px; font-size: 13px; outline: none;\">\n" +
                "        <button onclick=\"goPayFine()\" style=\"background: #10b981; color: white; border: none; border-radius: 8px; padding: 10px 14px; font-weight: bold; cursor: pointer; font-size: 13px;\">Mở QR Pay 💳</button>\n" +
                "      </div>\n" +
                "    </div>\n" +
                "    <div class=\"search-box\">\n" +
                "      <input type=\"text\" id=\"txtSearch\" placeholder=\"🔍 Nhập tên sách, tác giả hoặc thể loại...\" oninput=\"filterBooks()\">\n" +
                "    </div>\n" +
                "    <div class=\"section-title\"><span>📖 Danh Mục Sách Thư Viện</span><span id=\"lblBookCount\" style=\"font-size: 13px; font-weight: normal; color: #64748b;\">0 cuốn</span></div>\n" +
                "    <div class=\"book-list\" id=\"bookList\"></div>\n" +
                "    <div class=\"footer-note\">Trang Web được cấp phát trực tiếp từ máy chủ Java Socket &amp; Embedded HTTP Server (Cổng 8080).</div>\n" +
                "  </div>\n" +
                "  <script>\n" +
                "    let allBooks = [];\n" +
                "    let bookAssetsMap = {};\n" +
                "    async function loadStats() {\n" +
                "      try {\n" +
                "        const res = await fetch('/api/stats');\n" +
                "        const data = await res.json();\n" +
                "        document.getElementById('mTotalBooks').innerText = data.totalBooks || 0;\n" +
                "        document.getElementById('mAvailBooks').innerText = data.availableBooks || 0;\n" +
                "        document.getElementById('mReaders').innerText = data.totalReaders || 0;\n" +
                "        document.getElementById('mSockets').innerText = data.activeSockets || 0;\n" +
                "      } catch(e){ console.error(e); }\n" +
                "    }\n" +
                "    async function loadBooks() {\n" +
                "      try {\n" +
                "        const [res, assetRes] = await Promise.all([fetch('/api/books'), fetch('/api/books/assets')]);\n" +
                "        allBooks = await res.json();\n" +
                "        if (assetRes.ok) { bookAssetsMap = await assetRes.json(); }\n" +
                "        renderBooks(allBooks);\n" +
                "      } catch(e){ console.error(e); }\n" +
                "    }\n" +
                "    function renderBooks(list) {\n" +
                "      const el = document.getElementById('bookList');\n" +
                "      document.getElementById('lblBookCount').innerText = list.length + ' đầu sách';\n" +
                "      if(list.length === 0) {\n" +
                "        el.innerHTML = '<div style=\"text-align:center; padding: 30px; color: #94a3b8;\">Không tìm thấy sách nào phù hợp.</div>';\n" +
                "        return;\n" +
                "      }\n" +
                "      el.innerHTML = list.map(b => {\n" +
                "        const avail = b.availableQuantity > 0;\n" +
                "        const badge = avail ? `<span class=\"book-badge badge-avail\">Còn ${b.availableQuantity}/${b.quantity} bản</span>` : '<span class=\"book-badge badge-empty\">Đã hết</span>';\n" +
                "        const meta = bookAssetsMap[b.bookId] || bookAssetsMap[String(b.bookId)];\n" +
                "        const iconHtml = (meta && meta.hasCover)\n" +
                "          ? `<img src=\"/api/books/cover?bookId=${b.bookId}\" style=\"width:44px;height:58px;object-fit:cover;border-radius:6px;flex-shrink:0;border:1px solid #cbd5e1;\" alt=\"cover\">`\n" +
                "          : `<div class=\"book-icon\">📖</div>`;\n" +
                "        const ebookBtn = (meta && meta.hasEbook)\n" +
                "          ? `<a href=\"/api/books/ebook?bookId=${b.bookId}\" target=\"_blank\" style=\"display:inline-block;margin-left:6px;padding:2px 9px;border-radius:12px;font-size:11px;font-weight:600;background:#e0e7ff;color:#4338ca;text-decoration:none;\">📥 Đọc E-Book PDF</a>`\n" +
                "          : '';\n" +
                "        return `<div class=\"book-card\">\n" +
                "          ${iconHtml}\n" +
                "          <div class=\"book-info\">\n" +
                "            <div class=\"book-title\" title=\"${b.title}\">${b.title}</div>\n" +
                "            <div class=\"book-author\">Tác giả: ${b.author || 'N/A'} • ${b.categoryName || 'Chung'}</div>\n" +
                "            <div>${badge}${ebookBtn}</div>\n" +
                "          </div>\n" +
                "        </div>`;\n" +
                "      }).join('');\n" +
                "    }\n" +
                "    function filterBooks() {\n" +
                "      const q = document.getElementById('txtSearch').value.toLowerCase().trim();\n" +
                "      if(!q) { renderBooks(allBooks); return; }\n" +
                "      const filtered = allBooks.filter(b => \n" +
                "        (b.title && b.title.toLowerCase().includes(q)) ||\n" +
                "        (b.author && b.author.toLowerCase().includes(q)) ||\n" +
                "        (b.categoryName && b.categoryName.toLowerCase().includes(q))\n" +
                "      );\n" +
                "      renderBooks(filtered);\n" +
                "    }\n" +
                "    async function askAiWeb() {\n" +
                "      const inp = document.getElementById('txtAiWeb');\n" +
                "      const q = inp.value.trim();\n" +
                "      if(!q) return;\n" +
                "      const resEl = document.getElementById('aiWebResult');\n" +
                "      resEl.style.display = 'block';\n" +
                "      resEl.innerText = '🤖 AI đang tra cứu cơ sở dữ liệu qua REST API...';\n" +
                "      try {\n" +
                "        const res = await fetch('/api/ai-chat?query=' + encodeURIComponent(q));\n" +
                "        const data = await res.json();\n" +
                "        resEl.innerText = data.answer || 'Không nhận được câu trả lời từ AI.';\n" +
                "      } catch(e) {\n" +
                "        resEl.innerText = 'Lỗi kết nối tới AI API: ' + e;\n" +
                "      }\n" +
                "    }\n" +
                "    function goPayFine() {\n" +
                "      const id = document.getElementById('txtFineIdPay').value.trim();\n" +
                "      if(!id || parseInt(id) <= 0) { alert('Vui lòng nhập mã phiếu phạt hợp lệ!'); return; }\n" +
                "      window.location.href = '/pay?fineId=' + encodeURIComponent(id);\n" +
                "    }\n" +
                "    loadStats();\n" +
                "    loadBooks();\n" +
                "    setInterval(loadStats, 5000);\n" +
                "  </script>\n" +
                "</body>\n" +
                "</html>";
    }

    /**
     * Sinh giao diện Web Thanh toán QR Code Di Động (/pay?fineId=...)
     */
    private static String generateMobilePaymentHtml(Fine fine, String token) {
        String readerName = fine.getReaderName();
        if ((readerName == null || readerName.trim().isEmpty()) && fine.getBorrowingId() > 0) {
            Borrowing b = InMemoryStore.findBorrowingById(fine.getBorrowingId());
            if (b != null && b.getReaderName() != null) readerName = b.getReaderName();
        }
        if (readerName == null || readerName.trim().isEmpty()) readerName = "Độc giả thư viện";

        String reason = fine.getReason() != null ? fine.getReason() : ("Phí phạt phiếu mượn #" + fine.getBorrowingId());
        long amountVnd = Math.round(fine.getAmount());
        String formattedAmount = String.format("%,d VNĐ", amountVnd);
        boolean isPaid = "PAID".equalsIgnoreCase(fine.getStatus());

        String transferContent = "SMARTLIB PHAT " + fine.getFineId();
        String vietQrPayload = VietQRUtils.buildVietQRPayload(
                PaymentConfig.getBankBin(),
                PaymentConfig.getAccountNo(),
                amountVnd,
                transferContent
        );
        String vietQrSvg = VietQRUtils.generateQrSvg(vietQrPayload, 190);
        PaymentConfig.QrPaymentSession session = PaymentConfig.getSession(fine.getFineId());
        String txRef = session != null ? session.txRef : ("SLPAY-" + fine.getFineId());
        String paidAt = session != null && session.paidAt != null ? session.paidAt : LocalDate.now().toString();

        return "<!DOCTYPE html>\n" +
                "<html lang=\"vi\">\n" +
                "<head>\n" +
                "  <meta charset=\"UTF-8\">\n" +
                "  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n" +
                "  <title>SmartLib QR Pay - Thanh toán Phiếu phạt #" + fine.getFineId() + "</title>\n" +
                "  <style>\n" +
                "    * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; }\n" +
                "    body { background: linear-gradient(160deg, #eff6ff 0%, #f1f5f9 100%); color: #0f172a; min-height: 100vh; padding: 16px; }\n" +
                "    .card { max-width: 440px; margin: 12px auto; background: white; border-radius: 20px; overflow: hidden; box-shadow: 0 12px 30px rgba(15,23,42,0.1); }\n" +
                "    .top { background: linear-gradient(135deg, #1d4ed8 0%, #4338ca 100%); color: white; padding: 22px 20px; text-align: center; }\n" +
                "    .top.paid { background: linear-gradient(135deg, #059669 0%, #10b981 100%); }\n" +
                "    .top h1 { font-size: 19px; margin-bottom: 4px; }\n" +
                "    .top p { font-size: 12px; opacity: 0.9; }\n" +
                "    .body { padding: 20px; }\n" +
                "    .amount-box { background: #f8fafc; border: 1px dashed #cbd5e1; border-radius: 14px; padding: 16px; text-align: center; margin-bottom: 16px; }\n" +
                "    .amount-lbl { font-size: 12px; color: #64748b; text-transform: uppercase; font-weight: 600; }\n" +
                "    .amount-val { font-size: 30px; font-weight: 800; color: #dc2626; margin: 4px 0; }\n" +
                "    .amount-val.paid { color: #059669; }\n" +
                "    .status-pill { display: inline-block; padding: 4px 12px; border-radius: 20px; font-size: 12px; font-weight: 700; }\n" +
                "    .pill-unpaid { background: #fef3c7; color: #b45309; }\n" +
                "    .pill-paid { background: #dcfce7; color: #166534; }\n" +
                "    .info-row { display: flex; justify-content: space-between; gap: 12px; padding: 9px 0; border-bottom: 1px solid #f1f5f9; font-size: 13px; }\n" +
                "    .info-k { color: #64748b; flex-shrink: 0; }\n" +
                "    .info-v { font-weight: 600; color: #0f172a; text-align: right; word-break: break-word; }\n" +
                "    .qr-section { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 14px; padding: 14px; margin: 16px 0; text-align: center; }\n" +
                "    .qr-title { font-size: 13px; font-weight: 700; color: #1e293b; margin-bottom: 8px; }\n" +
                "    .qr-wrap { display: inline-block; background: white; padding: 8px; border-radius: 12px; border: 1px solid #e2e8f0; }\n" +
                "    .bank-box { text-align: left; margin-top: 10px; font-size: 12px; color: #334155; background: white; padding: 10px 12px; border-radius: 10px; border: 1px solid #e2e8f0; }\n" +
                "    .btn-pay { width: 100%; padding: 15px; border: none; border-radius: 12px; background: linear-gradient(135deg, #059669 0%, #10b981 100%); color: white; font-size: 16px; font-weight: 700; cursor: pointer; box-shadow: 0 6px 16px rgba(16,185,129,0.3); margin-top: 6px; }\n" +
                "    .btn-pay:disabled { background: #94a3b8; cursor: not-allowed; box-shadow: none; }\n" +
                "    .receipt { text-align: center; padding: 14px 8px; }\n" +
                "    .back-link { display: block; text-align: center; margin-top: 14px; color: #475569; font-size: 13px; text-decoration: none; font-weight: 600; }\n" +
                "  </style>\n" +
                "</head>\n" +
                "<body>\n" +
                "  <div class=\"card\">\n" +
                "    <div class=\"top " + (isPaid ? "paid" : "") + "\" id=\"payHeader\">\n" +
                "      <h1>💳 SMARTLIB QR PAY</h1>\n" +
                "      <p>Cổng Thanh Toán Trực Tuyến • HTTP &amp; TCP Socket Sync</p>\n" +
                "    </div>\n" +
                "    <div class=\"body\">\n" +
                "      <div class=\"amount-box\">\n" +
                "        <div class=\"amount-lbl\">Số tiền cần thanh toán</div>\n" +
                "        <div class=\"amount-val " + (isPaid ? "paid" : "") + "\" id=\"lblAmount\">" + escapeHtml(formattedAmount) + "</div>\n" +
                "        <span class=\"status-pill " + (isPaid ? "pill-paid" : "pill-unpaid") + "\" id=\"lblStatusPill\">" + (isPaid ? "✅ ĐÃ THANH TOÁN" : "⏳ CHỜ THANH TOÁN") + "</span>\n" +
                "      </div>\n" +
                "      <div class=\"info-row\"><span class=\"info-k\">Mã phiếu phạt</span><span class=\"info-v\">#" + fine.getFineId() + " (Phiếu mượn #" + fine.getBorrowingId() + ")</span></div>\n" +
                "      <div class=\"info-row\"><span class=\"info-k\">Độc giả</span><span class=\"info-v\">" + escapeHtml(readerName) + "</span></div>\n" +
                "      <div class=\"info-row\"><span class=\"info-k\">Lý do</span><span class=\"info-v\">" + escapeHtml(reason) + "</span></div>\n" +
                "      <div class=\"info-row\"><span class=\"info-k\">Mã giao dịch</span><span class=\"info-v\" id=\"lblTxRef\">" + escapeHtml(txRef) + "</span></div>\n" +
                "      <div id=\"unpaidSection\" style=\"display:" + (isPaid ? "none" : "block") + ";\">\n" +
                "        <div class=\"qr-section\">\n" +
                "          <div class=\"qr-title\">🏦 Chuyển khoản nhanh VietQR (NAPAS 24/7)</div>\n" +
                "          <div class=\"qr-wrap\">" + vietQrSvg + "</div>\n" +
                "          <div class=\"bank-box\">\n" +
                "            <div><b>Ngân hàng:</b> " + escapeHtml(PaymentConfig.getBankName()) + "</div>\n" +
                "            <div><b>Số tài khoản:</b> " + escapeHtml(PaymentConfig.getAccountNo()) + "</div>\n" +
                "            <div><b>Chủ tài khoản:</b> " + escapeHtml(PaymentConfig.getAccountName()) + "</div>\n" +
                "            <div><b>Nội dung CK:</b> " + escapeHtml(transferContent) + "</div>\n" +
                "          </div>\n" +
                "        </div>\n" +
                "        <button class=\"btn-pay\" id=\"btnConfirmPay\" onclick=\"confirmPayment()\">✅ XÁC NHẬN THANH TOÁN NGAY</button>\n" +
                "      </div>\n" +
                "      <div id=\"paidSection\" class=\"receipt\" style=\"display:" + (isPaid ? "block" : "none") + ";\">\n" +
                "        <div style=\"font-size:48px; margin-bottom:8px;\">🎉</div>\n" +
                "        <h3 style=\"color:#059669; margin-bottom:6px;\">Thanh toán hoàn tất!</h3>\n" +
                "        <p style=\"font-size:13px; color:#475569; line-height:1.5;\">Hệ thống đã ghi nhận thanh toán và đồng bộ trạng thái <b>PAID</b> về máy chủ thư viện theo thời gian thực.</p>\n" +
                "        <div style=\"margin-top:10px; font-size:12px; color:#64748b;\">Thời gian: <span id=\"lblPaidAt\">" + escapeHtml(paidAt) + "</span></div>\n" +
                "      </div>\n" +
                "      <a href=\"/\" class=\"back-link\">← Quay lại SmartLib Mobile Portal</a>\n" +
                "    </div>\n" +
                "  </div>\n" +
                "  <script>\n" +
                "    async function confirmPayment() {\n" +
                "      const btn = document.getElementById('btnConfirmPay');\n" +
                "      btn.disabled = true;\n" +
                "      btn.innerText = '⏳ Đang xử lý giao dịch...';\n" +
                "      try {\n" +
                "        const res = await fetch('/api/fines/pay', {\n" +
                "          method: 'POST',\n" +
                "          headers: { 'Content-Type': 'application/json' },\n" +
                "          body: JSON.stringify({ fineId: " + fine.getFineId() + ", token: '" + escapeHtml(token) + "', method: 'QR_MOBILE' })\n" +
                "        });\n" +
                "        const data = await res.json();\n" +
                "        if (data.status === 'SUCCESS') {\n" +
                "          document.getElementById('payHeader').className = 'top paid';\n" +
                "          document.getElementById('lblAmount').className = 'amount-val paid';\n" +
                "          const pill = document.getElementById('lblStatusPill');\n" +
                "          pill.className = 'status-pill pill-paid';\n" +
                "          pill.innerText = '✅ ĐÃ THANH TOÁN';\n" +
                "          document.getElementById('unpaidSection').style.display = 'none';\n" +
                "          document.getElementById('paidSection').style.display = 'block';\n" +
                "          if (data.txRef) document.getElementById('lblTxRef').innerText = data.txRef;\n" +
                "          if (data.paidAt) document.getElementById('lblPaidAt').innerText = data.paidAt;\n" +
                "        } else {\n" +
                "          alert('Lỗi: ' + (data.message || 'Không thể thanh toán'));\n" +
                "          btn.disabled = false;\n" +
                "          btn.innerText = '✅ XÁC NHẬN THANH TOÁN NGAY';\n" +
                "        }\n" +
                "      } catch (e) {\n" +
                "        alert('Lỗi kết nối tới máy chủ: ' + e);\n" +
                "        btn.disabled = false;\n" +
                "        btn.innerText = '✅ XÁC NHẬN THANH TOÁN NGAY';\n" +
                "      }\n" +
                "    }\n" +
                "  </script>\n" +
                "</body>\n" +
                "</html>";
    }
}

