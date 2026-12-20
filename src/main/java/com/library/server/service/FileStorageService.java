package com.library.server.service;

import com.library.common.model.Book;
import com.library.common.protocol.VietQRUtils;
import com.library.server.dao.InMemoryStore;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dịch vụ lưu trữ và truyền tải tập tin (Bìa sách & E-Book PDF) theo từng mảnh (Chunked Streaming)
 * qua TCP Socket và Embedded HTTP Server.
 */
public class FileStorageService {

    public static final int DEFAULT_CHUNK_SIZE = 8192; // 8 KB / chunk để theo dõi trực quan tiến trình & gói tin
    public static final long MAX_FILE_SIZE = 10L * 1024 * 1024; // Giới hạn an toàn 10 MB

    private static volatile Path rootDir = Paths.get("library_files");

    public static class BookAssetsInfo {
        public int bookId;
        public boolean hasCover;
        public String coverFileName;
        public long coverSize;
        public boolean hasEbook;
        public String ebookFileName;
        public long ebookSize;
    }

    public static class UploadSession {
        public final String transferId;
        public final int bookId;
        public final String assetType; // COVER | EBOOK
        public final String safeFileName;
        public final long totalSize;
        public final int totalChunks;
        public final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        public int receivedChunks = 0;
        public final long createdAt = System.currentTimeMillis();

        public UploadSession(String transferId, int bookId, String assetType, String safeFileName, long totalSize, int totalChunks) {
            this.transferId = transferId;
            this.bookId = bookId;
            this.assetType = assetType;
            this.safeFileName = safeFileName;
            this.totalSize = totalSize;
            this.totalChunks = totalChunks;
        }
    }

    public static class DownloadSession {
        public final String transferId;
        public final int bookId;
        public final String assetType;
        public final String fileName;
        public final byte[] data;
        public final int chunkSize;
        public final int totalChunks;
        public final long createdAt = System.currentTimeMillis();

        public DownloadSession(String transferId, int bookId, String assetType, String fileName, byte[] data, int chunkSize) {
            this.transferId = transferId;
            this.bookId = bookId;
            this.assetType = assetType;
            this.fileName = fileName;
            this.data = data;
            this.chunkSize = chunkSize;
            this.totalChunks = Math.max(1, (int) Math.ceil((double) data.length / chunkSize));
        }
    }

    private static final Map<String, UploadSession> uploadSessions = new ConcurrentHashMap<>();
    private static final Map<String, DownloadSession> downloadSessions = new ConcurrentHashMap<>();

    static {
        initDirectoriesAndSamples();
    }

    public static synchronized void setRootDirForTest(Path customDir) {
        if (customDir != null) {
            rootDir = customDir;
            ensureDirectories();
        }
    }

    public static synchronized void resetRootDirDefault() {
        rootDir = Paths.get("library_files");
        initDirectoriesAndSamples();
    }

    private static Path coversDir() {
        return rootDir.resolve("covers");
    }

    private static Path ebooksDir() {
        return rootDir.resolve("ebooks");
    }

    private static synchronized void ensureDirectories() {
        try {
            Files.createDirectories(coversDir());
            Files.createDirectories(ebooksDir());
        } catch (IOException e) {
            System.err.println("[FileStorageService] Lỗi tạo thư mục lưu trữ: " + e.getMessage());
        }
    }

    private static synchronized void initDirectoriesAndSamples() {
        ensureDirectories();
        upgradeLegacyAutoCoversOnce();

        List<Book> allBooks = InMemoryStore.getAllBooks();
        // Khởi tạo ảnh bìa PNG chuyên biệt cho TOÀN BỘ sách trong thư viện (nếu chưa có)
        for (Book b : allBooks) {
            ensureCoverForBook(b);
        }

        // Khởi tạo E-Book PDF mẫu phong phú trên tất cả 15 thể loại
        Set<Integer> ebookSampleIds = new HashSet<>(Arrays.asList(
                101, 102, 103, 104, 105, 106, 113, 120,
                125, 135, 145, 155, 163, 172, 178, 184, 189, 194, 199, 202
        ));
        for (Book b : allBooks) {
            if (!ebookSampleIds.contains(b.getBookId())) continue;
            if (findAssetFile(b.getBookId(), "EBOOK") == null) {
                byte[] pdf = generateSampleEbookPdf(b);
                if (pdf != null && pdf.length > 0) {
                    String slug = sanitizeFileName("ebook_" + b.getBookId() + "_" + b.getTitle()) + ".pdf";
                    saveAssetFile(b.getBookId(), "EBOOK", slug, pdf);
                }
            }
        }
    }

    /**
     * Nâng cấp một lần các file bìa mẫu tự sinh cũ (v1) sang mẫu thiết kế mới v2 (300x420 theo thể loại),
     * đồng thời giữ nguyên 100% ảnh bìa tùy chỉnh do Thủ thư/Admin tải lên.
     */
    private static void upgradeLegacyAutoCoversOnce() {
        try {
            Path marker = coversDir().resolve(".covers_v3");
            if (Files.exists(marker)) {
                return;
            }
            File[] existing = coversDir().toFile().listFiles((d, name) -> name.matches("book_\\d+_cover_\\d+\\.png"));
            if (existing != null) {
                for (File f : existing) {
                    f.delete();
                }
            }
            Files.writeString(marker, "v3", StandardCharsets.UTF_8);
        } catch (IOException ignored) {}
    }

    /**
     * Tự động sinh ảnh bìa mẫu nếu đầu sách hiện chưa có ảnh bìa trên Server.
     */
    public static synchronized void ensureCoverForBook(Book book) {
        if (book == null || book.getBookId() <= 0) return;
        ensureDirectories();
        if (findAssetFile(book.getBookId(), "COVER") == null) {
            byte[] png = generateSampleCoverPng(book);
            if (png != null && png.length > 0) {
                saveAssetFile(book.getBookId(), "COVER", "cover_" + book.getBookId() + ".png", png);
            }
        }
    }

    public static synchronized void deleteAssetsForBook(int bookId) {
        if (bookId <= 0) return;
        ensureDirectories();
        String prefix = "book_" + bookId + "_";
        for (Path dir : new Path[]{coversDir(), ebooksDir()}) {
            File[] files = dir.toFile().listFiles((d, name) -> name.startsWith(prefix));
            if (files != null) {
                for (File f : files) {
                    f.delete();
                }
            }
        }
    }

    public static BookAssetsInfo getBookAssetsInfo(int bookId) {
        BookAssetsInfo info = new BookAssetsInfo();
        info.bookId = bookId;

        File cover = findAssetFile(bookId, "COVER");
        if (cover != null && cover.exists()) {
            info.hasCover = true;
            info.coverFileName = extractDisplayName(bookId, cover.getName());
            info.coverSize = cover.length();
        }

        File ebook = findAssetFile(bookId, "EBOOK");
        if (ebook != null && ebook.exists()) {
            info.hasEbook = true;
            info.ebookFileName = extractDisplayName(bookId, ebook.getName());
            info.ebookSize = ebook.length();
        }
        return info;
    }

    public static Map<Integer, BookAssetsInfo> getAllBooksAssetsSummary() {
        Map<Integer, BookAssetsInfo> map = new HashMap<>();
        ensureDirectories();
        for (Book b : InMemoryStore.getAllBooks()) {
            BookAssetsInfo info = getBookAssetsInfo(b.getBookId());
            if (info.hasCover || info.hasEbook) {
                map.put(b.getBookId(), info);
            }
        }
        return map;
    }

    public static File findAssetFile(int bookId, String assetType) {
        ensureDirectories();
        Path dir = "COVER".equalsIgnoreCase(assetType) ? coversDir() : ebooksDir();
        String prefix = "book_" + bookId + "_";
        File folder = dir.toFile();
        File[] matches = folder.listFiles((d, name) -> name.startsWith(prefix));
        if (matches != null && matches.length > 0) {
            return matches[0];
        }
        return null;
    }

    public static synchronized File saveAssetFile(int bookId, String assetType, String originalFileName, byte[] data) {
        ensureDirectories();
        Path dir = "COVER".equalsIgnoreCase(assetType) ? coversDir() : ebooksDir();
        String prefix = "book_" + bookId + "_";

        // Xóa file cũ cùng loại của sách này để tránh rác
        File[] oldFiles = dir.toFile().listFiles((d, name) -> name.startsWith(prefix));
        if (oldFiles != null) {
            for (File old : oldFiles) {
                old.delete();
            }
        }

        String safeName = sanitizeFileName(originalFileName);
        if (safeName.isEmpty()) {
            safeName = "COVER".equalsIgnoreCase(assetType) ? "cover.png" : "ebook.pdf";
        }
        Path target = dir.resolve(prefix + safeName);
        try {
            Files.write(target, data);
            return target.toFile();
        } catch (IOException e) {
            System.err.println("[FileStorageService] Lỗi lưu file " + target + ": " + e.getMessage());
            return null;
        }
    }

    // ==========================================
    // CHUNKED SOCKET UPLOAD / DOWNLOAD SESSIONS
    // ==========================================

    public static UploadSession initUploadSession(int bookId, String assetType, String fileName, long totalSize, int totalChunks) {
        cleanupExpiredSessions();
        String type = "COVER".equalsIgnoreCase(assetType) ? "COVER" : "EBOOK";
        String transferId = "UP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UploadSession session = new UploadSession(transferId, bookId, type, sanitizeFileName(fileName), totalSize, Math.max(1, totalChunks));
        uploadSessions.put(transferId, session);
        return session;
    }

    public static UploadSession getUploadSession(String transferId) {
        return uploadSessions.get(transferId);
    }

    public static File completeUploadSession(String transferId) {
        UploadSession session = uploadSessions.remove(transferId);
        if (session == null) return null;
        return saveAssetFile(session.bookId, session.assetType, session.safeFileName, session.buffer.toByteArray());
    }

    public static DownloadSession initDownloadSession(int bookId, String assetType) throws IOException {
        cleanupExpiredSessions();
        String type = "COVER".equalsIgnoreCase(assetType) ? "COVER" : "EBOOK";
        File file = findAssetFile(bookId, type);
        if (file == null || !file.exists()) {
            return null;
        }
        byte[] bytes = Files.readAllBytes(file.toPath());
        int adaptiveChunkSize = bytes.length <= 16 * 1024 ? 2048
                : (bytes.length <= 256 * 1024 ? DEFAULT_CHUNK_SIZE : 32768);
        String displayName = extractDisplayName(bookId, file.getName());
        String transferId = "DL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        DownloadSession session = new DownloadSession(transferId, bookId, type, displayName, bytes, adaptiveChunkSize);
        downloadSessions.put(transferId, session);
        return session;
    }

    public static DownloadSession getDownloadSession(String transferId) {
        return downloadSessions.get(transferId);
    }

    public static void removeDownloadSession(String transferId) {
        downloadSessions.remove(transferId);
    }

    private static void cleanupExpiredSessions() {
        long cutoff = System.currentTimeMillis() - 10 * 60 * 1000L; // 10 phút
        uploadSessions.values().removeIf(s -> s.createdAt < cutoff);
        downloadSessions.values().removeIf(s -> s.createdAt < cutoff);
    }

    private static String extractDisplayName(int bookId, String storedName) {
        String prefix = "book_" + bookId + "_";
        if (storedName.startsWith(prefix)) {
            return storedName.substring(prefix.length());
        }
        return storedName;
    }

    public static String sanitizeFileName(String name) {
        if (name == null) return "";
        String base = new File(name).getName();
        String ascii = VietQRUtils.sanitizeAscii(base, 80);
        return ascii.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    // ==========================================
    // TẠO E-BOOK PDF & BÌA SÁCH MẪU CHUẨN
    // ==========================================

    private static byte[] generateSampleCoverPng(Book book) {
        try {
            int w = 300;
            int h = 420;
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            // Bảng màu tinh chỉnh theo 15 thể loại sách (mỗi cuốn có sắc độ & họa tiết riêng)
            Color[][] categoryPalettes = {
                    { new Color(30, 64, 175), new Color(15, 23, 42), new Color(56, 189, 248) },    // 1: Lập trình & PM
                    { new Color(6, 95, 70),   new Color(6, 44, 34),  new Color(251, 191, 36) },    // 2: Kinh tế, Tài chính
                    { new Color(153, 27, 27), new Color(55, 13, 18), new Color(252, 211, 77) },    // 3: Văn học VN
                    { new Color(55, 48, 163), new Color(23, 20, 66), new Color(103, 232, 249) },   // 4: Ngoại ngữ
                    { new Color(91, 33, 182), new Color(35, 12, 74), new Color(244, 114, 182) },   // 5: AI & Data Science
                    { new Color(194, 65, 12), new Color(67, 20, 7),  new Color(253, 186, 116) },   // 6: Kỹ năng sống
                    { new Color(120, 53, 15), new Color(41, 24, 9),  new Color(253, 230, 138) },   // 7: Lịch sử, Văn hóa
                    { new Color(131, 24, 67), new Color(46, 11, 40), new Color(249, 168, 212) },   // 8: Tâm lý & Triết học
                    { new Color(15, 118, 110),new Color(4, 47, 46),  new Color(94, 234, 212) },    // 9: Khoa học tự nhiên
                    { new Color(4, 120, 87),  new Color(2, 44, 34),  new Color(110, 231, 183) },   // 10: Y học, Sức khỏe
                    { new Color(51, 65, 85),  new Color(15, 23, 42), new Color(251, 113, 133) },   // 11: Văn học Nước ngoài
                    { new Color(2, 132, 199), new Color(12, 74, 110),new Color(253, 224, 71) },    // 12: Thiếu nhi
                    { new Color(17, 24, 39),  new Color(2, 6, 23),   new Color(34, 197, 94) },     // 13: Mạng & ATTT
                    { new Color(157, 23, 77), new Color(60, 7, 36),  new Color(253, 164, 175) },   // 14: Thiết kế UI/UX
                    { new Color(29, 78, 216), new Color(23, 37, 84), new Color(245, 158, 11) }     // 15: Quản trị Dự án
            };

            int catIdx = book.getCategoryId() > 0
                    ? (book.getCategoryId() - 1) % categoryPalettes.length
                    : Math.abs(book.getBookId()) % categoryPalettes.length;
            Color c1 = categoryPalettes[catIdx][0];
            Color c2 = categoryPalettes[catIdx][1];
            Color accent = categoryPalettes[catIdx][2];

            // Chuyển sắc nhẹ theo mã sách để mỗi cuốn có điểm nhấn riêng
            int shift = (book.getBookId() * 17) % 24 - 12;
            Color c1Adjusted = new Color(
                    Math.max(0, Math.min(255, c1.getRed() + shift)),
                    Math.max(0, Math.min(255, c1.getGreen() - shift / 2)),
                    Math.max(0, Math.min(255, c1.getBlue() + shift / 2))
            );
            g.setPaint(new GradientPaint(0, 0, c1Adjusted, w, h, c2));
            g.fillRect(0, 0, w, h);

            // Họa tiết hình học nền độc bản theo bookId
            int patternType = Math.abs(book.getBookId()) % 4;
            g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 28));
            if (patternType == 0) {
                g.fillOval(w - 140, -40, 210, 210);
                g.fillOval(-50, h - 140, 180, 180);
            } else if (patternType == 1) {
                for (int r = 70; r <= 210; r += 45) {
                    g.drawOval(w - r - 20, h - r - 35, r * 2, r * 2);
                }
            } else if (patternType == 2) {
                for (int gx = 36; gx < w - 20; gx += 26) {
                    for (int gy = 50; gy < h - 50; gy += 26) {
                        g.fillOval(gx, gy, 3, 3);
                    }
                }
            } else {
                int[] px = {w - 130, w, w};
                int[] py = {0, 0, 160};
                g.fillPolygon(px, py, 3);
                int[] bx = {w, w, w - 120};
                int[] by = {h - 170, h - 55, h - 55};
                g.fillPolygon(bx, by, 3);
            }

            // Gáy sách (spine) + đường rãnh bóng nổi 3D
            g.setColor(new Color(255, 255, 255, 38));
            g.fillRect(0, 0, 15, h);
            g.setColor(new Color(0, 0, 0, 90));
            g.fillRect(15, 0, 3, h);
            g.setColor(new Color(255, 255, 255, 70));
            g.drawRect(24, 18, w - 38, h - 36);

            // Nhãn thể loại (Category Pill)
            String fontFamily = selectCoverFontFamily();
            String catRaw = book.getCategoryName();
            if ((catRaw == null || catRaw.trim().isEmpty()) && book.getCategoryId() > 0) {
                catRaw = InMemoryStore.getAllCategories().stream()
                        .filter(c -> c.getCategoryId() == book.getCategoryId())
                        .map(com.library.common.model.Category::getCategoryName)
                        .findFirst()
                        .orElse("");
            }
            if (catRaw == null || catRaw.trim().isEmpty()) {
                catRaw = "SMARTLIB COLLECTION";
            } else {
                catRaw = catRaw.trim();
            }
            Font badgeFont = new Font(fontFamily, Font.BOLD, 10);
            g.setFont(badgeFont);
            String catLabel = renderableText(g.getFont(), catRaw.toUpperCase(Locale.ROOT), 30);
            int pillW = Math.min(w - 58, g.getFontMetrics().stringWidth(catLabel) + 18);
            g.setColor(new Color(255, 255, 255, 30));
            g.fillRoundRect(34, 30, pillW, 22, 12, 12);
            g.setColor(accent);
            g.drawRoundRect(34, 30, pillW, 22, 12, 12);
            g.drawString(catLabel, 43, 45);

            // Đường phân cách mảnh
            g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 180));
            g.fillRect(34, 66, 46, 3);

            // Tiêu đề sách lớn với đổ bóng nhẹ
            String rawTitle = book.getTitle() != null ? book.getTitle().trim() : ("Sách #" + book.getBookId());
            int titleFontSize = rawTitle.length() > 42 ? 18 : 21;
            Font titleFont = new Font(fontFamily, Font.BOLD, titleFontSize);
            g.setFont(titleFont);
            String safeTitle = renderableText(g.getFont(), rawTitle, 120);
            List<String> lines = wrapText(safeTitle, rawTitle.length() > 42 ? 20 : 18);
            int y = 112;
            int maxLines = Math.min(lines.size(), 5);
            for (int i = 0; i < maxLines; i++) {
                String line = lines.get(i);
                if (i == maxLines - 1 && lines.size() > maxLines && line.length() > 3) {
                    line = line.substring(0, line.length() - 3) + "...";
                }
                g.setColor(new Color(0, 0, 0, 120));
                g.drawString(line, 35, y + 2);
                g.setColor(Color.WHITE);
                g.drawString(line, 34, y);
                y += 28;
            }

            // Tác giả & Nhà xuất bản
            g.setFont(new Font(fontFamily, Font.BOLD, 12));
            String authorRaw = (book.getAuthor() != null && !book.getAuthor().trim().isEmpty())
                    ? book.getAuthor().trim() : "SmartLib Author";
            String authorText = renderableText(g.getFont(), "Tác giả: " + authorRaw, 32);
            g.setColor(new Color(226, 232, 240));
            g.drawString(authorText, 34, 300);

            g.setFont(new Font(fontFamily, Font.PLAIN, 11));
            String pubRaw = (book.getPublisher() != null && !book.getPublisher().trim().isEmpty())
                    ? book.getPublisher().trim() : "NXB SmartLib";
            String pubLine = pubRaw + (book.getPublishYear() > 0 ? "  •  " + book.getPublishYear() : "");
            g.setColor(new Color(148, 163, 184));
            g.drawString(renderableText(g.getFont(), pubLine, 35), 34, 322);

            // Thanh chân bìa sách (Footer Bar)
            g.setColor(new Color(0, 0, 0, 110));
            g.fillRect(25, h - 54, w - 40, 35);
            g.setColor(accent);
            g.fillRect(25, h - 54, 4, 35);

            g.setFont(new Font(fontFamily, Font.BOLD, 11));
            g.setColor(accent);
            g.drawString("MÃ SÁCH #" + book.getBookId(), 38, h - 33);

            g.setFont(new Font(fontFamily, Font.PLAIN, 10));
            g.setColor(new Color(203, 213, 225));
            String isbnText = book.getIsbn() != null && !book.getIsbn().isEmpty() ? book.getIsbn() : "SMARTLIB";
            int isbnW = g.getFontMetrics().stringWidth(isbnText);
            g.drawString(isbnText, w - 26 - isbnW, h - 33);

            g.dispose();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", baos);
            return baos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    private static String selectCoverFontFamily() {
        Font segoe = new Font("Segoe UI", Font.PLAIN, 14);
        if ("Segoe UI".equalsIgnoreCase(segoe.getFamily()) && segoe.canDisplayUpTo("Lập trình Tiếng Việt Đắc") == -1) {
            return "Segoe UI";
        }
        return Font.SANS_SERIF;
    }

    private static String renderableText(Font font, String text, int maxLen) {
        if (text == null) return "";
        String candidate = font.canDisplayUpTo(text) == -1 ? text : VietQRUtils.sanitizeAscii(text, maxLen + 20);
        if (candidate.length() > maxLen) {
            return candidate.substring(0, Math.max(1, maxLen - 3)) + "...";
        }
        return candidate;
    }

    private static List<String> wrapText(String text, int maxChars) {
        List<String> lines = new ArrayList<>();
        String[] words = text.split("\\s+");
        StringBuilder current = new StringBuilder();
        for (String w : words) {
            if (current.length() + w.length() + 1 > maxChars && current.length() > 0) {
                lines.add(current.toString());
                current = new StringBuilder(w);
            } else {
                if (current.length() > 0) current.append(" ");
                current.append(w);
            }
        }
        if (current.length() > 0) lines.add(current.toString());
        return lines;
    }

    /**
     * Sinh tập tin PDF 1.4 chuẩn nhiều trang (kèm xref table chính xác) để trình duyệt & đọc PDF mở được ngay.
     */
    private static byte[] generateSampleEbookPdf(Book book) {
        String title = VietQRUtils.sanitizeAscii(book.getTitle(), 70);
        String author = VietQRUtils.sanitizeAscii(book.getAuthor(), 50);
        String cat = VietQRUtils.sanitizeAscii(book.getCategoryName() != null ? book.getCategoryName() : "Library", 50);
        String isbn = VietQRUtils.sanitizeAscii(book.getIsbn() != null ? book.getIsbn() : "N/A", 30);

        List<String[]> pages = new ArrayList<>();
        pages.add(new String[]{
                "SMARTLIB DIGITAL LIBRARY - E-BOOK EDITION",
                "Book ID: #" + book.getBookId(),
                "Title: " + title,
                "Author: " + author,
                "Category: " + cat,
                "ISBN: " + isbn + " | Publish Year: " + book.getPublishYear(),
                "------------------------------------------------------------------------",
                "Gioi thieu tai lieu dien tu:",
                "Day la phien ban E-Book PDF chinh thuc duoc luu tru tren SmartLib Server",
                "va truyen tai qua giao thuc TCP Socket (Port 8888) theo tung goi Chunk 8KB.",
                "Toan bo luong du lieu ho tro ma hoa bao mat RSA-2048 + AES-256 CBC.",
                "Trang nay cung duoc cung cap qua Cong Web Di Dong HTTP Port 8080."
        });

        for (int ch = 1; ch <= 4; ch++) {
            List<String> lines = new ArrayList<>();
            lines.add("CHUONG " + ch + ": NOI DUNG TOM TAT & KIEN THUC TRONG TAM (" + title + ")");
            lines.add("------------------------------------------------------------------------");
            for (int p = 1; p <= 22; p++) {
                lines.add(String.format("Muc %d.%02d - Tai lieu tham khao mon Lap Trinh Mang Client-Server: %s.",
                        ch, p, title));
            }
            lines.add("------------------------------------------------------------------------");
            lines.add("SmartLib VKU Digital Repository - Trang " + (ch + 1) + " / 5");
            pages.add(lines.toArray(new String[0]));
        }

        return buildValidPdfBytes(pages);
    }

    private static byte[] buildValidPdfBytes(List<String[]> pages) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            baos.write("%PDF-1.4\n".getBytes(StandardCharsets.ISO_8859_1));

            List<Integer> offsets = new ArrayList<>();
            int pageCount = pages.size();
            // Object numbering:
            // 1 = Catalog, 2 = Pages, 3 = Font Helvetica
            // For page i (0..pageCount-1): Page obj = 4 + 2*i, Content obj = 5 + 2*i
            int fontObjId = 3;

            StringBuilder kidsRef = new StringBuilder("[");
            for (int i = 0; i < pageCount; i++) {
                kidsRef.append(4 + 2 * i).append(" 0 R");
                if (i < pageCount - 1) kidsRef.append(" ");
            }
            kidsRef.append("]");

            // Obj 1: Catalog
            offsets.add(baos.size());
            writeAscii(baos, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

            // Obj 2: Pages
            offsets.add(baos.size());
            writeAscii(baos, "2 0 obj\n<< /Type /Pages /Kids " + kidsRef + " /Count " + pageCount + " >>\nendobj\n");

            // Obj 3: Font
            offsets.add(baos.size());
            writeAscii(baos, "3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n");

            // Pages & Content streams
            for (int i = 0; i < pageCount; i++) {
                int pageObjId = 4 + 2 * i;
                int contentObjId = 5 + 2 * i;

                StringBuilder stream = new StringBuilder();
                stream.append("BT\n/F1 11 Tf\n50 780 Td\n18 TL\n");
                for (String line : pages.get(i)) {
                    String safe = line.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
                    stream.append("(").append(safe).append(") Tj\nT*\n");
                }
                stream.append("ET\n");
                byte[] streamBytes = stream.toString().getBytes(StandardCharsets.ISO_8859_1);

                offsets.add(baos.size());
                writeAscii(baos, pageObjId + " 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
                        "/Resources << /Font << /F1 " + fontObjId + " 0 R >> >> /Contents " + contentObjId + " 0 R >>\nendobj\n");

                offsets.add(baos.size());
                writeAscii(baos, contentObjId + " 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n");
                baos.write(streamBytes);
                writeAscii(baos, "\nendstream\nendobj\n");
            }

            int xrefStart = baos.size();
            int totalObjs = offsets.size() + 1;
            writeAscii(baos, "xref\n0 " + totalObjs + "\n");
            writeAscii(baos, "0000000000 65535 f \n");
            for (int off : offsets) {
                writeAscii(baos, String.format(Locale.ROOT, "%010d 00000 n \n", off));
            }
            writeAscii(baos, "trailer\n<< /Size " + totalObjs + " /Root 1 0 R >>\nstartxref\n" + xrefStart + "\n%%EOF\n");
            return baos.toByteArray();
        } catch (IOException e) {
            return new byte[0];
        }
    }

    private static void writeAscii(ByteArrayOutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.ISO_8859_1));
    }
}
