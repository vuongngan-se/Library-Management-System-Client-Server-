package com.library.server.net;

import com.library.common.model.Fine;
import com.library.server.dao.InMemoryStore;
import com.library.server.service.PaymentConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

public class EmbeddedHttpServerTest {

    private EmbeddedHttpServer httpServer;
    private HttpClient httpClient;

    @BeforeEach
    void setUp() {
        httpServer = new EmbeddedHttpServer(0);
        httpServer.start();
        httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    private String baseUrl() {
        return "http://localhost:" + httpServer.getPort();
    }

    @AfterEach
    void tearDown() {
        if (httpServer != null) {
            httpServer.stop();
        }
    }

    @Test
    void testRootWebPortalEndpoint() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/"))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("SMARTLIB MOBILE PORTAL"), "Trang Web phải chứa tiêu đề SMARTLIB");
        assertTrue(response.headers().firstValue("Content-Type").orElse("").contains("text/html") || response.body().contains("<html"), "Content-type hoặc body phải là HTML");
    }

    @Test
    void testApiStatsEndpoint() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/api/stats"))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("totalBooks"), "API Stats phải chứa trường totalBooks");
        assertTrue(response.body().contains("availableBooks"), "API Stats phải chứa trường availableBooks");
    }

    @Test
    void testApiBooksEndpoint() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/api/books?search=Java"))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("Java"), "API Books phải lọc ra sách chứa từ khóa Java");
    }

    @Test
    void testApiAiChatEndpoint() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/api/ai-chat?query=Clean%20Code"))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("SUCCESS"), "API AI Chat phải trả về SUCCESS");
        assertTrue(response.body().contains("Clean Code"), "API AI Chat phải nhắc tới sách Clean Code");
    }

    @Test
    void testMobileQrPayCheckoutAndApiEndpoints() throws Exception {
        // 1. Tạo phiếu phạt thử nghiệm độc lập
        Fine testFine = new Fine(0, 501, 45000.0, "UNPAID", "Test thanh toán QR HTTP", null);
        assertTrue(InMemoryStore.saveFine(testFine));
        int fineId = testFine.getFineId();
        PaymentConfig.QrPaymentSession session = PaymentConfig.createOrGetSession(fineId, true);

        // 2. Truy cập trang HTML checkout /pay với token hợp lệ
        HttpRequest payPageReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/pay?fineId=" + fineId + "&token=" + session.token))
                .GET()
                .build();
        HttpResponse<String> payPageResp = httpClient.send(payPageReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, payPageResp.statusCode());
        assertTrue(payPageResp.body().contains("SMARTLIB QR PAY"), "Trang thanh toán phải chứa tiêu đề SMARTLIB QR PAY");
        assertTrue(payPageResp.body().contains("<svg"), "Trang thanh toán phải nhúng mã QR SVG");

        // 3. Truy cập /pay với token sai -> Phải từ chối 403
        HttpRequest badTokenReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/pay?fineId=" + fineId + "&token=WRONG_TOKEN"))
                .GET()
                .build();
        HttpResponse<String> badTokenResp = httpClient.send(badTokenReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(403, badTokenResp.statusCode());

        // 4. Kiểm tra /api/fines/status ban đầu là UNPAID
        HttpRequest statusReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/api/fines/status?fineId=" + fineId))
                .GET()
                .build();
        HttpResponse<String> statusResp = httpClient.send(statusReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, statusResp.statusCode());
        assertTrue(statusResp.body().contains("UNPAID"));

        // 5. Gửi POST /api/fines/pay để xác nhận thanh toán từ điện thoại
        String jsonBody = "{\"fineId\":" + fineId + ",\"token\":\"" + session.token + "\",\"method\":\"QR_MOBILE\"}";
        HttpRequest payApiReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/api/fines/pay"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        HttpResponse<String> payApiResp = httpClient.send(payApiReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, payApiResp.statusCode());
        assertTrue(payApiResp.body().contains("\"paymentStatus\":\"PAID\""));

        // 6. Xác nhận trạng thái trong Store đã chuyển PAID
        Fine updated = InMemoryStore.findFineById(fineId);
        assertNotNull(updated);
        assertEquals("PAID", updated.getStatus());
    }

    @Test
    void testBookCoverAndEbookHttpEndpoints() throws Exception {
        // 1. Kiểm tra API danh sách tài nguyên sách
        HttpRequest assetsReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/api/books/assets"))
                .GET()
                .build();
        HttpResponse<String> assetsResp = httpClient.send(assetsReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, assetsResp.statusCode());
        assertTrue(assetsResp.body().contains("101") && assetsResp.body().contains("hasEbook"));

        // 2. Kiểm tra tải ảnh bìa mẫu qua HTTP
        HttpRequest coverReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/api/books/cover?bookId=101"))
                .GET()
                .build();
        HttpResponse<byte[]> coverResp = httpClient.send(coverReq, HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, coverResp.statusCode());
        assertTrue(coverResp.headers().firstValue("Content-Type").orElse("").contains("image/png"));
        assertTrue(coverResp.body().length > 100);

        // 3. Kiểm tra tải E-Book PDF mẫu qua HTTP
        HttpRequest ebookReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/api/books/ebook?bookId=101"))
                .GET()
                .build();
        HttpResponse<byte[]> ebookResp = httpClient.send(ebookReq, HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, ebookResp.statusCode());
        assertTrue(ebookResp.headers().firstValue("Content-Type").orElse("").contains("application/pdf"));
        String pdfHeader = new String(ebookResp.body(), 0, Math.min(8, ebookResp.body().length));
        assertTrue(pdfHeader.startsWith("%PDF-1.4"));
    }
}

