package com.library.server.net;

import com.library.common.model.ChatMessage;
import com.library.common.model.User;
import com.library.common.protocol.CryptoUtils;
import com.library.common.protocol.NetworkUtils;
import com.library.common.protocol.Request;
import com.library.common.protocol.Response;
import com.library.server.dao.InMemoryStore;
import com.library.server.service.FileStorageService;
import com.library.server.service.LibraryService;
import com.library.server.service.SecurityAuthService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.crypto.SecretKey;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PublicKey;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

public class SocketFileTransferAndBroadcastTest {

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
                    Socket client = serverSocket.accept();
                    serverPool.execute(new ClientHandler(client, service));
                } catch (Exception ignored) {}
            }
        });
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        SecurityAuthService.resetTwoFactorStoreDefault();
        FileStorageService.resetRootDirDefault();
        if (serverSocket != null && !serverSocket.isClosed()) {
            serverSocket.close();
        }
        if (serverPool != null) {
            serverPool.shutdownNow();
        }
    }

    @Test
    @DisplayName("Test Default Sample Cover PNG (All Books) and E-Book PDF Generation")
    void testDefaultSamplePdfAndCoverGenerated() throws Exception {
        FileStorageService.BookAssetsInfo info = FileStorageService.getBookAssetsInfo(101);
        assertTrue(info.hasCover, "Sách #101 phải có ảnh bìa mẫu");
        assertTrue(info.hasEbook, "Sách #101 phải có E-Book PDF mẫu");
        assertTrue(info.coverSize > 500);
        assertTrue(info.ebookSize > 500);

        List<com.library.common.model.Book> allBooks = InMemoryStore.getAllBooks();
        assertTrue(allBooks.size() >= 100, "Danh mục thư viện phải có ít nhất 100 đầu sách");
        for (com.library.common.model.Book b : allBooks) {
            FileStorageService.BookAssetsInfo bInfo = FileStorageService.getBookAssetsInfo(b.getBookId());
            assertTrue(bInfo.hasCover, "Sách #" + b.getBookId() + " (" + b.getTitle() + ") phải có ảnh bìa PNG");
            assertTrue(bInfo.coverSize > 500, "Ảnh bìa sách #" + b.getBookId() + " không được rỗng");
        }

        // Kiểm tra định dạng PNG chuẩn (magic bytes 89 50 4E 47) cho sách trải dài các thể loại (#101, #150, #205)
        for (int sampleId : new int[]{101, 150, 205}) {
            byte[] pngBytes = Files.readAllBytes(FileStorageService.findAssetFile(sampleId, "COVER").toPath());
            assertTrue(pngBytes.length > 8);
            assertEquals((byte) 0x89, pngBytes[0]);
            assertEquals((byte) 'P', pngBytes[1]);
            assertEquals((byte) 'N', pngBytes[2]);
            assertEquals((byte) 'G', pngBytes[3]);
        }

        byte[] pdfBytes = Files.readAllBytes(FileStorageService.findAssetFile(101, "EBOOK").toPath());
        String head = new String(pdfBytes, 0, Math.min(8, pdfBytes.length), StandardCharsets.ISO_8859_1);
        String tail = new String(pdfBytes, Math.max(0, pdfBytes.length - 16), Math.min(16, pdfBytes.length), StandardCharsets.ISO_8859_1);
        assertTrue(head.startsWith("%PDF-1.4"), "E-Book mẫu phải chuẩn định dạng PDF 1.4");
        assertTrue(tail.contains("%%EOF"), "E-Book PDF phải có footer %%EOF chuẩn");
    }

    @Test
    @DisplayName("Test Chunked File Upload & Download over Encrypted AES-256 TCP Socket")
    void testChunkedFileTransferOverEncryptedTcpSocket(@TempDir Path tempDir) throws Exception {
        FileStorageService.setRootDirForTest(tempDir);

        // Tạo file giả lập 36 KB (> 15 chunks để kiểm tra cả vượt Rate Limit an toàn khi truyền chunk)
        byte[] originalPayload = new byte[36 * 1024];
        new Random(42L).nextBytes(originalPayload);
        byte[] pdfHeader = "%PDF-1.4\n".getBytes(StandardCharsets.ISO_8859_1);
        System.arraycopy(pdfHeader, 0, originalPayload, 0, pdfHeader.length);

        try (Socket socket = new Socket("127.0.0.1", port);
             DataInputStream dis = new DataInputStream(socket.getInputStream());
             DataOutputStream dos = new DataOutputStream(socket.getOutputStream())) {

            // 1. Đăng nhập tài khoản admin
            Map<String, String> loginData = new HashMap<>();
            loginData.put("username", "admin");
            loginData.put("password", "admin123");
            NetworkUtils.sendJson(dos, new Request("LOGIN", loginData));
            Response loginResp = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", loginResp.getStatus());

            // 2. Bắt tay RSA-2048 + AES-256
            NetworkUtils.sendJson(dos, new Request("HANDSHAKE_INIT", null));
            Response hsInit = NetworkUtils.readJson(dis, Response.class);
            PublicKey serverPub = CryptoUtils.decodeRsaPublicKey(hsInit.getData().toString());
            SecretKey aesKey = CryptoUtils.generateAesKey();
            String encAes = CryptoUtils.encryptWithRsa(aesKey.getEncoded(), serverPub);
            NetworkUtils.sendJson(dos, new Request("HANDSHAKE_EXCHANGE", encAes));
            Response hsEx = NetworkUtils.readJson(dis, Response.class);
            assertEquals("SUCCESS", hsEx.getStatus());

            // 3. Upload 36 KB theo từng mảnh 2 KB (= 18 chunks liên tiếp qua kênh mã hóa AES-256)
            int uploadChunkSize = 2048;
            int totalUploadChunks = (int) Math.ceil((double) originalPayload.length / uploadChunkSize);
            Map<String, Object> upInit = new HashMap<>();
            upInit.put("bookId", 998);
            upInit.put("assetType", "EBOOK");
            upInit.put("fileName", "socket_test_ebook.pdf");
            upInit.put("totalSize", originalPayload.length);
            upInit.put("totalChunks", totalUploadChunks);

            Response upInitResp = sendEncrypted(dos, dis, aesKey, new Request("UPLOAD_FILE_INIT", upInit));
            assertEquals("SUCCESS", upInitResp.getStatus());
            String upTransferId = ((Map<?, ?>) upInitResp.getData()).get("transferId").toString();

            for (int i = 0; i < totalUploadChunks; i++) {
                int off = i * uploadChunkSize;
                int len = Math.min(uploadChunkSize, originalPayload.length - off);
                byte[] slice = Arrays.copyOfRange(originalPayload, off, off + len);
                Map<String, Object> cReq = new HashMap<>();
                cReq.put("transferId", upTransferId);
                cReq.put("chunkIndex", i);
                cReq.put("dataBase64", Base64.getEncoder().encodeToString(slice));
                Response cResp = sendEncrypted(dos, dis, aesKey, new Request("UPLOAD_FILE_CHUNK", cReq));
                assertEquals("SUCCESS", cResp.getStatus(), "Upload chunk #" + i + " không được bị rate-limit chặn");
            }

            Response compResp = sendEncrypted(dos, dis, aesKey, new Request("UPLOAD_FILE_COMPLETE", upTransferId));
            assertEquals("SUCCESS", compResp.getStatus());

            // 4. Download lại file vừa upload qua kênh mã hóa AES-256 và đối chiếu từng byte
            Map<String, Object> dlInit = new HashMap<>();
            dlInit.put("bookId", 998);
            dlInit.put("assetType", "EBOOK");
            Response dlInitResp = sendEncrypted(dos, dis, aesKey, new Request("DOWNLOAD_FILE_INIT", dlInit));
            assertEquals("SUCCESS", dlInitResp.getStatus());
            Map<?, ?> dlMeta = (Map<?, ?>) dlInitResp.getData();
            String dlTransferId = dlMeta.get("transferId").toString();
            int dlTotalChunks = Integer.parseInt(dlMeta.get("totalChunks").toString());

            ByteArrayOutputStream downloaded = new ByteArrayOutputStream();
            for (int i = 0; i < dlTotalChunks; i++) {
                Map<String, Object> cReq = new HashMap<>();
                cReq.put("transferId", dlTransferId);
                cReq.put("chunkIndex", i);
                Response cResp = sendEncrypted(dos, dis, aesKey, new Request("DOWNLOAD_FILE_CHUNK", cReq));
                assertEquals("SUCCESS", cResp.getStatus());
                byte[] part = Base64.getDecoder().decode(((Map<?, ?>) cResp.getData()).get("dataBase64").toString());
                downloaded.write(part);
            }

            assertArrayEquals(originalPayload, downloaded.toByteArray(), "File tải về qua AES-256 TCP Socket phải khớp 100% từng byte!");
        }
    }

    @Test
    @DisplayName("Test REGISTER_CHAT_LISTENER Fixes Role Lookup & Filters CHAT vs SYNC Broadcasts")
    void testBroadcastListenerRoleFiltering() throws Exception {
        // Tạo 1 user độc giả (role = USER) tạm thời để kiểm tra listener
        String readerUsername = "reader_listener_" + System.currentTimeMillis();
        InMemoryStore.registerUser(new User(0, readerUsername, "pass123", "Độc giả Test", "USER", "ACTIVE"));

        try (Socket staffSock = new Socket("127.0.0.1", port);
             DataInputStream staffDis = new DataInputStream(staffSock.getInputStream());
             DataOutputStream staffDos = new DataOutputStream(staffSock.getOutputStream());
             Socket userSock = new Socket("127.0.0.1", port);
             DataInputStream userDis = new DataInputStream(userSock.getInputStream());
             DataOutputStream userDos = new DataOutputStream(userSock.getOutputStream())) {

            staffSock.setSoTimeout(3000);
            userSock.setSoTimeout(3000);

            // Cả 2 socket chỉ gửi REGISTER_CHAT_LISTENER (giống ChatClientListener thực tế)
            NetworkUtils.sendJson(staffDos, new Request("REGISTER_CHAT_LISTENER", "staff"));
            Response staffAck = NetworkUtils.readJson(staffDis, Response.class);
            assertEquals("SUCCESS", staffAck.getStatus());

            NetworkUtils.sendJson(userDos, new Request("REGISTER_CHAT_LISTENER", readerUsername));
            Response userAck = NetworkUtils.readJson(userDis, Response.class);
            assertEquals("SUCCESS", userAck.getStatus());

            // 1. Gửi tin nhắn CHAT nội bộ -> Chỉ STAFF nhận được, USER không nhận được
            String secretStaffMsg = "Tin nhan noi bo ca truc " + System.currentTimeMillis();
            ChatManager.broadcast(new ChatMessage("staff", "Thủ thư", "STAFF", secretStaffMsg, "CHAT"));

            ChatMessage staffGot = NetworkUtils.readJson(staffDis, ChatMessage.class);
            assertNotNull(staffGot);
            assertEquals(secretStaffMsg, staffGot.getMessage());

            // 2. Gửi sự kiện SYNC_FINES -> Cả STAFF và USER đều phải nhận được ngay
            String syncMsg = "Phieu phat #99 da thanh toan";
            ChatManager.broadcast(new ChatMessage("SYSTEM", "Hệ thống", "SYSTEM", syncMsg, "SYNC_FINES"));

            ChatMessage staffGotSync = NetworkUtils.readJson(staffDis, ChatMessage.class);
            assertEquals(syncMsg, staffGotSync.getMessage());

            ChatMessage userGotFirst = NetworkUtils.readJson(userDis, ChatMessage.class);
            assertNotNull(userGotFirst);
            assertEquals("SYNC_FINES", userGotFirst.getType(), "USER listener phải nhận SYNC_FINES và không nhận CHAT nội bộ!");
            assertEquals(syncMsg, userGotFirst.getMessage());
        }
    }

    private Response sendEncrypted(DataOutputStream dos, DataInputStream dis, SecretKey aesKey, Request inner) throws Exception {
        String plain = NetworkUtils.getMapper().writeValueAsString(inner);
        String cipher = CryptoUtils.encryptAes(plain, aesKey);
        NetworkUtils.sendJson(dos, new Request("ENCRYPTED", cipher));
        Response outer = NetworkUtils.readJson(dis, Response.class);
        if ("ENCRYPTED".equals(outer.getMessage()) && outer.getData() != null) {
            String dec = CryptoUtils.decryptAes(outer.getData().toString(), aesKey);
            return NetworkUtils.getMapper().readValue(dec, Response.class);
        }
        return outer;
    }
}
