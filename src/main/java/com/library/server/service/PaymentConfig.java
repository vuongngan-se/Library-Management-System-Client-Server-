package com.library.server.service;

import com.library.common.protocol.VietQRUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cấu hình tài khoản nhận thanh toán QR (VietQR) và quản lý phiên thanh toán QR thời gian thực.
 */
public class PaymentConfig {

    private static final String CONFIG_FILE = "payment.properties";
    private static volatile boolean persistenceEnabled = true;

    private static volatile String bankBin = "970436"; // Vietcombank (VCB) mặc định
    private static volatile String bankName = "Vietcombank (VCB)";
    private static volatile String accountNo = "1037124080";
    private static volatile String accountName = "VUONG LE BAO NGAN";

    static {
        loadFromFile();
    }

    static void setPersistenceEnabledForTest(boolean enabled) {
        persistenceEnabled = enabled;
    }

    private static synchronized void loadFromFile() {
        File file = new File(CONFIG_FILE);
        if (!file.exists() || !file.isFile()) return;
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            Properties props = new Properties();
            props.load(reader);
            String bin = props.getProperty("bankBin", "").trim();
            String acc = props.getProperty("accountNo", "").trim();
            String name = props.getProperty("accountName", "").trim();
            if (!bin.isEmpty()) {
                bankBin = bin;
                bankName = VietQRUtils.getBankNameByBin(bin);
            }
            if (!acc.isEmpty()) {
                accountNo = acc;
            }
            if (!name.isEmpty()) {
                accountName = VietQRUtils.sanitizeAscii(name, 60).toUpperCase();
            }
        } catch (Exception e) {
            System.err.println("[PaymentConfig] Không thể đọc " + CONFIG_FILE + ": " + e.getMessage());
        }
    }

    private static synchronized void saveToFile() {
        if (!persistenceEnabled) return;
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(CONFIG_FILE), StandardCharsets.UTF_8)) {
            Properties props = new Properties();
            props.setProperty("bankBin", bankBin);
            props.setProperty("bankName", bankName);
            props.setProperty("accountNo", accountNo);
            props.setProperty("accountName", accountName);
            props.store(writer, "SmartLib VietQR Payment Account Config");
        } catch (Exception e) {
            System.err.println("[PaymentConfig] Không thể lưu " + CONFIG_FILE + ": " + e.getMessage());
        }
    }

    /**
     * Lưu thông tin phiên giao dịch thanh toán QR theo fineId.
     */
    public static class QrPaymentSession {
        public final int fineId;
        public final String token;
        public final String txRef;
        public volatile String status; // PENDING, PAID
        public volatile String paymentMethod; // QR_MOBILE, VIETQR_BANK, CASH
        public volatile String paidAt;

        public QrPaymentSession(int fineId, String token, String txRef) {
            this.fineId = fineId;
            this.token = token;
            this.txRef = txRef;
            this.status = "PENDING";
        }
    }

    private static final Map<Integer, QrPaymentSession> sessionsByFineId = new ConcurrentHashMap<>();

    public static synchronized String getBankBin() {
        return bankBin;
    }

    public static synchronized String getBankName() {
        return bankName;
    }

    public static synchronized String getAccountNo() {
        return accountNo;
    }

    public static synchronized String getAccountName() {
        return accountName;
    }

    public static synchronized void updateBankAccount(String newBankBin, String newAccountNo, String newAccountName) {
        if (newBankBin != null && !newBankBin.trim().isEmpty()) {
            bankBin = newBankBin.trim();
            bankName = VietQRUtils.getBankNameByBin(bankBin);
        }
        if (newAccountNo != null && !newAccountNo.trim().isEmpty()) {
            accountNo = newAccountNo.trim();
        }
        if (newAccountName != null && !newAccountName.trim().isEmpty()) {
            accountName = VietQRUtils.sanitizeAscii(newAccountName, 60).toUpperCase();
        }
        saveToFile();
    }

    /**
     * Khởi tạo hoặc tái sử dụng phiên QR Payment cho một phiếu phạt.
     */
    public static QrPaymentSession createOrGetSession(int fineId, boolean forceNewToken) {
        if (!forceNewToken) {
            QrPaymentSession existing = sessionsByFineId.get(fineId);
            if (existing != null && "PENDING".equals(existing.status)) {
                return existing;
            }
        }
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        String txRef = "SLPAY-" + fineId + "-" + token.substring(0, 6);
        QrPaymentSession session = new QrPaymentSession(fineId, token, txRef);
        sessionsByFineId.put(fineId, session);
        return session;
    }

    public static QrPaymentSession getSession(int fineId) {
        return sessionsByFineId.get(fineId);
    }

    /**
     * Xác thực token nếu session đã tồn tại; cho phép thanh toán nếu chưa tạo token (test hoặc direct API).
     */
    public static boolean isValidToken(int fineId, String token) {
        QrPaymentSession session = sessionsByFineId.get(fineId);
        if (session == null || token == null || token.trim().isEmpty()) {
            return true;
        }
        return session.token.equalsIgnoreCase(token.trim());
    }

    public static void markSessionPaid(int fineId, String method) {
        String now = LocalDateTime.now().toString().replace("T", " ").substring(0, 19);
        QrPaymentSession session = sessionsByFineId.computeIfAbsent(
                fineId,
                id -> new QrPaymentSession(id, "DIRECT", "SLPAY-" + id + "-DIRECT")
        );
        session.status = "PAID";
        session.paymentMethod = method != null ? method : "QR_MOBILE";
        session.paidAt = now;
    }
}
