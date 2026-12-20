package com.library.common.protocol;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

public class VietQRUtilsTest {

    @Test
    @DisplayName("Test Generate Dynamic VietQR EMVCo Payload with Valid CRC-16")
    public void testBuildDynamicVietQRPayload() {
        String payload = VietQRUtils.buildVietQRPayload("970422", "0388889999", 50000L, "SMARTLIB PHAT #6");
        assertNotNull(payload);
        assertTrue(payload.startsWith("000201010212"), "Dynamic QR phải bắt đầu bằng 000201010212");
        assertTrue(payload.contains("A000000727"), "Phải chứa NAPAS GUID A000000727");
        assertTrue(payload.contains("970422"), "Phải chứa mã BIN ngân hàng");
        assertTrue(payload.contains("0388889999"), "Phải chứa số tài khoản");
        assertTrue(payload.contains("QRIBFTTA"), "Phải chứa mã dịch vụ QRIBFTTA");
        assertTrue(payload.contains("5303704"), "Phải chứa mã tiền tệ VND 704");
        assertTrue(payload.contains("540550000"), "Phải chứa số tiền 50000");
        assertTrue(payload.contains("5802VN"), "Phải chứa mã quốc gia VN");
        assertTrue(payload.contains("SMARTLIB PHAT 6"), "Phải chứa nội dung chuyển khoản chuẩn ASCII");

        // Verify CRC-16 checksum at end (last 4 hex chars after '6304')
        int crcTagIdx = payload.length() - 8;
        assertEquals("6304", payload.substring(crcTagIdx, crcTagIdx + 4));
        String bodyForCrc = payload.substring(0, payload.length() - 4);
        String actualCrc = payload.substring(payload.length() - 4);
        String expectedCrc = VietQRUtils.calculateCrc16Ccitt(bodyForCrc.getBytes(StandardCharsets.US_ASCII));
        assertEquals(expectedCrc, actualCrc, "CRC-16/CCITT-FALSE checksum phải khớp hoàn toàn");
    }

    @Test
    @DisplayName("Test Generate Static VietQR Payload When Amount Is Zero")
    public void testBuildStaticVietQRPayload() {
        String payload = VietQRUtils.buildVietQRPayload("970436", "1234567890", 0L, "UNG HO");
        assertTrue(payload.startsWith("000201010211"), "Static QR phải dùng initiation method 11");
        java.util.Map<String, String> tags = parseTopLevelTlv(payload);
        assertFalse(tags.containsKey("54"), "Static QR không chứa top-level tag 54 khi số tiền <= 0");
        assertEquals("704", tags.get("53"));
        assertEquals("VN", tags.get("58"));
        assertTrue(tags.containsKey("63"));
    }

    private java.util.Map<String, String> parseTopLevelTlv(String payload) {
        java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
        int idx = 0;
        while (idx + 4 <= payload.length()) {
            String tag = payload.substring(idx, idx + 2);
            int len = Integer.parseInt(payload.substring(idx + 2, idx + 4));
            String val = payload.substring(idx + 4, idx + 4 + len);
            map.put(tag, val);
            idx += 4 + len;
        }
        return map;
    }

    @Test
    @DisplayName("Test Sanitize Vietnamese Diacritics For Bank Transfer Note")
    public void testSanitizeAscii() {
        String clean = VietQRUtils.sanitizeAscii("Đóng tiền phạt - Nguyễn Văn Ánh (#6)!", 50);
        assertEquals("Dong tien phat - Nguyen Van Anh 6", clean);
    }

    @Test
    @DisplayName("Test Generate QR SVG Matrix")
    public void testGenerateQrSvg() {
        String svg = VietQRUtils.generateQrSvg("http://192.168.1.10:8080/pay?fineId=6", 200);
        assertNotNull(svg);
        assertTrue(svg.startsWith("<svg"), "Phải trả về thẻ SVG hợp lệ");
        assertTrue(svg.contains("<path d=\"M"), "Phải chứa path ma trận QR");
        assertTrue(svg.endsWith("</svg>"));
    }
}
