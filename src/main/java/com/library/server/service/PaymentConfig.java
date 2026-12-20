package com.library.server.service;

import com.library.common.protocol.VietQRUtils;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cấu hình tài khoản nhận thanh toán QR (VietQR) và quản lý phiên thanh toán QR thời gian thực.
 */
public class PaymentConfig {

    private static volatile String bankBin = "970422"; // MB Bank mặc định
    private static volatile String bankName = "MB Bank (Quân đội)";
    private static volatile String accountNo = "0388889999";
    private static volatile String accountName = "THU VIEN SMARTLIB VKU";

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
