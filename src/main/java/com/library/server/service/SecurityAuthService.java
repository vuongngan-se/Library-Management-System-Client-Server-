package com.library.server.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.library.common.model.User;
import com.library.common.protocol.NetworkUtils;
import org.mindrot.jbcrypt.BCrypt;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dịch vụ Bảo mật 3 Lớp cho SmartLib Server:
 * 1. Băm mật khẩu BCrypt kèm Salt.
 * 2. Cấp & xác minh Session Token ký số HMAC-SHA256 (có thời hạn & thu hồi tức thì khi Logout/Kick) + RBAC tầng Socket.
 * 3. Xác thực 2 lớp 2FA TOTP (RFC 6238 / HmacSHA1) tương thích Google Authenticator.
 */
public class SecurityAuthService {

    public static final long DEFAULT_SESSION_TTL_MS = 12L * 60 * 60 * 1000L; // 12 giờ
    public static final long PRE_AUTH_2FA_TTL_MS = 2L * 60 * 1000L;      // 2 phút chờ nhập OTP

    private static final String HMAC_ALGO = "HmacSHA256";
    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final ObjectMapper mapper = NetworkUtils.getMapper();
    private static final SecureRandom secureRandom = new SecureRandom();
    private static final byte[] serverHmacSecret = generateRandomBytes(32);

    private static final Map<String, Long> revokedJtis = new ConcurrentHashMap<>();
    private static final Set<String> revokedSessionIds = ConcurrentHashMap.newKeySet();

    // Lưu cấu hình 2FA theo username (persist vào library_files/security_2fa.properties)
    private static volatile Path twoFactorStorePath = Paths.get("library_files", "security_2fa.properties");
    private static final Map<String, TwoFactorEntry> twoFactorEntries = new ConcurrentHashMap<>();

    static {
        loadTwoFactorStore();
    }

    public static class TokenClaims {
        public int userId;
        public String username;
        public String role;
        public String sessionId;
        public String tokenType; // "SESSION" | "PRE_AUTH_2FA"
        public String jti;
        public long issuedAt;
        public long expiresAt;
    }

    public static class TwoFactorEntry {
        public boolean enabled;
        public String activeSecret;
        public String pendingSecret;
    }

    public static class AuthDecision {
        public final boolean allowed;
        public final int statusCode; // 200, 401, 403
        public final String message;

        private AuthDecision(boolean allowed, int statusCode, String message) {
            this.allowed = allowed;
            this.statusCode = statusCode;
            this.message = message;
        }

        public static AuthDecision allow() {
            return new AuthDecision(true, 200, null);
        }

        public static AuthDecision unauthorized(String msg) {
            return new AuthDecision(false, 401, msg);
        }

        public static AuthDecision forbidden(String msg) {
            return new AuthDecision(false, 403, msg);
        }
    }

    private static final Set<String> PUBLIC_ACTIONS = new HashSet<>(Arrays.asList(
            "PING", "HANDSHAKE_INIT", "HANDSHAKE_EXCHANGE",
            "LOGIN", "VERIFY_2FA", "REGISTER", "REGISTER_CHAT_LISTENER", "LOGOUT"
    ));

    private static final Set<String> ADMIN_ONLY_ACTIONS = new HashSet<>(Arrays.asList(
            "GET_USERS", "ADD_USER", "UPDATE_USER", "RESET_PASSWORD", "DELETE_USER",
            "CLEAR_CHAT_HISTORY", "GET_ACTIVE_SESSIONS", "GET_NETWORK_SIM_CONFIG",
            "SET_NETWORK_SIM_CONFIG", "KICK_SESSION", "SET_GEMINI_API_KEY"
    ));

    private static final Set<String> STAFF_OR_ADMIN_ACTIONS = new HashSet<>(Arrays.asList(
            "ADD_BOOK", "UPDATE_BOOK", "DELETE_BOOK",
            "GET_READERS", "ADD_READER", "UPDATE_READER",
            "BORROW_BOOKS", "RETURN_BOOKS", "GET_BORROWINGS",
            "PAY_FINE", "SET_PAYMENT_CONFIG",
            "EXPORT_BOOKS_CSV", "EXPORT_BORROWINGS_CSV", "EXPORT_FINES_CSV",
            "FULFILL_RESERVATION", "SEND_CHAT_MESSAGE", "GET_CHAT_HISTORY",
            "UPLOAD_FILE_INIT", "UPLOAD_FILE_CHUNK", "UPLOAD_FILE_COMPLETE"
    ));

    private static byte[] generateRandomBytes(int len) {
        byte[] bytes = new byte[len];
        secureRandom.nextBytes(bytes);
        return bytes;
    }

    // ==========================================
    // 1. BCRYPT PASSWORD HASHING
    // ==========================================

    public static boolean isBcryptHash(String value) {
        return value != null && (value.startsWith("$2a$") || value.startsWith("$2b$") || value.startsWith("$2y$"));
    }

    public static String hashPassword(String plainPassword) {
        if (plainPassword == null) {
            throw new IllegalArgumentException("Mật khẩu không được null");
        }
        if (isBcryptHash(plainPassword)) {
            return plainPassword;
        }
        return BCrypt.hashpw(plainPassword, BCrypt.gensalt(10));
    }

    public static boolean verifyPassword(String plainPassword, String storedHash) {
        if (plainPassword == null || storedHash == null) return false;
        if (isBcryptHash(storedHash)) {
            try {
                return BCrypt.checkpw(plainPassword, storedHash);
            } catch (Exception e) {
                return false;
            }
        }
        return storedHash.equals(plainPassword);
    }

    // ==========================================
    // 2. HMAC-SHA256 SESSION TOKEN & REVOCATION
    // ==========================================

    public static String issueSessionToken(User user, String sessionId) {
        return issueToken(user, sessionId, "SESSION", DEFAULT_SESSION_TTL_MS);
    }

    public static String issueSessionToken(User user, String sessionId, long ttlMillis) {
        return issueToken(user, sessionId, "SESSION", ttlMillis);
    }

    public static String issuePreAuth2FaToken(User user) {
        return issueToken(user, "PREAUTH", "PRE_AUTH_2FA", PRE_AUTH_2FA_TTL_MS);
    }

    private static String issueToken(User user, String sessionId, String tokenType, long ttlMillis) {
        try {
            TokenClaims claims = new TokenClaims();
            claims.userId = user.getUserId();
            claims.username = user.getUsername();
            claims.role = user.getRole() != null ? user.getRole() : "USER";
            claims.sessionId = sessionId != null ? sessionId : "DIRECT";
            claims.tokenType = tokenType;
            claims.jti = UUID.randomUUID().toString();
            long now = System.currentTimeMillis();
            claims.issuedAt = now;
            claims.expiresAt = now + ttlMillis;

            byte[] payloadJson = mapper.writeValueAsString(claims).getBytes(StandardCharsets.UTF_8);
            String payloadB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadJson);
            String sigB64 = signHmac(payloadB64);
            return payloadB64 + "." + sigB64;
        } catch (Exception e) {
            throw new RuntimeException("Lỗi tạo Session Token: " + e.getMessage(), e);
        }
    }

    public static TokenClaims verifyToken(String token, String expectedType) {
        if (token == null || token.trim().isEmpty()) return null;
        int dotIdx = token.indexOf('.');
        if (dotIdx <= 0 || dotIdx >= token.length() - 1) return null;

        String payloadB64 = token.substring(0, dotIdx);
        String sigB64 = token.substring(dotIdx + 1);
        try {
            String expectedSig = signHmac(payloadB64);
            if (!MessageDigest.isEqual(
                    expectedSig.getBytes(StandardCharsets.UTF_8),
                    sigB64.getBytes(StandardCharsets.UTF_8))) {
                return null;
            }

            byte[] payloadBytes = Base64.getUrlDecoder().decode(payloadB64);
            TokenClaims claims = mapper.readValue(payloadBytes, TokenClaims.class);
            if (claims == null || claims.username == null) return null;
            if (expectedType != null && !expectedType.equals(claims.tokenType)) return null;
            if (System.currentTimeMillis() > claims.expiresAt) return null;
            if (claims.jti != null && revokedJtis.containsKey(claims.jti)) return null;
            if (claims.sessionId != null && revokedSessionIds.contains(claims.sessionId)) return null;

            return claims;
        } catch (Exception e) {
            return null;
        }
    }

    public static void revokeToken(String token) {
        cleanupExpiredRevocations();
        TokenClaims claims = verifyToken(token, null);
        if (claims != null && claims.jti != null) {
            revokedJtis.put(claims.jti, claims.expiresAt);
        }
    }

    public static void revokeSessionId(String sessionId) {
        if (sessionId != null && !sessionId.trim().isEmpty()) {
            revokedSessionIds.add(sessionId.trim());
        }
    }

    private static void cleanupExpiredRevocations() {
        long now = System.currentTimeMillis();
        revokedJtis.entrySet().removeIf(e -> e.getValue() < now);
    }

    private static String signHmac(String data) throws Exception {
        Mac mac = Mac.getInstance(HMAC_ALGO);
        mac.init(new SecretKeySpec(serverHmacSecret, HMAC_ALGO));
        byte[] digest = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }

    // ==========================================
    // 3. SOCKET-LEVEL RBAC AUTHORIZATION
    // ==========================================

    public static boolean isPublicAction(String action) {
        return action != null && PUBLIC_ACTIONS.contains(action);
    }

    public static AuthDecision authorizeSocketAction(String action, String role) {
        if (isPublicAction(action)) {
            return AuthDecision.allow();
        }
        if (role == null || role.trim().isEmpty() || "GUEST".equalsIgnoreCase(role)) {
            return AuthDecision.unauthorized("401 Unauthorized: Bạn cần đăng nhập và gửi kèm Session Token hợp lệ để thực hiện lệnh '" + action + "'.");
        }
        String upperRole = role.trim().toUpperCase(Locale.ROOT);
        if (ADMIN_ONLY_ACTIONS.contains(action)) {
            if (!"ADMIN".equals(upperRole)) {
                return AuthDecision.forbidden("403 Forbidden: Lệnh '" + action + "' chỉ dành riêng cho Quản trị viên (ADMIN).");
            }
            return AuthDecision.allow();
        }
        if (STAFF_OR_ADMIN_ACTIONS.contains(action)) {
            if (!"ADMIN".equals(upperRole) && !"STAFF".equals(upperRole)) {
                return AuthDecision.forbidden("403 Forbidden: Lệnh '" + action + "' yêu cầu quyền Thủ thư (STAFF) hoặc Quản trị viên (ADMIN).");
            }
            return AuthDecision.allow();
        }
        return AuthDecision.allow();
    }

    // ==========================================
    // 4. 2FA TOTP (RFC 6238 - GOOGLE AUTHENTICATOR)
    // ==========================================

    public static boolean isTwoFactorEnabled(String username) {
        if (username == null) return false;
        TwoFactorEntry entry = twoFactorEntries.get(username.trim());
        return entry != null && entry.enabled && entry.activeSecret != null && !entry.activeSecret.isEmpty();
    }

    public static synchronized Map<String, Object> beginTwoFactorSetup(String username) {
        String key = username.trim();
        TwoFactorEntry entry = twoFactorEntries.computeIfAbsent(key, k -> new TwoFactorEntry());
        String newPending = generateTotpSecret();
        entry.pendingSecret = newPending;

        Map<String, Object> res = new HashMap<>();
        res.put("username", key);
        res.put("secret", newPending);
        res.put("otpAuthUri", buildOtpAuthUri(key, newPending));
        res.put("twoFactorEnabled", entry.enabled);
        return res;
    }

    public static synchronized boolean confirmEnableTwoFactor(String username, String otpCode) {
        if (username == null || otpCode == null) return false;
        TwoFactorEntry entry = twoFactorEntries.get(username.trim());
        if (entry == null || entry.pendingSecret == null) return false;
        if (!verifyTotpCode(entry.pendingSecret, otpCode)) {
            return false;
        }
        entry.activeSecret = entry.pendingSecret;
        entry.pendingSecret = null;
        entry.enabled = true;
        saveTwoFactorStore();
        return true;
    }

    public static synchronized boolean verifyLoginTwoFactor(String username, String otpCode) {
        if (username == null || otpCode == null) return false;
        TwoFactorEntry entry = twoFactorEntries.get(username.trim());
        if (entry == null || !entry.enabled || entry.activeSecret == null) return false;
        return verifyTotpCode(entry.activeSecret, otpCode);
    }

    public static synchronized boolean disableTwoFactor(String username) {
        if (username == null) return false;
        TwoFactorEntry removed = twoFactorEntries.remove(username.trim());
        saveTwoFactorStore();
        return removed != null;
    }

    public static String generateTotpSecret() {
        byte[] bytes = generateRandomBytes(20);
        return encodeBase32(bytes);
    }

    public static String buildOtpAuthUri(String username, String base32Secret) {
        try {
            String account = URLEncoder.encode(username, StandardCharsets.UTF_8.name()).replace("+", "%20");
            return "otpauth://totp/SmartLib:" + account + "?secret=" + base32Secret + "&issuer=SmartLib&digits=6&period=30";
        } catch (Exception e) {
            return "otpauth://totp/SmartLib:" + username + "?secret=" + base32Secret + "&issuer=SmartLib&digits=6&period=30";
        }
    }

    public static boolean verifyTotpCode(String base32Secret, String code) {
        if (base32Secret == null || code == null) return false;
        String cleanCode = code.replaceAll("\\s+", "");
        if (!cleanCode.matches("\\d{6}")) return false;

        long currentStep = System.currentTimeMillis() / 1000L / 30L;
        for (int offset = -1; offset <= 1; offset++) {
            String expected = computeTotpCode(base32Secret, currentStep + offset);
            if (cleanCode.equals(expected)) {
                return true;
            }
        }
        return false;
    }

    public static String computeTotpCode(String base32Secret, long timeStep) {
        try {
            byte[] keyBytes = decodeBase32(base32Secret);
            byte[] data = ByteBuffer.allocate(8).putLong(timeStep).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(keyBytes, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);

            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % 1_000_000;
            return String.format(Locale.ROOT, "%06d", otp);
        } catch (Exception e) {
            throw new RuntimeException("Lỗi tính mã TOTP: " + e.getMessage(), e);
        }
    }

    private static String encodeBase32(byte[] data) {
        StringBuilder sb = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                int index = (buffer >> (bitsLeft - 5)) & 0x1F;
                bitsLeft -= 5;
                sb.append(BASE32_ALPHABET.charAt(index));
            }
        }
        if (bitsLeft > 0) {
            int index = (buffer << (5 - bitsLeft)) & 0x1F;
            sb.append(BASE32_ALPHABET.charAt(index));
        }
        return sb.toString();
    }

    private static byte[] decodeBase32(String base32) {
        String clean = base32.trim().replaceAll("=", "").toUpperCase(Locale.ROOT);
        byte[] out = new byte[(clean.length() * 5) / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int idx = 0;
        for (int i = 0; i < clean.length(); i++) {
            int val = BASE32_ALPHABET.indexOf(clean.charAt(i));
            if (val < 0) continue;
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                out[idx++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return idx == out.length ? out : Arrays.copyOf(out, idx);
    }

    private static synchronized void loadTwoFactorStore() {
        twoFactorEntries.clear();
        if (twoFactorStorePath == null || !Files.exists(twoFactorStorePath)) {
            return;
        }
        Properties props = new Properties();
        try (InputStream is = Files.newInputStream(twoFactorStorePath)) {
            props.load(is);
            for (String key : props.stringPropertyNames()) {
                if (key.endsWith(".secret")) {
                    String user = key.substring(0, key.length() - ".secret".length());
                    String secret = props.getProperty(key, "").trim();
                    boolean enabled = Boolean.parseBoolean(props.getProperty(user + ".enabled", "false"));
                    if (enabled && !secret.isEmpty()) {
                        TwoFactorEntry e = new TwoFactorEntry();
                        e.enabled = true;
                        e.activeSecret = secret;
                        twoFactorEntries.put(user, e);
                    }
                }
            }
        } catch (IOException ignored) {}
    }

    private static synchronized void saveTwoFactorStore() {
        if (twoFactorStorePath == null) return;
        try {
            if (twoFactorStorePath.getParent() != null) {
                Files.createDirectories(twoFactorStorePath.getParent());
            }
            Properties props = new Properties();
            for (Map.Entry<String, TwoFactorEntry> e : twoFactorEntries.entrySet()) {
                TwoFactorEntry cfg = e.getValue();
                if (cfg.enabled && cfg.activeSecret != null && !cfg.activeSecret.isEmpty()) {
                    props.setProperty(e.getKey() + ".enabled", "true");
                    props.setProperty(e.getKey() + ".secret", cfg.activeSecret);
                }
            }
            try (OutputStream os = Files.newOutputStream(twoFactorStorePath)) {
                props.store(os, "SmartLib 2FA TOTP Store");
            }
        } catch (IOException ignored) {}
    }

    public static synchronized void setTwoFactorStorePathForTest(Path path) {
        twoFactorStorePath = path;
        loadTwoFactorStore();
    }

    public static synchronized void resetTwoFactorStoreDefault() {
        twoFactorStorePath = Paths.get("library_files", "security_2fa.properties");
        loadTwoFactorStore();
    }

    public static synchronized void resetRevocationsForTest() {
        revokedJtis.clear();
        revokedSessionIds.clear();
    }
}
