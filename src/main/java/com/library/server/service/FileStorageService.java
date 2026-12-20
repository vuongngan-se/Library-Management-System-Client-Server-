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
        // Khởi tạo bìa sách & E-Book PDF mẫu cho các đầu sách tiêu biểu để sẵn sàng demo ngay
        int[] sampleIds = {101, 102, 103, 104, 105, 106, 113, 120, 145};
        List<Book> allBooks = InMemoryStore.getAllBooks();
        for (int id : sampleIds) {
            Book b = allBooks.stream().filter(x -> x.getBookId() == id).findFirst().orElse(null);
            if (b == null) continue;
            if (findAssetFile(id, "COVER") == null) {
                byte[] png = generateSampleCoverPng(b);
                if (png != null && png.length > 0) {
                    saveAssetFile(id, "COVER", "cover_" + id + ".png", png);
                }
            }
            if (findAssetFile(id, "EBOOK") == null) {
                byte[] pdf = generateSampleEbookPdf(b);
                if (pdf != null && pdf.length > 0) {
                    String slug = sanitizeFileName("ebook_" + id + "_" + b.getTitle()) + ".pdf";
                    saveAssetFile(id, "EBOOK", slug, pdf);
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
            int w = 240;
            int h = 320;
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            Color[] paletteTop = {
                    new Color(30, 58, 138),
                    new Color(6, 95, 70),
                    new Color(109, 40, 217),
                    new Color(153, 27, 27),
                    new Color(15, 118, 110)
            };
            Color c1 = paletteTop[Math.abs(book.getBookId()) % paletteTop.length];
            Color c2 = new Color(15, 23, 42);
            g.setPaint(new GradientPaint(0, 0, c1, w, h, c2));
            g.fillRect(0, 0, w, h);

            // Spine strip & accent border
            g.setColor(new Color(255, 255, 255, 35));
            g.fillRect(0, 0, 14, h);
            g.setColor(new Color(255, 255, 255, 80));
            g.drawRect(18, 16, w - 34, h - 32);

            g.setColor(new Color(147, 197, 253));
            g.setFont(new Font("SansSerif", Font.BOLD, 11));
            g.drawString("SMARTLIB DIGITAL EDITION", 28, 42);

            // Wrapped title (ASCII safe fallback if font lacks glyphs? Java SansSerif supports Vietnamese UTF-8 on Windows!)
            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, 16));
            String title = book.getTitle() != null ? book.getTitle() : ("Sach #" + book.getBookId());
            List<String> lines = wrapText(title, 18);
            int y = 96;
            for (int i = 0; i < Math.min(lines.size(), 5); i++) {
                g.drawString(lines.get(i), 28, y);
                y += 24;
            }

            g.setColor(new Color(226, 232, 240));
            g.setFont(new Font("SansSerif", Font.PLAIN, 12));
            String author = "Tac gia: " + (book.getAuthor() != null ? book.getAuthor() : "N/A");
            if (author.length() > 26) author = author.substring(0, 26) + "...";
            g.drawString(author, 28, 250);

            g.setColor(new Color(94, 234, 212));
            g.setFont(new Font("SansSerif", Font.BOLD, 11));
            g.drawString("MA SACH #" + book.getBookId() + " | E-BOOK PDF", 28, 284);

            g.dispose();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", baos);
            return baos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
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
