package com.library.common.protocol;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Tiện ích sinh chuỗi mã thanh toán VietQR chuẩn EMVCo / NAPAS 247 (CRC-16/CCITT-FALSE)
 * và render QR Code SVG nhúng cho Mobile Web Checkout.
 */
public class VietQRUtils {

    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Map<String, String> SUPPORTED_BANKS;

    static {
        Map<String, String> banks = new LinkedHashMap<>();
        banks.put("970422", "MB Bank (Quân đội)");
        banks.put("970436", "Vietcombank (VCB)");
        banks.put("970415", "VietinBank (CTG)");
        banks.put("970418", "BIDV");
        banks.put("970407", "Techcombank (TCB)");
        banks.put("970416", "ACB");
        banks.put("970432", "VPBank");
        banks.put("970423", "TPBank");
        banks.put("970403", "Sacombank");
        banks.put("970405", "Agribank");
        banks.put("970448", "OCB");
        banks.put("970437", "HDBank");
        SUPPORTED_BANKS = Collections.unmodifiableMap(banks);
    }

    public static Map<String, String> getSupportedBanks() {
        return SUPPORTED_BANKS;
    }

    public static String getBankNameByBin(String bankBin) {
        if (bankBin == null) return "Ngân hàng";
        return SUPPORTED_BANKS.getOrDefault(bankBin.trim(), "Ngân hàng (" + bankBin.trim() + ")");
    }

    /**
     * Sinh chuỗi VietQR chuẩn EMVCo NAPAS 247 (QRIBFTTA) kèm CRC-16 checksum.
     */
    public static String buildVietQRPayload(String bankBin, String accountNumber, long amountVnd, String transferNote) {
        String bin = sanitizeAscii(bankBin, 16);
        String acc = sanitizeAscii(accountNumber, 32);
        if (bin.isEmpty() || acc.isEmpty()) {
            return "";
        }

        String beneficiaryInfo = tlv("00", bin) + tlv("01", acc);
        String merchantAccountInfo = tlv("00", "A000000727")
                + tlv("01", beneficiaryInfo)
                + tlv("02", "QRIBFTTA");

        StringBuilder payload = new StringBuilder();
        payload.append(tlv("00", "01")); // Payload Format Indicator
        payload.append(tlv("01", amountVnd > 0 ? "12" : "11")); // 12 = Dynamic QR, 11 = Static QR
        payload.append(tlv("38", merchantAccountInfo));
        payload.append(tlv("53", "704")); // Currency VND
        if (amountVnd > 0) {
            payload.append(tlv("54", String.valueOf(amountVnd)));
        }
        payload.append(tlv("58", "VN"));

        String cleanNote = sanitizeAscii(transferNote, 50);
        if (!cleanNote.isEmpty()) {
            payload.append(tlv("62", tlv("08", cleanNote)));
        }

        payload.append("6304");
        String crc = calculateCrc16Ccitt(payload.toString().getBytes(StandardCharsets.US_ASCII));
        payload.append(crc);
        return payload.toString();
    }

    /**
     * Tính CRC-16/CCITT-FALSE (poly 0x1021, init 0xFFFF) theo chuẩn EMVCo.
     */
    public static String calculateCrc16Ccitt(byte[] bytes) {
        int crc = 0xFFFF;
        for (byte b : bytes) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x8000) != 0) {
                    crc = (crc << 1) ^ 0x1021;
                } else {
                    crc <<= 1;
                }
                crc &= 0xFFFF;
            }
        }
        return String.format("%04X", crc);
    }

    /**
     * Loại bỏ dấu tiếng Việt và ký tự đặc biệt để tương thích hoàn toàn chuẩn chuyển khoản NAPAS 247.
     */
    public static String sanitizeAscii(String input, int maxLen) {
        if (input == null) return "";
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD);
        String noAccents = DIACRITICS.matcher(normalized).replaceAll("")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .replaceAll("[^a-zA-Z0-9 _.-]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (maxLen > 0 && noAccents.length() > maxLen) {
            return noAccents.substring(0, maxLen).trim();
        }
        return noAccents;
    }

    /**
     * Sinh ảnh QR dạng SVG tối ưu dung lượng để nhúng trực tiếp vào trang Web Di Động.
     */
    public static String generateQrSvg(String content, int size) {
        if (content == null || content.trim().isEmpty()) {
            return "";
        }
        try {
            QRCodeWriter writer = new QRCodeWriter();
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.MARGIN, 1);

            BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, 0, 0, hints);
            int w = matrix.getWidth();
            int h = matrix.getHeight();

            StringBuilder path = new StringBuilder();
            for (int y = 0; y < h; y++) {
                int x = 0;
                while (x < w) {
                    if (matrix.get(x, y)) {
                        int run = 1;
                        while (x + run < w && matrix.get(x + run, y)) {
                            run++;
                        }
                        path.append("M").append(x).append(",").append(y)
                            .append("h").append(run).append("v1h-").append(run).append("z");
                        x += run;
                    } else {
                        x++;
                    }
                }
            }

            return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + size + "\" height=\"" + size +
                    "\" viewBox=\"0 0 " + w + " " + h + "\" shape-rendering=\"crispEdges\">" +
                    "<rect width=\"100%\" height=\"100%\" fill=\"#ffffff\"/>" +
                    "<path d=\"" + path + "\" fill=\"#0f172a\"/>" +
                    "</svg>";
        } catch (Exception e) {
            return "";
        }
    }

    private static String tlv(String tag, String value) {
        return tag + String.format("%02d", value.length()) + value;
    }
}
