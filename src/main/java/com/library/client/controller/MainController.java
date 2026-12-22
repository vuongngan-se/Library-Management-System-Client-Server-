package com.library.client.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.library.client.net.ChatClientListener;
import com.library.client.net.PacketInspector;
import com.library.client.net.SocketClient;
import com.library.common.model.*;
import com.library.common.protocol.Request;
import com.library.common.protocol.Response;
import com.library.common.protocol.VietQRUtils;
import javafx.animation.FadeTransition;
import javafx.animation.SequentialTransition;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.util.Duration;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import com.library.client.util.QRCodeUtils;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class MainController {

    private User currentUser;
    private final SocketClient socketClient = SocketClient.getInstance();

    @FXML private Label lblUserInfo;
    @FXML private Label lblNetworkStatus;
    @FXML private Button btnProfile;
    @FXML private Button btnSecurity2Fa;
    @FXML private Button btnThemeToggle;
    private boolean isDarkMode = false;

    // Sidebar buttons
    @FXML private Button btnNavDashboard;
    @FXML private Button btnNavBooks;
    @FXML private Button btnNavMyBorrowings;
    @FXML private Button btnNavAiChat;
    @FXML private Button btnNavReaders;
    @FXML private Button btnNavBorrow;
    @FXML private Button btnNavReservations;
    @FXML private Button btnNavFines;
    @FXML private Button btnNavNetwork;
    @FXML private Button btnNavUsers;
    @FXML private Button btnNavChat;

    // Main Content Area & Views
    @FXML private StackPane contentArea;
    @FXML private VBox viewDashboard;
    @FXML private VBox viewBooks;
    @FXML private VBox viewMyBorrowings;
    @FXML private VBox viewAiChat;
    @FXML private VBox viewReaders;
    @FXML private VBox viewBorrow;
    @FXML private VBox viewReservations;
    @FXML private VBox viewFines;
    @FXML private VBox viewNetwork;
    @FXML private VBox viewUsers;
    @FXML private VBox viewChat;

    // AI Chatbot Module
    @FXML private Label lblAiModelBadge;
    @FXML private ScrollPane scrollAiChat;
    @FXML private VBox vboxAiChatMessages;
    @FXML private Label lblAiTyping;
    @FXML private TextField txtAiPrompt;
    @FXML private Button btnSendAiPrompt;
    @FXML private Button btnConfigureGeminiKey;

    // My Borrowings Module (Dành riêng cho Độc giả - USER)
    @FXML private TableView<Borrowing> tblMyBorrowings;
    @FXML private TableColumn<Borrowing, Integer> colMyBorrowId;
    @FXML private TableColumn<Borrowing, String> colMyBooks;
    @FXML private TableColumn<Borrowing, String> colMyBorrowDate;
    @FXML private TableColumn<Borrowing, String> colMyDueDate;
    @FXML private TableColumn<Borrowing, String> colMyStatus;
    @FXML private TableColumn<Borrowing, Double> colMyFine;
    @FXML private Button btnRenewMyBorrowing;
    @FXML private Button btnReturnMyBorrowing;
    @FXML private Button btnPayMyFineQr;
    @FXML private Button btnDownloadMyEbook;
    @FXML private TableView<Reservation> tblMyReservations;
    @FXML private TableColumn<Reservation, Integer> colMyResId;
    @FXML private TableColumn<Reservation, String> colMyResBook;
    @FXML private TableColumn<Reservation, String> colMyResDate;
    @FXML private TableColumn<Reservation, String> colMyResStatus;
    @FXML private TableColumn<Reservation, String> colMyResNotes;
    @FXML private TableView<Fine> tblMyFines;
    @FXML private TableColumn<Fine, Integer> colMyFineId;
    @FXML private TableColumn<Fine, Integer> colMyFineBorrowId;
    @FXML private TableColumn<Fine, Double> colMyFineAmount;
    @FXML private TableColumn<Fine, String> colMyFineStatus;
    @FXML private TableColumn<Fine, String> colMyFineReason;
    @FXML private TableColumn<Fine, String> colMyFineCreatedAt;

    // Heartbeat Latency Executor
    private ScheduledExecutorService heartbeatExecutor;
    private volatile java.util.function.Consumer<String> activeQrPaymentSyncListener;

    // Live Chat Module
    @FXML private Label lblChatStatus;
    @FXML private Button btnClearChat;
    @FXML private ScrollPane scrollChat;
    @FXML private VBox vboxChatMessages;
    @FXML private TextField txtChatMessage;
    @FXML private Button btnSendChat;
    private int unreadChatCount = 0;

    // Dashboard Metrics & Charts
    @FXML private Label lblStatTotalBooks;
    @FXML private Label lblStatAvailableBooks;
    @FXML private Label lblStatTotalReaders;
    @FXML private Label lblStatActiveBorrowings;
    @FXML private PieChart chartCategory;
    @FXML private BarChart<String, Number> chartTopBooks;
    @FXML private CategoryAxis axisBookTitle;
    @FXML private NumberAxis axisBorrowCount;
    @FXML private TableView<Borrowing> tblDashboardBorrowings;
    @FXML private TableColumn<Borrowing, Integer> colDashId;
    @FXML private TableColumn<Borrowing, Integer> colDashReader;
    @FXML private TableColumn<Borrowing, String> colDashBorrowDate;
    @FXML private TableColumn<Borrowing, String> colDashDueDate;
    @FXML private TableColumn<Borrowing, String> colDashStatus;

    // Books Module
    @FXML private TableView<Book> tblBooks;
    @FXML private TableColumn<Book, Integer> colBookId;
    @FXML private TableColumn<Book, String> colBookTitle;
    @FXML private TableColumn<Book, String> colBookAuthor;
    @FXML private TableColumn<Book, String> colBookCategory;
    @FXML private TableColumn<Book, Integer> colBookQuantity;
    @FXML private TableColumn<Book, Integer> colBookAvailable;

    @FXML private TextField txtSearchBook;
    @FXML private TextField txtBookTitle;
    @FXML private TextField txtBookAuthor;
    @FXML private TextField txtBookPublisher;
    @FXML private TextField txtBookYear;
    @FXML private TextField txtBookQuantity;
    @FXML private TextField txtBookIsbn;
    @FXML private ImageView imgBookCoverPreview;
    @FXML private VBox boxCoverPlaceholder;
    @FXML private Label lblSelectedCoverTitle;
    @FXML private Label lblBookAssetStatus;
    @FXML private Button btnUploadCover;
    @FXML private Button btnUploadEbook;
    @FXML private Button btnDownloadEbook;
    @FXML private VBox boxReaderSelfService;
    @FXML private Button btnSelfBorrowBook;
    @FXML private Button btnSelfReserveBook;
    @FXML private HBox boxBookCrudButtons;
    @FXML private Button btnAddBook;
    @FXML private Button btnUpdateBook;
    @FXML private Button btnDeleteBook;
    @FXML private Button btnQuickReserveBook;
    private final Map<Integer, Image> coverImageCache = new java.util.concurrent.ConcurrentHashMap<>();

    // Readers Module
    @FXML private TableView<Reader> tblReaders;
    @FXML private TableColumn<Reader, Integer> colReaderId;
    @FXML private TableColumn<Reader, String> colReaderName;
    @FXML private TableColumn<Reader, String> colReaderPhone;
    @FXML private TableColumn<Reader, String> colReaderEmail;
    @FXML private TableColumn<Reader, String> colReaderStatus;

    @FXML private TextField txtReaderName;
    @FXML private TextField txtReaderPhone;
    @FXML private TextField txtReaderEmail;
    @FXML private TextField txtReaderAddress;

    // Borrow Module
    @FXML private TextField txtQuickScan;
    @FXML private TextField txtBorrowReaderId;
    @FXML private TextField txtBorrowBookIds;
    @FXML private TextField txtBorrowDays;
    @FXML private TableView<Borrowing> tblBorrowings;
    @FXML private TableColumn<Borrowing, Integer> colBorrowId;
    @FXML private TableColumn<Borrowing, Integer> colBorrowReader;
    @FXML private TableColumn<Borrowing, String> colBorrowDate;
    @FXML private TableColumn<Borrowing, String> colBorrowDue;
    @FXML private TableColumn<Borrowing, String> colBorrowStatus;
    @FXML private TableColumn<Borrowing, Double> colBorrowFine;

    // Reservations Module
    @FXML private TableView<Reservation> tblReservations;
    @FXML private TableColumn<Reservation, Integer> colResId;
    @FXML private TableColumn<Reservation, String> colResReader;
    @FXML private TableColumn<Reservation, String> colResBook;
    @FXML private TableColumn<Reservation, String> colResDate;
    @FXML private TableColumn<Reservation, String> colResStatus;
    @FXML private TableColumn<Reservation, String> colResNotes;
    @FXML private TextField txtResReaderId;
    @FXML private TextField txtResBookId;
    @FXML private TextArea txtResNotes;
    private List<Reservation> allReservationsList = new ArrayList<>();
    private Reservation selectedReservation;

    // Fines Module
    @FXML private TableView<Fine> tblFines;
    @FXML private TableColumn<Fine, Integer> colFineId;
    @FXML private TableColumn<Fine, Integer> colFineBorrowId;
    @FXML private TableColumn<Fine, String> colFineReader;
    @FXML private TableColumn<Fine, Double> colFineAmount;
    @FXML private TableColumn<Fine, String> colFineStatus;
    @FXML private TableColumn<Fine, String> colFineReason;
    @FXML private TableColumn<Fine, String> colFineDate;

    // Network Monitor Module
    @FXML private Label lblStatActiveClients;
    @FXML private Label lblStatTotalRequests;
    @FXML private Label lblStatServerPort;
    @FXML private TableView<ClientSession> tblClientSessions;
    @FXML private TableColumn<ClientSession, String> colSessionId;
    @FXML private TableColumn<ClientSession, String> colSessionIp;
    @FXML private TableColumn<ClientSession, Integer> colSessionPort;
    @FXML private TableColumn<ClientSession, String> colSessionUser;
    @FXML private TableColumn<ClientSession, String> colSessionFullName;
    @FXML private TableColumn<ClientSession, String> colSessionRole;
    @FXML private TableColumn<ClientSession, String> colSessionConnectedAt;
    @FXML private TableColumn<ClientSession, Integer> colSessionRequests;
    @FXML private TableColumn<ClientSession, String> colSessionLastAction;

    // Network Simulation & DoS Defense Controls
    @FXML private Label lblDefenseBadge;
    @FXML private Label lblSimulatedLatencyVal;
    @FXML private Slider sliderLatency;
    @FXML private CheckBox chkRateLimit;
    @FXML private CheckBox chkJitter;

    // Socket Encryption & Anti-Sniffing (Hybrid RSA + AES)
    @FXML private Label lblEncryptionStatus;
    @FXML private Button btnToggleEncryption;

    // Real-time Packet Inspector (Mini-Wireshark)
    @FXML private TableView<NetworkPacket> tblPackets;
    @FXML private TableColumn<NetworkPacket, String> colPktTime;
    @FXML private TableColumn<NetworkPacket, String> colPktProtocol;
    @FXML private TableColumn<NetworkPacket, String> colPktDirection;
    @FXML private TableColumn<NetworkPacket, String> colPktEndpoint;
    @FXML private TableColumn<NetworkPacket, String> colPktSummary;
    @FXML private TableColumn<NetworkPacket, Integer> colPktSize;
    @FXML private TableColumn<NetworkPacket, String> colPktPayload;
    @FXML private TextArea txtPacketDetail;
    @FXML private TextField txtSearchPacket;
    @FXML private Button btnPausePackets;
    @FXML private Button btnFilterAllPackets;
    @FXML private Button btnFilterTcpPackets;
    @FXML private Button btnFilterUdpPackets;
    private javafx.collections.transformation.FilteredList<NetworkPacket> filteredPackets;
    private String currentProtocolFilter = "ALL";

    // Users Module
    @FXML private TextField txtSearchUser;
    @FXML private TableView<User> tblUsers;
    @FXML private TableColumn<User, Integer> colUserId;
    @FXML private TableColumn<User, String> colUserUsername;
    @FXML private TableColumn<User, String> colUserFullName;
    @FXML private TableColumn<User, String> colUserRole;
    @FXML private TableColumn<User, String> colUserStatus;
    @FXML private TextField txtUserUsername;
    @FXML private PasswordField txtUserPassword;
    @FXML private TextField txtUserFullName;
    @FXML private ComboBox<String> cbUserRole;
    @FXML private ComboBox<String> cbUserStatus;

    private Book selectedBook;
    private Reader selectedReader;
    private User selectedUser;
    private List<User> allUsersList = new ArrayList<>();
    private List<Book> allBooksList = new ArrayList<>();
    private List<Reader> allReadersList = new ArrayList<>();

    @FXML
    public void initialize() {
        if (chartCategory != null) {
            chartCategory.setAnimated(false);
            chartCategory.setLabelsVisible(false);
            chartCategory.setLegendVisible(true);
        }
        if (chartTopBooks != null) {
            chartTopBooks.setAnimated(false);
            chartTopBooks.setLegendVisible(false);
        }
        if (cbUserRole != null) {
            cbUserRole.setItems(FXCollections.observableArrayList("ADMIN", "STAFF", "USER"));
            cbUserRole.getSelectionModel().select("STAFF");
        }
        if (cbUserStatus != null) {
            cbUserStatus.setItems(FXCollections.observableArrayList("ACTIVE", "LOCKED"));
            cbUserStatus.getSelectionModel().select("ACTIVE");
        }
        if (sliderLatency != null) {
            sliderLatency.valueProperty().addListener((obs, oldVal, newVal) -> {
                int val = newVal.intValue();
                if (lblSimulatedLatencyVal != null) {
                    lblSimulatedLatencyVal.setText(val + " ms" + (val == 0 ? " (LAN chuẩn)" : ""));
                }
            });
        }
    }

    public void initUser(User user) {
        this.currentUser = user;
        if (user.getSessionToken() != null && !user.getSessionToken().isEmpty()) {
            socketClient.setSessionToken(user.getSessionToken());
        }
        updateTwoFactorButtonUi(user.isTwoFactorEnabled());
        lblUserInfo.setText("Xin chào, " + user.getFullName() + " (" + user.getRole() + ")");

        boolean isAdmin = "ADMIN".equalsIgnoreCase(user.getRole());
        boolean isStaff = "STAFF".equalsIgnoreCase(user.getRole());
        boolean isInternal = isAdmin || isStaff;

        // Phân quyền Quản trị viên (ADMIN)
        if (!isAdmin) {
            btnNavNetwork.setVisible(false);
            btnNavNetwork.setManaged(false);
            btnNavUsers.setVisible(false);
            btnNavUsers.setManaged(false);
            if (btnClearChat != null) {
                btnClearChat.setVisible(false);
                btnClearChat.setManaged(false);
            }
            if (btnConfigureGeminiKey != null) {
                btnConfigureGeminiKey.setVisible(false);
                btnConfigureGeminiKey.setManaged(false);
            }
        }

        // Phân quyền Nhân viên nội bộ (ADMIN & STAFF)
        // Nếu là USER thông thường -> Ẩn kênh chat nội bộ và các chức năng quản trị nghiệp vụ độc quyền
        if (!isInternal) {
            if (btnNavChat != null) {
                btnNavChat.setVisible(false);
                btnNavChat.setManaged(false);
            }
            if (btnNavReaders != null) {
                btnNavReaders.setVisible(false);
                btnNavReaders.setManaged(false);
            }
            if (btnNavBorrow != null) {
                btnNavBorrow.setVisible(false);
                btnNavBorrow.setManaged(false);
            }
            if (btnNavReservations != null) {
                btnNavReservations.setVisible(false);
                btnNavReservations.setManaged(false);
            }
            if (btnNavFines != null) {
                btnNavFines.setVisible(false);
                btnNavFines.setManaged(false);
            }
            if (btnNavMyBorrowings != null) {
                btnNavMyBorrowings.setVisible(true);
                btnNavMyBorrowings.setManaged(true);
            }
            if (btnNavBooks != null) {
                btnNavBooks.setText("📖 Kho Sách & E-Book");
            }
            if (btnUploadCover != null) { btnUploadCover.setVisible(false); btnUploadCover.setManaged(false); }
            if (btnUploadEbook != null) { btnUploadEbook.setVisible(false); btnUploadEbook.setManaged(false); }
            if (boxBookCrudButtons != null) { boxBookCrudButtons.setVisible(false); boxBookCrudButtons.setManaged(false); }
            if (btnQuickReserveBook != null) { btnQuickReserveBook.setVisible(false); btnQuickReserveBook.setManaged(false); }
            if (boxReaderSelfService != null) { boxReaderSelfService.setVisible(true); boxReaderSelfService.setManaged(true); }
            if (txtBookTitle != null) txtBookTitle.setEditable(false);
            if (txtBookAuthor != null) txtBookAuthor.setEditable(false);
            if (txtBookPublisher != null) txtBookPublisher.setEditable(false);
            if (txtBookYear != null) txtBookYear.setEditable(false);
            if (txtBookQuantity != null) txtBookQuantity.setEditable(false);
            if (txtBookIsbn != null) txtBookIsbn.setEditable(false);
            if (txtChatMessage != null) {
                txtChatMessage.setDisable(true);
                txtChatMessage.setPromptText("Kênh chat nội bộ chỉ dành riêng cho Quản trị viên và Thủ thư.");
            }
            if (btnSendChat != null) {
                btnSendChat.setDisable(true);
            }
        } else {
            // Với tài khoản nội bộ (ADMIN & STAFF) -> Ẩn tab riêng của Độc giả
            if (btnNavMyBorrowings != null) {
                btnNavMyBorrowings.setVisible(false);
                btnNavMyBorrowings.setManaged(false);
            }
            if (boxReaderSelfService != null) {
                boxReaderSelfService.setVisible(false);
                boxReaderSelfService.setManaged(false);
            }
        }

        setupTableColumns();
        setupChatListener();
        startHeartbeatMonitor();
        showDashboard();
    }

    private void startHeartbeatMonitor() {
        if (heartbeatExecutor != null && !heartbeatExecutor.isShutdown()) {
            heartbeatExecutor.shutdownNow();
        }
        heartbeatExecutor = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Heartbeat-Latency-Monitor");
            t.setDaemon(true);
            return t;
        });

        // Bắt đầu nhịp tim đo RTT sau 1 giây và lặp lại mỗi 4 giây
        heartbeatExecutor.scheduleWithFixedDelay(() -> {
            try {
                long latency = socketClient.measurePing();
                Platform.runLater(() -> updateLatencyUI(latency));
            } catch (Exception e) {
                Platform.runLater(() -> updateLatencyUI(-1));
            }
        }, 1, 4, java.util.concurrent.TimeUnit.SECONDS);
    }

    private void updateLatencyUI(long latency) {
        if (lblNetworkStatus == null) return;
        if (latency < 0) {
            lblNetworkStatus.setText("🔴 Mất kết nối");
            lblNetworkStatus.setStyle("-fx-text-fill: #e74c3c; -fx-font-weight: bold; -fx-font-size: 12px;");
        } else if (latency <= 35) {
            lblNetworkStatus.setText("🟢 " + latency + " ms (Rất tốt)");
            lblNetworkStatus.setStyle("-fx-text-fill: #2ecc71; -fx-font-weight: bold; -fx-font-size: 12px;");
        } else if (latency <= 120) {
            lblNetworkStatus.setText("🟡 " + latency + " ms (Tốt)");
            lblNetworkStatus.setStyle("-fx-text-fill: #f39c12; -fx-font-weight: bold; -fx-font-size: 12px;");
        } else {
            lblNetworkStatus.setText("🟠 " + latency + " ms (Chậm)");
            lblNetworkStatus.setStyle("-fx-text-fill: #e67e22; -fx-font-weight: bold; -fx-font-size: 12px;");
        }
    }

    private void setupChatListener() {
        if (currentUser == null) return;
        ChatClientListener chatListener = ChatClientListener.getInstance();
        chatListener.addMessageListener(this::onChatMessageReceived);
        chatListener.start(socketClient.getServerHost(), socketClient.getServerPort(), currentUser.getUsername());
    }

    private void onChatMessageReceived(ChatMessage msg) {
        if (msg == null) return;

        // Check if message is a reactive real-time sync event
        if (msg.getType() != null && msg.getType().startsWith("SYNC_")) {
            handleRealtimeSyncEvent(msg);
            return;
        }

        // Kênh chat nội bộ chỉ hiển thị tin nhắn với Quản trị viên hoặc Thủ thư
        boolean isInternal = currentUser != null &&
                ("ADMIN".equalsIgnoreCase(currentUser.getRole()) || "STAFF".equalsIgnoreCase(currentUser.getRole()));
        if (!isInternal) {
            return;
        }

        renderChatMessage(msg);

        if (viewChat != null && !viewChat.isVisible()) {
            unreadChatCount++;
            if (btnNavChat != null) {
                btnNavChat.setText("💬 Trò chuyện Nội bộ (" + unreadChatCount + ")");
            }
        }
    }

    private void handleRealtimeSyncEvent(ChatMessage msg) {
        String type = msg.getType();
        String text = msg.getMessage();

        if ("SYNC_BOOKS".equals(type)) {
            if (selectedBook != null) {
                coverImageCache.remove(selectedBook.getBookId());
            }
            if (viewBooks != null && viewBooks.isVisible()) {
                loadBooksData();
                if (selectedBook != null) {
                    loadSelectedBookAssets(selectedBook.getBookId());
                }
            }
            if (viewDashboard != null && viewDashboard.isVisible()) {
                loadDashboardData();
            }
            if (viewBorrow != null && viewBorrow.isVisible()) {
                loadBorrowingsData();
            }
            if (viewMyBorrowings != null && viewMyBorrowings.isVisible()) {
                loadMyBorrowingsData();
            }
            showLiveToast(text);
        } else if ("SYNC_FINES".equals(type)) {
            if (viewFines != null && viewFines.isVisible()) {
                loadFinesData();
            }
            if (viewMyBorrowings != null && viewMyBorrowings.isVisible()) {
                loadMyBorrowingsData();
            }
            if (viewDashboard != null && viewDashboard.isVisible()) {
                loadDashboardData();
            }
            if (activeQrPaymentSyncListener != null) {
                Platform.runLater(() -> {
                    if (activeQrPaymentSyncListener != null) {
                        activeQrPaymentSyncListener.accept(text);
                    }
                });
            }
            showLiveToast(text);
        } else if ("SYNC_READERS".equals(type)) {
            if (viewReaders != null && viewReaders.isVisible()) {
                loadReadersData();
            }
            showLiveToast(text);
        } else if ("SYNC_RESERVATIONS".equals(type)) {
            if (viewReservations != null && viewReservations.isVisible()) {
                loadReservationsData();
            }
            if (viewMyBorrowings != null && viewMyBorrowings.isVisible()) {
                loadMyReservationsData();
            }
            showLiveToast(text);
        }
    }

    private void showLiveToast(String message) {
        if (contentArea == null) return;

        Platform.runLater(() -> {
            HBox toast = new HBox(10);
            toast.setAlignment(Pos.CENTER_LEFT);
            toast.setStyle("-fx-background-color: rgba(15, 23, 42, 0.96); -fx-background-radius: 8px; " +
                    "-fx-border-color: rgba(56, 189, 248, 0.5); -fx-border-width: 1px; -fx-border-radius: 8px; " +
                    "-fx-padding: 10px 16px; -fx-effect: dropshadow(three-pass-box, rgba(0,0,0,0.35), 10, 0, 0, 3);");
            toast.setMaxWidth(460);
            toast.setMaxHeight(48);
            StackPane.setAlignment(toast, Pos.TOP_RIGHT);
            StackPane.setMargin(toast, new Insets(10, 15, 0, 0));

            Label icon = new Label("⚡");
            icon.setStyle("-fx-font-size: 16px;");

            Label lbl = new Label(message);
            lbl.setStyle("-fx-text-fill: white; -fx-font-size: 12px; -fx-font-weight: bold;");
            lbl.setWrapText(true);

            toast.getChildren().addAll(icon, lbl);
            toast.setOpacity(0.0);
            contentArea.getChildren().add(toast);

            FadeTransition fadeIn = new FadeTransition(Duration.millis(250), toast);
            fadeIn.setFromValue(0.0);
            fadeIn.setToValue(1.0);

            FadeTransition fadeOut = new FadeTransition(Duration.millis(350), toast);
            fadeOut.setFromValue(1.0);
            fadeOut.setToValue(0.0);
            fadeOut.setDelay(Duration.millis(2800));
            fadeOut.setOnFinished(e -> contentArea.getChildren().remove(toast));

            SequentialTransition seq = new SequentialTransition(fadeIn, fadeOut);
            seq.play();
        });
    }

    private void setupTableColumns() {
        // Dashboard
        colDashId.setCellValueFactory(new PropertyValueFactory<>("borrowingId"));
        colDashReader.setCellValueFactory(new PropertyValueFactory<>("readerId"));
        colDashBorrowDate.setCellValueFactory(new PropertyValueFactory<>("borrowDate"));
        colDashDueDate.setCellValueFactory(new PropertyValueFactory<>("dueDate"));
        colDashStatus.setCellValueFactory(new PropertyValueFactory<>("status"));

        // Books
        colBookId.setCellValueFactory(new PropertyValueFactory<>("bookId"));
        colBookTitle.setCellValueFactory(new PropertyValueFactory<>("title"));
        colBookAuthor.setCellValueFactory(new PropertyValueFactory<>("author"));
        colBookCategory.setCellValueFactory(new PropertyValueFactory<>("categoryName"));
        colBookQuantity.setCellValueFactory(new PropertyValueFactory<>("quantity"));
        colBookAvailable.setCellValueFactory(new PropertyValueFactory<>("availableQuantity"));

        tblBooks.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                selectedBook = newVal;
                txtBookTitle.setText(newVal.getTitle());
                txtBookAuthor.setText(newVal.getAuthor());
                txtBookPublisher.setText(newVal.getPublisher());
                txtBookYear.setText(String.valueOf(newVal.getPublishYear()));
                txtBookQuantity.setText(String.valueOf(newVal.getQuantity()));
                txtBookIsbn.setText(newVal.getIsbn());
                if (lblSelectedCoverTitle != null) {
                    lblSelectedCoverTitle.setText("#" + newVal.getBookId() + " - " + newVal.getTitle());
                }
                loadSelectedBookAssets(newVal.getBookId());
            }
        });

        // Readers
        colReaderId.setCellValueFactory(new PropertyValueFactory<>("readerId"));
        colReaderName.setCellValueFactory(new PropertyValueFactory<>("fullName"));
        colReaderPhone.setCellValueFactory(new PropertyValueFactory<>("phone"));
        colReaderEmail.setCellValueFactory(new PropertyValueFactory<>("email"));
        colReaderStatus.setCellValueFactory(new PropertyValueFactory<>("cardStatus"));

        tblReaders.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                selectedReader = newVal;
                txtReaderName.setText(newVal.getFullName());
                txtReaderPhone.setText(newVal.getPhone());
                txtReaderEmail.setText(newVal.getEmail());
                txtReaderAddress.setText(newVal.getAddress());
            }
        });

        // Borrowings
        colBorrowId.setCellValueFactory(new PropertyValueFactory<>("borrowingId"));
        colBorrowReader.setCellValueFactory(new PropertyValueFactory<>("readerId"));
        colBorrowDate.setCellValueFactory(new PropertyValueFactory<>("borrowDate"));
        colBorrowDue.setCellValueFactory(new PropertyValueFactory<>("dueDate"));
        colBorrowStatus.setCellValueFactory(new PropertyValueFactory<>("status"));
        colBorrowFine.setCellValueFactory(new PropertyValueFactory<>("fineAmount"));

        // Reservations
        if (tblReservations != null) {
            colResId.setCellValueFactory(new PropertyValueFactory<>("reservationId"));
            colResReader.setCellValueFactory(new PropertyValueFactory<>("readerName"));
            colResBook.setCellValueFactory(new PropertyValueFactory<>("bookTitle"));
            colResDate.setCellValueFactory(new PropertyValueFactory<>("reserveDate"));
            colResStatus.setCellValueFactory(new PropertyValueFactory<>("status"));
            colResNotes.setCellValueFactory(new PropertyValueFactory<>("notes"));

            tblReservations.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal != null) {
                    selectedReservation = newVal;
                    if (txtResReaderId != null) txtResReaderId.setText(String.valueOf(newVal.getReaderId()));
                    if (txtResBookId != null) txtResBookId.setText(String.valueOf(newVal.getBookId()));
                    if (txtResNotes != null) txtResNotes.setText(newVal.getNotes() != null ? newVal.getNotes() : "");
                }
            });
        }

        // Fines
        colFineId.setCellValueFactory(new PropertyValueFactory<>("fineId"));
        colFineBorrowId.setCellValueFactory(new PropertyValueFactory<>("borrowingId"));
        colFineReader.setCellValueFactory(new PropertyValueFactory<>("readerName"));
        colFineAmount.setCellValueFactory(new PropertyValueFactory<>("amount"));
        colFineStatus.setCellValueFactory(new PropertyValueFactory<>("status"));
        colFineReason.setCellValueFactory(new PropertyValueFactory<>("reason"));
        colFineDate.setCellValueFactory(new PropertyValueFactory<>("createdAt"));

        // Network Sessions
        colSessionId.setCellValueFactory(new PropertyValueFactory<>("sessionId"));
        colSessionIp.setCellValueFactory(new PropertyValueFactory<>("ipAddress"));
        colSessionPort.setCellValueFactory(new PropertyValueFactory<>("port"));
        colSessionUser.setCellValueFactory(new PropertyValueFactory<>("username"));
        colSessionFullName.setCellValueFactory(new PropertyValueFactory<>("fullName"));
        colSessionRole.setCellValueFactory(new PropertyValueFactory<>("role"));
        colSessionConnectedAt.setCellValueFactory(new PropertyValueFactory<>("connectedAt"));
        colSessionRequests.setCellValueFactory(new PropertyValueFactory<>("requestCount"));
        colSessionLastAction.setCellValueFactory(new PropertyValueFactory<>("lastAction"));

        // Users
        colUserId.setCellValueFactory(new PropertyValueFactory<>("userId"));
        colUserUsername.setCellValueFactory(new PropertyValueFactory<>("username"));
        colUserFullName.setCellValueFactory(new PropertyValueFactory<>("fullName"));
        colUserRole.setCellValueFactory(new PropertyValueFactory<>("role"));
        colUserStatus.setCellValueFactory(new PropertyValueFactory<>("status"));

        tblUsers.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                selectedUser = newVal;
                txtUserUsername.setText(newVal.getUsername());
                txtUserUsername.setEditable(false);
                txtUserPassword.clear();
                txtUserFullName.setText(newVal.getFullName());
                cbUserRole.getSelectionModel().select(newVal.getRole());
                cbUserStatus.getSelectionModel().select(newVal.getStatus());
            }
        });

        // My Borrowings (USER Portal)
        if (tblMyBorrowings != null) {
            colMyBorrowId.setCellValueFactory(new PropertyValueFactory<>("borrowingId"));
            colMyBorrowDate.setCellValueFactory(new PropertyValueFactory<>("borrowDate"));
            colMyDueDate.setCellValueFactory(new PropertyValueFactory<>("dueDate"));
            colMyStatus.setCellValueFactory(new PropertyValueFactory<>("status"));
            colMyStatus.setCellFactory(col -> new TableCell<>() {
                @Override
                protected void updateItem(String st, boolean empty) {
                    super.updateItem(st, empty);
                    if (empty || st == null) {
                        setText(null);
                        setStyle("");
                    } else if ("OVERDUE".equalsIgnoreCase(st)) {
                        setText("⏰ Quá hạn");
                        setStyle("-fx-text-fill: #ef4444; -fx-font-weight: bold;");
                    } else if ("BORROWED".equalsIgnoreCase(st)) {
                        setText("📖 Đang mượn");
                        setStyle("-fx-text-fill: #3b82f6; -fx-font-weight: bold;");
                    } else if ("RETURNED".equalsIgnoreCase(st)) {
                        setText("✅ Đã trả");
                        setStyle("-fx-text-fill: #10b981; -fx-font-weight: bold;");
                    } else {
                        setText(st);
                        setStyle("");
                    }
                }
            });
            colMyFine.setCellValueFactory(new PropertyValueFactory<>("fineAmount"));
            colMyFine.setCellFactory(col -> new TableCell<>() {
                @Override
                protected void updateItem(Double val, boolean empty) {
                    super.updateItem(val, empty);
                    if (empty || val == null) {
                        setText(null);
                        setStyle("");
                    } else if (val > 0) {
                        setText(String.format("%,.0f VNĐ", val).replace(',', '.'));
                        setStyle("-fx-text-fill: #ef4444; -fx-font-weight: bold;");
                    } else {
                        setText("0 VNĐ");
                        setStyle("-fx-text-fill: #10b981;");
                    }
                }
            });
            colMyBooks.setCellValueFactory(cellData -> {
                Borrowing b = cellData.getValue();
                if (b != null && b.getDetails() != null && !b.getDetails().isEmpty()) {
                    String names = b.getDetails().stream()
                            .map(d -> d.getBookTitle() != null ? d.getBookTitle() : ("Sách #" + d.getBookId()))
                            .collect(java.util.stream.Collectors.joining(", "));
                    return new javafx.beans.property.SimpleStringProperty(names);
                }
                return new javafx.beans.property.SimpleStringProperty("N/A");
            });
        }

        // My Reservations (USER Portal)
        if (tblMyReservations != null) {
            colMyResId.setCellValueFactory(new PropertyValueFactory<>("reservationId"));
            colMyResBook.setCellValueFactory(new PropertyValueFactory<>("bookTitle"));
            colMyResDate.setCellValueFactory(new PropertyValueFactory<>("reserveDate"));
            colMyResNotes.setCellValueFactory(new PropertyValueFactory<>("notes"));
            colMyResStatus.setCellValueFactory(new PropertyValueFactory<>("status"));
            colMyResStatus.setCellFactory(col -> new TableCell<>() {
                @Override
                protected void updateItem(String st, boolean empty) {
                    super.updateItem(st, empty);
                    if (empty || st == null) {
                        setText(null);
                        setStyle("");
                    } else if ("NOTIFIED".equalsIgnoreCase(st)) {
                        setText("🔔 Sách đã về - Tới nhận!");
                        setStyle("-fx-text-fill: #10b981; -fx-font-weight: bold;");
                    } else if ("PENDING".equalsIgnoreCase(st)) {
                        setText("⏳ Đang chờ sách");
                        setStyle("-fx-text-fill: #f59e0b; -fx-font-weight: bold;");
                    } else if ("FULFILLED".equalsIgnoreCase(st)) {
                        setText("✅ Đã hoàn tất");
                        setStyle("-fx-text-fill: #3b82f6; -fx-font-weight: bold;");
                    } else if ("CANCELLED".equalsIgnoreCase(st)) {
                        setText("❌ Đã hủy");
                        setStyle("-fx-text-fill: #94a3b8;");
                    } else {
                        setText(st);
                        setStyle("");
                    }
                }
            });
        }

        // My Fines History (USER Portal)
        if (tblMyFines != null) {
            colMyFineId.setCellValueFactory(new PropertyValueFactory<>("fineId"));
            colMyFineBorrowId.setCellValueFactory(new PropertyValueFactory<>("borrowingId"));
            colMyFineReason.setCellValueFactory(new PropertyValueFactory<>("reason"));
            colMyFineCreatedAt.setCellValueFactory(new PropertyValueFactory<>("createdAt"));
            colMyFineAmount.setCellValueFactory(new PropertyValueFactory<>("amount"));
            colMyFineAmount.setCellFactory(col -> new TableCell<>() {
                @Override
                protected void updateItem(Double val, boolean empty) {
                    super.updateItem(val, empty);
                    if (empty || val == null) {
                        setText(null);
                        setStyle("");
                    } else {
                        setText(String.format("%,.0f VNĐ", val).replace(',', '.'));
                        setStyle("-fx-font-weight: bold;");
                    }
                }
            });
            colMyFineStatus.setCellValueFactory(new PropertyValueFactory<>("status"));
            colMyFineStatus.setCellFactory(col -> new TableCell<>() {
                @Override
                protected void updateItem(String st, boolean empty) {
                    super.updateItem(st, empty);
                    if (empty || st == null) {
                        setText(null);
                        setStyle("");
                    } else if ("PAID".equalsIgnoreCase(st)) {
                        setText("✅ Đã thanh toán");
                        setStyle("-fx-text-fill: #10b981; -fx-font-weight: bold;");
                    } else {
                        setText("⏳ Chưa thanh toán");
                        setStyle("-fx-text-fill: #ef4444; -fx-font-weight: bold;");
                    }
                }
            });
        }

        // Packet Inspector (Mini-Wireshark)
        if (tblPackets != null) {
            colPktTime.setCellValueFactory(new PropertyValueFactory<>("timestamp"));
            colPktProtocol.setCellValueFactory(new PropertyValueFactory<>("protocol"));
            colPktDirection.setCellValueFactory(new PropertyValueFactory<>("direction"));
            colPktEndpoint.setCellValueFactory(new PropertyValueFactory<>("endpoint"));
            colPktSummary.setCellValueFactory(new PropertyValueFactory<>("summary"));
            colPktSize.setCellValueFactory(new PropertyValueFactory<>("sizeBytes"));
            colPktPayload.setCellValueFactory(new PropertyValueFactory<>("payload"));

            filteredPackets = new javafx.collections.transformation.FilteredList<>(PacketInspector.getInstance().getPackets(), p -> true);
            tblPackets.setItems(filteredPackets);

            tblPackets.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal != null && txtPacketDetail != null) {
                    txtPacketDetail.setText(
                            "[" + newVal.getTimestamp() + "] Giao thức: " + newVal.getProtocol() + " (" + newVal.getDirection() + ") • Đích/Nguồn: " + newVal.getEndpoint() + "\n" +
                            "Tóm tắt: " + newVal.getSummary() + " • Kích thước: " + newVal.getSizeBytes() + " bytes\n" +
                            "Payload Data:\n" + newVal.getPayload()
                    );
                }
            });

            if (txtSearchPacket != null) {
                txtSearchPacket.textProperty().addListener((obs, oldVal, newVal) -> applyPacketFilters());
            }
        }

        // Khởi tạo trạng thái mã hóa đường truyền Socket
        updateEncryptionUI();
    }

    private void applyPacketFilters() {
        if (filteredPackets == null) return;
        String keyword = txtSearchPacket != null && txtSearchPacket.getText() != null
                ? txtSearchPacket.getText().trim().toLowerCase() : "";

        filteredPackets.setPredicate(pkt -> {
            if (pkt == null) return false;
            // 1. Kiểm tra lọc giao thức
            if (!"ALL".equalsIgnoreCase(currentProtocolFilter) && !currentProtocolFilter.equalsIgnoreCase(pkt.getProtocol())) {
                return false;
            }
            // 2. Kiểm tra từ khóa
            if (!keyword.isEmpty()) {
                return (pkt.getSummary() != null && pkt.getSummary().toLowerCase().contains(keyword)) ||
                       (pkt.getPayload() != null && pkt.getPayload().toLowerCase().contains(keyword)) ||
                       (pkt.getEndpoint() != null && pkt.getEndpoint().toLowerCase().contains(keyword));
            }
            return true;
        });
    }

    @FXML
    public void filterPacketsAll() {
        currentProtocolFilter = "ALL";
        updatePacketFilterButtonsStyle(btnFilterAllPackets);
        applyPacketFilters();
    }

    @FXML
    public void filterPacketsTcp() {
        currentProtocolFilter = "TCP";
        updatePacketFilterButtonsStyle(btnFilterTcpPackets);
        applyPacketFilters();
    }

    @FXML
    public void filterPacketsUdp() {
        currentProtocolFilter = "UDP";
        updatePacketFilterButtonsStyle(btnFilterUdpPackets);
        applyPacketFilters();
    }

    private void updatePacketFilterButtonsStyle(Button activeBtn) {
        if (btnFilterAllPackets != null) btnFilterAllPackets.setStyle("");
        if (btnFilterTcpPackets != null) btnFilterTcpPackets.setStyle("");
        if (btnFilterUdpPackets != null) btnFilterUdpPackets.setStyle("");
        if (activeBtn != null) {
            activeBtn.setStyle("-fx-background-color: #27ae60; -fx-text-fill: white; -fx-font-weight: bold;");
        }
    }

    private void updateEncryptionUI() {
        boolean enc = socketClient.isEncryptionEnabled();
        if (lblEncryptionStatus != null) {
            if (enc) {
                lblEncryptionStatus.setText("🔒 ĐÃ BẢO MẬT (RSA-2048 + AES-256) - CHỐNG NGHE LÉN TOÀN DIỆN");
                lblEncryptionStatus.setStyle("-fx-background-color: #059669; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 4 10; -fx-background-radius: 12; -fx-font-size: 11px;");
            } else {
                lblEncryptionStatus.setText("🔓 CHẾ ĐỘ RÕ (PLAINTEXT) - CÓ THỂ BỊ NGHE LÉN TRÊN MẠNG");
                lblEncryptionStatus.setStyle("-fx-background-color: #dc2626; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 4 10; -fx-background-radius: 12; -fx-font-size: 11px;");
            }
        }
        if (btnToggleEncryption != null) {
            if (enc) {
                btnToggleEncryption.setText("🔓 Tắt Mã Hóa (Trở về Plaintext)");
                btnToggleEncryption.setStyle("-fx-background-color: #ef4444; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 8 16; -fx-background-radius: 6; -fx-cursor: hand;");
            } else {
                btnToggleEncryption.setText("🔒 Kích hoạt Mã hóa AES-256");
                btnToggleEncryption.setStyle("-fx-background-color: #10b981; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 8 16; -fx-background-radius: 6; -fx-cursor: hand;");
            }
        }
    }

    @FXML
    public void handleToggleEncryption() {
        try {
            if (socketClient.isEncryptionEnabled()) {
                socketClient.disableEncryption();
                showLiveToast("🔓 Đã tắt mã hóa Socket. Kênh truyền trở lại dạng Plaintext.");
            } else {
                boolean ok = socketClient.enableEncryption();
                if (ok) {
                    showLiveToast("🔒 Bắt tay RSA thành công! Toàn bộ gói tin Socket đã được mã hóa AES-256.");
                } else {
                    showAlert("Lỗi", "Không thể hoàn tất bắt tay bảo mật với Máy chủ.");
                }
            }
            updateEncryptionUI();
        } catch (IOException e) {
            showAlert("Lỗi Bắt tay Bảo Mật", e.getMessage());
        }
    }

    @FXML
    public void handleTestEncryptedPacket() {
        try {
            long rtt = socketClient.measurePing();
            updateEncryptionUI();
            showLiveToast("🧪 Đã truyền gói tin thử nghiệm qua Socket (Độ trễ: " + rtt + " ms). Xem ngay bảng Mini-Wireshark bên dưới!");
        } catch (IOException e) {
            showAlert("Lỗi truyền tin", e.getMessage());
        }
    }

    @FXML
    public void handleTogglePausePackets() {
        PacketInspector inspector = PacketInspector.getInstance();
        boolean nextState = !inspector.isPaused();
        inspector.setPaused(nextState);
        if (btnPausePackets != null) {
            if (nextState) {
                btnPausePackets.setText("▶️ Tiếp tục soi");
                btnPausePackets.setStyle("-fx-background-color: #2ecc71; -fx-text-fill: white; -fx-font-weight: bold;");
            } else {
                btnPausePackets.setText("⏸️ Tạm dừng");
                btnPausePackets.setStyle("");
            }
        }
    }

    @FXML
    public void handleClearPackets() {
        PacketInspector.getInstance().clear();
        if (txtPacketDetail != null) {
            txtPacketDetail.clear();
        }
    }

    private void setActiveNav(Button activeButton, VBox activeView) {
        btnNavDashboard.getStyleClass().remove("sidebar-btn-active");
        btnNavBooks.getStyleClass().remove("sidebar-btn-active");
        if (btnNavMyBorrowings != null) btnNavMyBorrowings.getStyleClass().remove("sidebar-btn-active");
        if (btnNavAiChat != null) btnNavAiChat.getStyleClass().remove("sidebar-btn-active");
        btnNavReaders.getStyleClass().remove("sidebar-btn-active");
        btnNavBorrow.getStyleClass().remove("sidebar-btn-active");
        if (btnNavReservations != null) btnNavReservations.getStyleClass().remove("sidebar-btn-active");
        btnNavFines.getStyleClass().remove("sidebar-btn-active");
        btnNavNetwork.getStyleClass().remove("sidebar-btn-active");
        btnNavUsers.getStyleClass().remove("sidebar-btn-active");
        if (btnNavChat != null) btnNavChat.getStyleClass().remove("sidebar-btn-active");

        activeButton.getStyleClass().add("sidebar-btn-active");

        viewDashboard.setVisible(false);
        viewBooks.setVisible(false);
        if (viewMyBorrowings != null) viewMyBorrowings.setVisible(false);
        viewReaders.setVisible(false);
        viewBorrow.setVisible(false);
        if (viewReservations != null) viewReservations.setVisible(false);
        viewFines.setVisible(false);
        viewNetwork.setVisible(false);
        viewUsers.setVisible(false);
        if (viewChat != null) viewChat.setVisible(false);
        if (viewAiChat != null) viewAiChat.setVisible(false);

        activeView.setVisible(true);
    }

    @FXML
    public void showAiChat() {
        setActiveNav(btnNavAiChat, viewAiChat);
        updateAiStatusBadge();
        if (vboxAiChatMessages != null && vboxAiChatMessages.getChildren().isEmpty()) {
            addAiMessage("👋 Xin chào! Tôi là **Trợ lý AI Thủ thư Thông minh (SmartLib AI Assistant)**.\n\n"
                    + "Tôi có thể giúp bạn:\n"
                    + "• 🔍 Tra cứu sách theo tiêu đề, tác giả, thể loại hoặc từ khóa.\n"
                    + "• 📦 Kiểm tra số lượng sách còn trong kho & tình trạng mượn/đặt trước.\n"
                    + "• 🏆 Xem Top 5 sách được mượn nhiều nhất trong thư viện.\n"
                    + "• 📜 Phổ biến quy chế mượn sách, thời hạn và tiền phạt quá hạn.\n"
                    + "• 🌐 Trò chuyện và giải đáp kiến thức tự do khi kích hoạt Google Gemini API.\n\n"
                    + "Hãy chọn một gợi ý nhanh bên trên hoặc nhập câu hỏi của bạn vào khung bên dưới nhé!");
        }
        Platform.runLater(() -> {
            if (txtAiPrompt != null) txtAiPrompt.requestFocus();
            if (scrollAiChat != null) scrollAiChat.setVvalue(1.0);
        });
    }

    @FXML
    public void showChat() {
        boolean isInternal = currentUser != null &&
                ("ADMIN".equalsIgnoreCase(currentUser.getRole()) || "STAFF".equalsIgnoreCase(currentUser.getRole()));
        if (!isInternal) {
            showAlert("Từ chối truy cập", "Kênh trò chuyện nội bộ chỉ dành riêng cho Quản trị viên (ADMIN) và Thủ thư (STAFF).");
            return;
        }
        setActiveNav(btnNavChat, viewChat);
        unreadChatCount = 0;
        if (btnNavChat != null) {
            btnNavChat.setText("💬 Trò chuyện Nội bộ");
        }
        loadChatHistory();
        Platform.runLater(() -> {
            if (txtChatMessage != null) txtChatMessage.requestFocus();
            if (scrollChat != null) scrollChat.setVvalue(1.0);
        });
    }

    @FXML
    public void showDashboard() {
        setActiveNav(btnNavDashboard, viewDashboard);
        loadDashboardData();
    }

    @FXML
    public void showBooks() {
        setActiveNav(btnNavBooks, viewBooks);
        loadBooksData();
    }

    @FXML
    public void showMyBorrowings() {
        if (btnNavMyBorrowings != null && viewMyBorrowings != null) {
            setActiveNav(btnNavMyBorrowings, viewMyBorrowings);
            loadMyBorrowingsData();
        }
    }

    @FXML
    public void loadMyBorrowingsData() {
        if (currentUser == null) return;
        try {
            Map<String, Object> reqData = new HashMap<>();
            reqData.put("userId", currentUser.getUserId());
            reqData.put("username", currentUser.getUsername());
            reqData.put("fullName", currentUser.getFullName());

            Response res = socketClient.sendRequest(new Request("GET_MY_BORROWINGS", reqData));
            if ("SUCCESS".equals(res.getStatus())) {
                List<Borrowing> list = socketClient.convertData(res.getData(), new TypeReference<List<Borrowing>>() {});
                if (tblMyBorrowings != null) {
                    tblMyBorrowings.setItems(FXCollections.observableArrayList(list));
                }
            } else {
                showAlert("Lỗi tải phiếu mượn", res.getMessage());
            }
            loadMyReservationsData();
            loadMyFinesData();
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void loadMyReservationsData() {
        if (currentUser == null || tblMyReservations == null) return;
        try {
            Map<String, Object> reqData = new HashMap<>();
            reqData.put("username", currentUser.getUsername());
            reqData.put("fullName", currentUser.getFullName());
            Response res = socketClient.sendRequest(new Request("GET_MY_RESERVATIONS", reqData));
            if ("SUCCESS".equals(res.getStatus()) && res.getData() != null) {
                List<Reservation> list = socketClient.convertData(res.getData(), new TypeReference<List<Reservation>>() {});
                tblMyReservations.setItems(FXCollections.observableArrayList(list));
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void loadMyFinesData() {
        if (currentUser == null || tblMyFines == null) return;
        try {
            Map<String, Object> reqData = new HashMap<>();
            reqData.put("userId", currentUser.getUserId());
            reqData.put("username", currentUser.getUsername());
            reqData.put("fullName", currentUser.getFullName());
            Response res = socketClient.sendRequest(new Request("GET_MY_FINES", reqData));
            if ("SUCCESS".equals(res.getStatus()) && res.getData() != null) {
                List<Fine> list = socketClient.convertData(res.getData(), new TypeReference<List<Fine>>() {});
                tblMyFines.setItems(FXCollections.observableArrayList(list));
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handleCancelMyReservation() {
        if (tblMyReservations == null) return;
        Reservation selected = tblMyReservations.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("Thông báo", "Vui lòng chọn một đơn đặt trước để hủy!");
            return;
        }
        if ("CANCELLED".equalsIgnoreCase(selected.getStatus()) || "FULFILLED".equalsIgnoreCase(selected.getStatus())) {
            showAlert("Thông báo", "Đơn đặt trước #" + selected.getReservationId() + " không thể hủy ở trạng thái hiện tại.");
            return;
        }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Xác nhận hủy đặt trước");
        confirm.setHeaderText("❌ Hủy đơn đặt trước #" + selected.getReservationId() + " (" + selected.getBookTitle() + ")?");
        Optional<ButtonType> choice = confirm.showAndWait();
        if (choice.isEmpty() || choice.get() != ButtonType.OK) return;

        try {
            Map<String, Object> req = new HashMap<>();
            req.put("reservationId", selected.getReservationId());
            Response res = socketClient.sendRequest(new Request("SELF_CANCEL_RESERVATION", req));
            if ("SUCCESS".equals(res.getStatus())) {
                showLiveToast("❌ Đã hủy đơn đặt trước #" + selected.getReservationId());
                loadMyReservationsData();
            } else {
                showAlert("Không thể hủy", res.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi mạng", e.getMessage());
        }
    }

    @FXML
    public void handlePaySelectedMyFineQr() {
        if (tblMyFines == null) return;
        Fine selected = tblMyFines.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Fine firstUnpaid = tblMyFines.getItems().stream()
                    .filter(f -> !"PAID".equalsIgnoreCase(f.getStatus()))
                    .findFirst().orElse(null);
            if (firstUnpaid == null) {
                showAlert("Thông báo", "Bạn không có khoản phạt nào đang chờ thanh toán!");
                return;
            }
            selected = firstUnpaid;
            tblMyFines.getSelectionModel().select(selected);
        }
        if ("PAID".equalsIgnoreCase(selected.getStatus())) {
            showAlert("Đã thanh toán", "Khoản phạt #" + selected.getFineId() + " đã được thanh toán hoàn tất trước đó!");
            return;
        }
        Map<String, Object> reqData = new HashMap<>();
        reqData.put("fineId", selected.getFineId());
        requestAndOpenQrPayment(reqData);
    }

    @FXML
    public void handleRenewMyBorrowing() {
        if (tblMyBorrowings == null) return;
        Borrowing selected = tblMyBorrowings.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("Thông báo", "Vui lòng chọn một phiếu mượn trong danh sách để gia hạn!");
            return;
        }

        if (!"BORROWED".equalsIgnoreCase(selected.getStatus())) {
            showAlert("Không thể gia hạn", "Chỉ có thể gia hạn phiếu mượn đang trong trạng thái 'BORROWED' (Đang mượn).");
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Xác nhận gia hạn sách");
        confirm.setHeaderText("Gia hạn thêm 7 ngày cho Phiếu mượn #" + selected.getBorrowingId() + "?");
        confirm.setContentText("Hạn trả hiện tại: " + selected.getDueDate() + "\nHệ thống sẽ tự động cộng thêm 7 ngày vào thời hạn trả.");

        Optional<ButtonType> result = confirm.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.OK) {
            try {
                Map<String, Object> reqData = new HashMap<>();
                reqData.put("borrowingId", selected.getBorrowingId());
                reqData.put("extraDays", 7);

                Response res = socketClient.sendRequest(new Request("RENEW_BORROWING", reqData));
                if ("SUCCESS".equals(res.getStatus())) {
                    showAlert("Thành công", res.getMessage());
                    loadMyBorrowingsData();
                } else {
                    showAlert("Lỗi gia hạn", res.getMessage());
                }
            } catch (IOException e) {
                showAlert("Lỗi truyền tin Socket", e.getMessage());
            }
        }
    }

    @FXML
    public void handleReturnMyBorrowing() {
        if (tblMyBorrowings == null) return;
        Borrowing selected = tblMyBorrowings.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("Thông báo", "Vui lòng chọn một phiếu mượn đang giữ để trả sách!");
            return;
        }
        if ("RETURNED".equalsIgnoreCase(selected.getStatus())) {
            showAlert("Thông báo", "Phiếu mượn #" + selected.getBorrowingId() + " đã được trả trước đó.");
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Xác nhận trả sách");
        confirm.setHeaderText("↩ Trả sách cho Phiếu mượn #" + selected.getBorrowingId() + "?");
        confirm.setContentText("Hạn trả: " + selected.getDueDate() +
                (selected.getFineAmount() > 0
                        ? String.format("\nLưu ý: Phiếu này đang có tiền phạt %,.0f VNĐ (có thể thanh toán QR sau khi trả).", selected.getFineAmount()).replace(',', '.')
                        : "\nSách sẽ được hoàn lại kho ngay lập tức."));
        Optional<ButtonType> res = confirm.showAndWait();
        if (res.isEmpty() || res.get() != ButtonType.OK) return;

        try {
            Map<String, Object> reqData = new HashMap<>();
            reqData.put("borrowingId", selected.getBorrowingId());
            Response resp = socketClient.sendRequest(new Request("SELF_RETURN_BORROWING", reqData));
            if ("SUCCESS".equals(resp.getStatus())) {
                showLiveToast("✅ " + resp.getMessage());
                loadMyBorrowingsData();
                if (viewBooks != null && viewBooks.isVisible()) loadBooksData();

                if (resp.getMessage() != null && resp.getMessage().contains("chưa thanh toán")) {
                    Alert payOffer = new Alert(Alert.AlertType.CONFIRMATION);
                    payOffer.setTitle("Trả sách thành công");
                    payOffer.setHeaderText("Phiếu #" + selected.getBorrowingId() + " có tiền phạt trễ hạn");
                    payOffer.setContentText(resp.getMessage() + "\n\nBạn có muốn mở mã QR thanh toán ngay bây giờ không?");
                    Optional<ButtonType> choice = payOffer.showAndWait();
                    if (choice.isPresent() && choice.get() == ButtonType.OK) {
                        Map<String, Object> qrReq = new HashMap<>();
                        qrReq.put("borrowingId", selected.getBorrowingId());
                        requestAndOpenQrPayment(qrReq);
                    }
                } else {
                    showAlert("Trả sách thành công", resp.getMessage());
                }
            } else {
                showAlert("Không thể trả sách", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối Socket", e.getMessage());
        }
    }

    @FXML
    public void handlePayMyBorrowingFineQr() {
        if (tblMyBorrowings == null) return;
        Borrowing selected = tblMyBorrowings.getSelectionModel().getSelectedItem();

        if (selected == null || (selected.getFineAmount() <= 0 && !"OVERDUE".equalsIgnoreCase(selected.getStatus()))) {
            // Tự động tìm phiếu đang có tiền phạt / quá hạn trong danh sách của Độc giả
            Borrowing overdueItem = tblMyBorrowings.getItems().stream()
                    .filter(b -> b.getFineAmount() > 0 || "OVERDUE".equalsIgnoreCase(b.getStatus()))
                    .findFirst().orElse(null);

            if (overdueItem == null) {
                showAlert("Chưa có khoản phạt cần thanh toán",
                        "Tất cả các phiếu mượn của bạn hiện có tiền phạt = 0 VNĐ.\n" +
                                "(Thư viện cho mượn sách miễn phí, chỉ thu phí 5.000 VNĐ/ngày khi trả sách quá hạn hoặc ở các phiếu quá hạn.)");
                return;
            }
            if (selected != null) {
                Alert ask = new Alert(Alert.AlertType.CONFIRMATION);
                ask.setTitle("Chọn phiếu có tiền phạt");
                ask.setHeaderText("Phiếu #" + selected.getBorrowingId() + " bạn đang chọn có tiền phạt = 0 VNĐ.");
                ask.setContentText("Hệ thống tìm thấy Phiếu #" + overdueItem.getBorrowingId() + " đang quá hạn / có tiền phạt. Bạn muốn mở mã QR thanh toán cho Phiếu #" + overdueItem.getBorrowingId() + " không?");
                Optional<ButtonType> r = ask.showAndWait();
                if (r.isEmpty() || r.get() != ButtonType.OK) return;
            }
            selected = overdueItem;
            tblMyBorrowings.getSelectionModel().select(selected);
        }

        Map<String, Object> reqData = new HashMap<>();
        reqData.put("borrowingId", selected.getBorrowingId());
        requestAndOpenQrPayment(reqData);
    }

    @FXML
    public void handleDownloadMyBorrowingEbook() {
        if (tblMyBorrowings == null) return;
        Borrowing selected = tblMyBorrowings.getSelectionModel().getSelectedItem();
        if (selected == null || selected.getDetails() == null || selected.getDetails().isEmpty()) {
            showAlert("Thông báo", "Vui lòng chọn một phiếu mượn có sách để tải E-Book PDF!");
            return;
        }
        List<BorrowingDetail> details = selected.getDetails();
        if (details.size() == 1) {
            BorrowingDetail d = details.get(0);
            startEbookDownload(d.getBookId(), d.getBookTitle());
        } else {
            ChoiceDialog<BorrowingDetail> choice = new ChoiceDialog<>(details.get(0), details);
            choice.setTitle("Chọn sách để tải E-Book");
            choice.setHeaderText("Phiếu mượn #" + selected.getBorrowingId() + " có nhiều đầu sách");
            choice.setContentText("Chọn sách muốn tải PDF:");
            Optional<BorrowingDetail> res = choice.showAndWait();
            res.ifPresent(d -> startEbookDownload(d.getBookId(), d.getBookTitle()));
        }
    }

    @FXML
    public void showReaders() {
        setActiveNav(btnNavReaders, viewReaders);
        loadReadersData();
    }

    @FXML
    public void showBorrow() {
        setActiveNav(btnNavBorrow, viewBorrow);
        loadBorrowingsData();
        if (allBooksList.isEmpty()) loadBooksData();
        if (allReadersList.isEmpty()) loadReadersData();
        Platform.runLater(() -> {
            if (txtQuickScan != null) txtQuickScan.requestFocus();
        });
    }

    @FXML
    public void showReservations() {
        setActiveNav(btnNavReservations, viewReservations);
        loadReservationsData();
    }

    @FXML
    public void showFines() {
        setActiveNav(btnNavFines, viewFines);
        loadFinesData();
    }

    @FXML
    public void showNetwork() {
        setActiveNav(btnNavNetwork, viewNetwork);
        loadNetworkSessions();
        loadNetworkSimConfig();
    }

    @FXML
    public void showUsers() {
        setActiveNav(btnNavUsers, viewUsers);
        clearUserForm();
        loadUsersData();
    }

    @FXML
    public void handleRefreshUsers() {
        loadUsersData();
    }

    private void clearUserForm() {
        selectedUser = null;
        txtUserUsername.setEditable(true);
        txtUserUsername.clear();
        txtUserPassword.clear();
        txtUserFullName.clear();
        cbUserRole.getSelectionModel().select("STAFF");
        cbUserStatus.getSelectionModel().select("ACTIVE");
    }

    private void loadUsersData() {
        try {
            Response resp = socketClient.sendRequest(new Request("GET_USERS", null));
            if ("SUCCESS".equals(resp.getStatus())) {
                allUsersList = socketClient.convertData(resp.getData(), new TypeReference<List<User>>() {});
                tblUsers.setItems(FXCollections.observableArrayList(allUsersList));
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi truyền tin Socket", e.getMessage());
        }
    }

    @FXML
    public void handleSearchUser() {
        String keyword = txtSearchUser.getText().trim().toLowerCase();
        if (keyword.isEmpty()) {
            tblUsers.setItems(FXCollections.observableArrayList(allUsersList));
            return;
        }
        List<User> filtered = new ArrayList<>();
        for (User u : allUsersList) {
            if ((u.getUsername() != null && u.getUsername().toLowerCase().contains(keyword)) ||
                (u.getFullName() != null && u.getFullName().toLowerCase().contains(keyword))) {
                filtered.add(u);
            }
        }
        tblUsers.setItems(FXCollections.observableArrayList(filtered));
    }

    @FXML
    public void handleAddUser() {
        String username = txtUserUsername.getText().trim();
        String password = txtUserPassword.getText().trim();
        String fullName = txtUserFullName.getText().trim();
        String role = cbUserRole.getValue();
        String status = cbUserStatus.getValue();

        if (username.length() < 3) {
            showAlert("Lỗi dữ liệu", "Tên đăng nhập phải có ít nhất 3 ký tự!");
            return;
        }
        if (password.length() < 4) {
            showAlert("Lỗi dữ liệu", "Mật khẩu tạo mới phải có ít nhất 4 ký tự!");
            return;
        }
        if (fullName.isEmpty()) {
            showAlert("Lỗi dữ liệu", "Họ và tên nhân viên không được để trống!");
            return;
        }

        User u = new User(0, username, password, fullName, role, status);
        try {
            Response resp = socketClient.sendRequest(new Request("ADD_USER", u));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", "Tạo tài khoản người dùng thành công!");
                clearUserForm();
                loadUsersData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handleUpdateUser() {
        if (selectedUser == null) {
            showAlert("Thông báo", "Vui lòng chọn tài khoản nhân viên cần sửa trong bảng!");
            return;
        }
        String fullName = txtUserFullName.getText().trim();
        String role = cbUserRole.getValue();
        String status = cbUserStatus.getValue();
        String password = txtUserPassword.getText().trim();

        if (fullName.isEmpty()) {
            showAlert("Lỗi dữ liệu", "Họ và tên nhân viên không được để trống!");
            return;
        }

        User u = new User(selectedUser.getUserId(), selectedUser.getUsername(), password.isEmpty() ? null : password, fullName, role, status);
        try {
            Response resp = socketClient.sendRequest(new Request("UPDATE_USER", u));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", "Cập nhật thông tin tài khoản thành công!");
                loadUsersData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handleResetUserPassword() {
        if (selectedUser == null) {
            showAlert("Thông báo", "Vui lòng chọn tài khoản nhân viên cần đổi mật khẩu!");
            return;
        }
        String newPassword = txtUserPassword.getText().trim();
        if (newPassword.length() < 4) {
            showAlert("Lỗi dữ liệu", "Vui lòng nhập mật khẩu mới có ít nhất 4 ký tự vào ô Mật khẩu!");
            return;
        }

        Map<String, Object> reqData = new HashMap<>();
        reqData.put("userId", selectedUser.getUserId());
        reqData.put("newPassword", newPassword);

        try {
            Response resp = socketClient.sendRequest(new Request("RESET_PASSWORD", reqData));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", "Đổi mật khẩu cho tài khoản '" + selectedUser.getUsername() + "' thành công!");
                txtUserPassword.clear();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handleDeleteUser() {
        if (selectedUser == null) {
            showAlert("Thông báo", "Vui lòng chọn tài khoản nhân viên cần xóa trong bảng!");
            return;
        }
        if (selectedUser.getUserId() == 1) {
            showAlert("Cảnh báo", "Không thể xóa tài khoản Quản trị viên gốc (admin)!");
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Xác nhận xóa tài khoản");
        confirm.setHeaderText("Xóa tài khoản nhân viên: " + selectedUser.getUsername() + " (" + selectedUser.getFullName() + ")?");
        confirm.setContentText("Hành động này không thể hoàn tác!");

        Optional<ButtonType> result = confirm.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.OK) {
            try {
                Response resp = socketClient.sendRequest(new Request("DELETE_USER", selectedUser.getUserId()));
                if ("SUCCESS".equals(resp.getStatus())) {
                    showAlert("Thành công", "Đã xóa tài khoản thành công!");
                    clearUserForm();
                    loadUsersData();
                } else {
                    showAlert("Lỗi", resp.getMessage());
                }
            } catch (IOException e) {
                showAlert("Lỗi kết nối", e.getMessage());
            }
        }
    }

    @FXML
    public void handleOpenMobilePortal() {
        String host = socketClient.getServerHost();
        if ("127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host)) {
            host = "localhost";
        }
        String url = "http://" + host + ":8080/";
        try {
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(new java.net.URI(url));
            } else {
                showAlert("Cổng Web Di Động", "Trình duyệt không hỗ trợ mở tự động.\nVui lòng mở trình duyệt và truy cập: " + url);
            }
        } catch (Exception e) {
            showAlert("Truy cập Web Portal", "Mở trình duyệt Web tại địa chỉ:\n" + url);
        }
    }

    @FXML
    public void handleShowMobilePortalQr() {
        String host = socketClient.getServerHost();
        if ("localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host)) {
            host = getLocalLanIp();
        }
        String portalUrl = "http://" + host + ":8080/";

        Image qrImage = QRCodeUtils.generateQRCode(portalUrl, 260, 260);

        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Mã QR Cổng Web Di Động");
        dialog.setHeaderText("Quét mã QR bằng Camera điện thoại hoặc Zalo");

        VBox content = new VBox(12);
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(15));

        if (qrImage != null) {
            ImageView iv = new ImageView(qrImage);
            iv.setFitWidth(260);
            iv.setFitHeight(260);
            content.getChildren().add(iv);
        }

        Label lblUrl = new Label("URL: " + portalUrl);
        lblUrl.setStyle("-fx-font-weight: bold; -fx-text-fill: #2980b9; -fx-font-size: 13px;");

        Label lblTip = new Label("💡 Kết nối điện thoại và máy chủ vào cùng mạng Wi-Fi/LAN để truy cập.");
        lblTip.setStyle("-fx-font-size: 11px; -fx-text-fill: #7f8c8d;");

        content.getChildren().addAll(lblUrl, lblTip);

        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();
    }

    private String getLocalLanIp() {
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

    @FXML
    public void handleRefreshSessions() {
        loadNetworkSessions();
    }

    private void loadNetworkSessions() {
        try {
            Response resp = socketClient.sendRequest(new Request("GET_ACTIVE_SESSIONS", null));
            if ("SUCCESS".equals(resp.getStatus()) && resp.getData() instanceof Map) {
                Map<?, ?> data = (Map<?, ?>) resp.getData();
                lblStatActiveClients.setText(String.valueOf(data.get("activeCount")));
                lblStatTotalRequests.setText(String.valueOf(data.get("totalRequests")));
                lblStatServerPort.setText("TCP: " + data.get("serverPort"));

                Object sessionsObj = data.get("sessions");
                if (sessionsObj != null) {
                    List<ClientSession> sessions = socketClient.convertData(sessionsObj, new TypeReference<List<ClientSession>>() {});
                    tblClientSessions.setItems(FXCollections.observableArrayList(sessions));
                }
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi truyền tin Socket", e.getMessage());
        }
    }

    @FXML
    public void handleKickSelectedSession() {
        ClientSession selected = tblClientSessions.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("Thông báo", "Vui lòng chọn một phiên kết nối Client cần ngắt trong bảng!");
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Xác nhận ngắt kết nối");
        confirm.setHeaderText("Cưỡng bức ngắt kết nối Socket của Client?");
        confirm.setContentText("Mã phiên: " + selected.getSessionId() + "\nIP/Port: " + selected.getIpAddress() + ":" + selected.getPort() + "\nTài khoản: " + selected.getUsername());

        Optional<ButtonType> result = confirm.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.OK) {
            try {
                Response resp = socketClient.sendRequest(new Request("KICK_SESSION", selected.getSessionId()));
                if ("SUCCESS".equals(resp.getStatus())) {
                    showAlert("Thành công", "Đã ngắt kết nối phiên " + selected.getSessionId());
                    loadNetworkSessions();
                } else {
                    showAlert("Lỗi", resp.getMessage());
                }
            } catch (IOException e) {
                showAlert("Lỗi truyền tin Socket", e.getMessage());
            }
        }
    }

    private void loadNetworkSimConfig() {
        try {
            Response resp = socketClient.sendRequest(new Request("GET_NETWORK_SIM_CONFIG", null));
            if ("SUCCESS".equals(resp.getStatus()) && resp.getData() instanceof Map) {
                Map<?, ?> map = (Map<?, ?>) resp.getData();
                int latency = Integer.parseInt(map.get("simulatedLatencyMs").toString());
                boolean jitter = Boolean.parseBoolean(map.get("jitterEnabled").toString());
                boolean rateLimit = Boolean.parseBoolean(map.get("rateLimitEnabled").toString());

                if (sliderLatency != null) sliderLatency.setValue(latency);
                if (chkJitter != null) chkJitter.setSelected(jitter);
                if (chkRateLimit != null) chkRateLimit.setSelected(rateLimit);
                if (lblSimulatedLatencyVal != null) {
                    lblSimulatedLatencyVal.setText(latency + " ms" + (latency == 0 ? " (LAN chuẩn)" : ""));
                }
                updateDefenseBadgeUI(rateLimit);
            }
        } catch (IOException ignored) {}
    }

    private void updateDefenseBadgeUI(boolean active) {
        if (lblDefenseBadge == null) return;
        if (active) {
            lblDefenseBadge.setText("🛡️ Chống DoS: ĐANG BẢO VỆ");
            lblDefenseBadge.setStyle("-fx-background-color: #27ae60; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 3 8; -fx-background-radius: 12; -fx-font-size: 11px;");
        } else {
            lblDefenseBadge.setText("⚠ Chống DoS: ĐÃ TẮT");
            lblDefenseBadge.setStyle("-fx-background-color: #e74c3c; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 3 8; -fx-background-radius: 12; -fx-font-size: 11px;");
        }
    }

    @FXML
    public void handleApplyNetworkSimulation() {
        int latency = sliderLatency != null ? (int) sliderLatency.getValue() : 0;
        boolean jitter = chkJitter != null && chkJitter.isSelected();
        boolean rateLimit = chkRateLimit != null && chkRateLimit.isSelected();

        Map<String, Object> reqData = new HashMap<>();
        reqData.put("simulatedLatencyMs", latency);
        reqData.put("jitterEnabled", jitter);
        reqData.put("rateLimitEnabled", rateLimit);

        try {
            Response resp = socketClient.sendRequest(new Request("SET_NETWORK_SIM_CONFIG", reqData));
            if ("SUCCESS".equals(resp.getStatus())) {
                updateDefenseBadgeUI(rateLimit);
                showLiveToast("⚙️ Đã áp dụng: Delay = " + latency + "ms, Jitter = " + (jitter ? "BẬT" : "TẮT") + ", Chống DoS = " + (rateLimit ? "BẬT" : "TẮT"));
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handleTestDosFlood() {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Kiểm thử Tấn công DoS / Request Flooding");
        confirm.setHeaderText("Bắn liên tục 20 requests đến Server trong tích tắc?");
        confirm.setContentText("Kịch bản này nhằm kiểm tra cơ chế Rate Limiting & DoS Defense của Server khi có Client cố tình spam socket.");

        Optional<ButtonType> result = confirm.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.OK) {
            new Thread(() -> {
                int totalSent = 20;
                int passed = 0;
                int blocked = 0;
                StringBuilder alertDetails = new StringBuilder();

                for (int i = 1; i <= totalSent; i++) {
                    try {
                        Map<String, Object> pingData = new HashMap<>();
                        pingData.put("clientTime", System.currentTimeMillis());
                        Response res = socketClient.sendRequest(new Request("PING", pingData));
                        if ("SUCCESS".equals(res.getStatus())) {
                            passed++;
                        } else {
                            blocked++;
                            if (alertDetails.length() == 0 && res.getMessage() != null) {
                                alertDetails.append(res.getMessage());
                            }
                        }
                    } catch (Exception e) {
                        blocked++;
                    }
                }

                final int finalPassed = passed;
                final int finalBlocked = blocked;
                Platform.runLater(() -> {
                    loadNetworkSessions();
                    Alert report = new Alert(Alert.AlertType.INFORMATION);
                    report.setTitle("Kết quả Kiểm thử DoS Flooding");
                    report.setHeaderText("Đã bắn " + totalSent + " requests liên tiếp tới TCP Server!");
                    report.setContentText(
                            "✓ Số request xử lý thành công: " + finalPassed + "\n" +
                            "🛡️ Số request bị chặn bởi DoS Defense: " + finalBlocked + "\n\n" +
                            (finalBlocked > 0
                                    ? "=> Hệ thống phòng vệ DoS trên Server đã phát hiện và chặn spam thành công!\nThông điệp từ Server: " + alertDetails
                                    : "=> Toàn bộ requests được thông qua (Do cơ chế phòng thủ đang tắt hoặc ngưỡng giới hạn cao).")
                    );
                    report.showAndWait();
                });
            }, "DoS-Test-Thread").start();
        }
    }

    private void loadDashboardData() {
        try {
            Response respStats = socketClient.sendRequest(new Request("GET_STATS", null));
            if ("SUCCESS".equals(respStats.getStatus())) {
                Map<?, ?> stats = (Map<?, ?>) respStats.getData();
                lblStatTotalBooks.setText(String.valueOf(stats.get("totalBooks")));
                lblStatAvailableBooks.setText(String.valueOf(stats.get("availableBooks")));
                lblStatTotalReaders.setText(String.valueOf(stats.get("totalReaders")));
                lblStatActiveBorrowings.setText(String.valueOf(stats.get("activeBorrowings")));

                // Load Category Distribution PieChart
                Object catDistObj = stats.get("categoryDistribution");
                if (catDistObj instanceof Map && chartCategory != null) {
                    Map<?, ?> catDist = (Map<?, ?>) catDistObj;
                    ObservableList<PieChart.Data> pieData = FXCollections.observableArrayList();
                    int count = 0;
                    int otherCount = 0;
                    for (Map.Entry<?, ?> entry : catDist.entrySet()) {
                        String name = String.valueOf(entry.getKey());
                        int val = ((Number) entry.getValue()).intValue();
                        if (count < 5) {
                            pieData.add(new PieChart.Data(name + " (" + val + ")", val));
                        } else {
                            otherCount += val;
                        }
                        count++;
                    }
                    if (otherCount > 0) {
                        pieData.add(new PieChart.Data("Khác (" + otherCount + ")", otherCount));
                    }
                    chartCategory.setData(pieData);
                    chartCategory.setLabelsVisible(false);
                    for (PieChart.Data data : pieData) {
                        String tipText = data.getName() + ": " + (int) data.getPieValue() + " cuốn";
                        if (data.getNode() != null) {
                            Tooltip.install(data.getNode(), new Tooltip(tipText));
                        }
                        data.nodeProperty().addListener((obs, oldN, newN) -> {
                            if (newN != null) {
                                Tooltip.install(newN, new Tooltip(tipText));
                            }
                        });
                    }
                }

                // Load Top Borrowed Books BarChart
                Object topBooksObj = stats.get("topBorrowedBooks");
                if (topBooksObj instanceof Map && chartTopBooks != null) {
                    Map<?, ?> topBooks = (Map<?, ?>) topBooksObj;
                    chartTopBooks.getData().clear();
                    XYChart.Series<String, Number> series = new XYChart.Series<>();
                    series.setName("Lượt mượn");
                    for (Map.Entry<?, ?> entry : topBooks.entrySet()) {
                        String title = String.valueOf(entry.getKey());
                        String shortTitle = title.length() > 14 ? title.substring(0, 12) + "..." : title;
                        int val = ((Number) entry.getValue()).intValue();
                        XYChart.Data<String, Number> item = new XYChart.Data<>(shortTitle, val);
                        series.getData().add(item);
                    }
                    chartTopBooks.getData().add(series);
                    for (XYChart.Data<String, Number> item : series.getData()) {
                        String fullTitle = item.getXValue();
                        String tipText = fullTitle + ": " + item.getYValue() + " lượt mượn";
                        if (item.getNode() != null) {
                            Tooltip.install(item.getNode(), new Tooltip(tipText));
                        }
                        item.nodeProperty().addListener((obs, oldN, newN) -> {
                            if (newN != null) {
                                Tooltip.install(newN, new Tooltip(tipText));
                            }
                        });
                    }
                }
            }

            boolean isInternal = currentUser != null &&
                    ("ADMIN".equalsIgnoreCase(currentUser.getRole()) || "STAFF".equalsIgnoreCase(currentUser.getRole()));
            Response respBorrowings;
            if (isInternal) {
                respBorrowings = socketClient.sendRequest(new Request("GET_BORROWINGS", null));
            } else {
                Map<String, Object> myReq = new HashMap<>();
                myReq.put("userId", currentUser != null ? currentUser.getUserId() : 0);
                myReq.put("username", currentUser != null ? currentUser.getUsername() : "");
                myReq.put("fullName", currentUser != null ? currentUser.getFullName() : "");
                respBorrowings = socketClient.sendRequest(new Request("GET_MY_BORROWINGS", myReq));
            }
            if ("SUCCESS".equals(respBorrowings.getStatus())) {
                List<Borrowing> list = socketClient.convertData(respBorrowings.getData(), new TypeReference<List<Borrowing>>() {});
                tblDashboardBorrowings.setItems(FXCollections.observableArrayList(list));
            }
        } catch (IOException e) {
            showAlert("Lỗi truyền tin Socket", e.getMessage());
        }
    }

    private void loadBooksData() {
        try {
            Response resp = socketClient.sendRequest(new Request("GET_BOOKS", null));
            if ("SUCCESS".equals(resp.getStatus())) {
                List<Book> list = socketClient.convertData(resp.getData(), new TypeReference<List<Book>>() {});
                allBooksList = list;
                tblBooks.setItems(FXCollections.observableArrayList(list));
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handleSearchBook() {
        String keyword = txtSearchBook.getText().trim();
        try {
            Response resp = socketClient.sendRequest(new Request("SEARCH_BOOKS", keyword));
            if ("SUCCESS".equals(resp.getStatus())) {
                List<Book> list = socketClient.convertData(resp.getData(), new TypeReference<List<Book>>() {});
                tblBooks.setItems(FXCollections.observableArrayList(list));
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handleAddBook() {
        Book b = getBookFromForm();
        if (b == null) return;
        try {
            Response resp = socketClient.sendRequest(new Request("ADD_BOOK", b));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", "Đã thêm mới sách!");
                clearBookForm();
                loadBooksData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi mạng", e.getMessage());
        }
    }

    @FXML
    public void handleUpdateBook() {
        if (selectedBook == null) {
            showAlert("Thông báo", "Vui lòng chọn sách cần sửa từ danh sách.");
            return;
        }
        Book b = getBookFromForm();
        if (b == null) return;
        b.setBookId(selectedBook.getBookId());
        try {
            Response resp = socketClient.sendRequest(new Request("UPDATE_BOOK", b));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", "Cập nhật thông tin sách thành công!");
                clearBookForm();
                loadBooksData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi mạng", e.getMessage());
        }
    }

    @FXML
    public void handleDeleteBook() {
        if (selectedBook == null) {
            showAlert("Thông báo", "Vui lòng chọn sách cần xóa.");
            return;
        }
        try {
            Response resp = socketClient.sendRequest(new Request("DELETE_BOOK", selectedBook.getBookId()));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", "Đã xóa sách!");
                clearBookForm();
                loadBooksData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi mạng", e.getMessage());
        }
    }

    private Book getBookFromForm() {
        String title = txtBookTitle.getText().trim();
        String author = txtBookAuthor.getText().trim();
        String publisher = txtBookPublisher.getText().trim();
        String yearStr = txtBookYear.getText().trim();
        String qtyStr = txtBookQuantity.getText().trim();
        String isbn = txtBookIsbn.getText().trim();

        if (title.isEmpty() || author.isEmpty()) {
            showAlert("Cảnh báo", "Tên sách và tác giả không được trống.");
            return null;
        }

        int year = 2023;
        int qty = 1;
        try {
            if (!yearStr.isEmpty()) year = Integer.parseInt(yearStr);
            if (!qtyStr.isEmpty()) qty = Integer.parseInt(qtyStr);
        } catch (NumberFormatException e) {
            showAlert("Cảnh báo", "Năm và số lượng phải là số nguyên.");
            return null;
        }

        Book b = new Book();
        b.setTitle(title);
        b.setAuthor(author);
        b.setPublisher(publisher);
        b.setPublishYear(year);
        b.setQuantity(qty);
        b.setAvailableQuantity(qty);
        b.setIsbn(isbn);
        b.setCategoryId(1); // Default category
        return b;
    }

    private void clearBookForm() {
        selectedBook = null;
        txtBookTitle.clear();
        txtBookAuthor.clear();
        txtBookPublisher.clear();
        txtBookYear.clear();
        txtBookQuantity.clear();
        txtBookIsbn.clear();
        if (imgBookCoverPreview != null) imgBookCoverPreview.setImage(null);
        if (boxCoverPlaceholder != null) boxCoverPlaceholder.setVisible(true);
        if (lblSelectedCoverTitle != null) lblSelectedCoverTitle.setText("Chưa chọn đầu sách");
        if (lblBookAssetStatus != null) lblBookAssetStatus.setText("Chọn sách để tải ảnh bìa & E-Book qua Socket");
    }

    // ==========================================
    // TCP SOCKET CHUNKED FILE TRANSFER (COVER / EBOOK)
    // ==========================================

    private void loadSelectedBookAssets(int bookId) {
        if (imgBookCoverPreview != null) {
            Image cached = coverImageCache.get(bookId);
            imgBookCoverPreview.setImage(cached);
            if (boxCoverPlaceholder != null) {
                boxCoverPlaceholder.setVisible(cached == null);
            }
        }
        if (lblBookAssetStatus != null) {
            lblBookAssetStatus.setText("Đang kiểm tra kho tài nguyên sách #" + bookId + "...");
        }
        new Thread(() -> {
            try {
                Response resp = socketClient.sendRequest(new Request("GET_BOOK_ASSETS_INFO", bookId));
                if ("SUCCESS".equals(resp.getStatus()) && resp.getData() instanceof Map) {
                    Map<?, ?> info = (Map<?, ?>) resp.getData();
                    boolean hasCover = Boolean.TRUE.equals(info.get("hasCover"));
                    boolean hasEbook = Boolean.TRUE.equals(info.get("hasEbook"));
                    long ebookSize = info.get("ebookSize") instanceof Number ? ((Number) info.get("ebookSize")).longValue() : 0L;
                    String ebookName = info.get("ebookFileName") != null ? info.get("ebookFileName").toString() : "";

                    StringBuilder statusText = new StringBuilder();
                    statusText.append(hasCover ? "🎨 Có ảnh bìa PNG" : "🎨 Chưa có ảnh bìa");
                    statusText.append("\n");
                    if (hasEbook) {
                        statusText.append(String.format("📄 E-Book: %s (%.1f KB)",
                                ebookName.isEmpty() ? "PDF" : (ebookName.length() > 24 ? ebookName.substring(0, 22) + "..." : ebookName),
                                Math.max(0.1, ebookSize / 1024.0)));
                    } else {
                        statusText.append("📄 Chưa có E-Book PDF");
                    }

                    Platform.runLater(() -> {
                        if (selectedBook != null && selectedBook.getBookId() == bookId && lblBookAssetStatus != null) {
                            lblBookAssetStatus.setText(statusText.toString());
                        }
                        if (!hasCover && selectedBook != null && selectedBook.getBookId() == bookId && boxCoverPlaceholder != null) {
                            boxCoverPlaceholder.setVisible(true);
                        }
                    });

                    if (hasCover && !coverImageCache.containsKey(bookId)) {
                        byte[] coverBytes = downloadBytesSilentlyOverSocket(bookId, "COVER");
                        if (coverBytes != null && coverBytes.length > 0) {
                            Image img = new Image(new ByteArrayInputStream(coverBytes));
                            coverImageCache.put(bookId, img);
                            Platform.runLater(() -> {
                                if (selectedBook != null && selectedBook.getBookId() == bookId && imgBookCoverPreview != null) {
                                    imgBookCoverPreview.setImage(img);
                                    if (boxCoverPlaceholder != null) boxCoverPlaceholder.setVisible(false);
                                }
                            });
                        }
                    } else if (hasCover && coverImageCache.containsKey(bookId)) {
                        Platform.runLater(() -> {
                            if (selectedBook != null && selectedBook.getBookId() == bookId && boxCoverPlaceholder != null) {
                                boxCoverPlaceholder.setVisible(false);
                            }
                        });
                    }
                }
            } catch (Exception ignored) {
                Platform.runLater(() -> {
                    if (lblBookAssetStatus != null) lblBookAssetStatus.setText("Không thể kiểm tra tệp đính kèm.");
                });
            }
        }, "BookAssetLoader-" + bookId).start();
    }

    private byte[] downloadBytesSilentlyOverSocket(int bookId, String assetType) {
        try {
            Map<String, Object> initReq = new HashMap<>();
            initReq.put("bookId", bookId);
            initReq.put("assetType", assetType);
            Response initResp = socketClient.sendRequest(new Request("DOWNLOAD_FILE_INIT", initReq));
            if (!"SUCCESS".equals(initResp.getStatus()) || !(initResp.getData() instanceof Map)) {
                return null;
            }
            Map<?, ?> meta = (Map<?, ?>) initResp.getData();
            String transferId = meta.get("transferId").toString();
            int totalChunks = Integer.parseInt(meta.get("totalChunks").toString());

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            for (int i = 0; i < totalChunks; i++) {
                Map<String, Object> chunkReq = new HashMap<>();
                chunkReq.put("transferId", transferId);
                chunkReq.put("chunkIndex", i);
                Response chunkResp = socketClient.sendRequest(new Request("DOWNLOAD_FILE_CHUNK", chunkReq));
                if (!"SUCCESS".equals(chunkResp.getStatus()) || !(chunkResp.getData() instanceof Map)) {
                    return null;
                }
                Map<?, ?> chunkData = (Map<?, ?>) chunkResp.getData();
                byte[] decoded = Base64.getDecoder().decode(chunkData.get("dataBase64").toString());
                baos.write(decoded);
            }
            return baos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    @FXML
    public void handlePreviewBookCover() {
        if (selectedBook == null) {
            showAlert("Thông báo", "Vui lòng chọn một cuốn sách từ danh sách trước.");
            return;
        }
        Image coverImg = coverImageCache.get(selectedBook.getBookId());
        if (coverImg == null && imgBookCoverPreview != null) {
            coverImg = imgBookCoverPreview.getImage();
        }
        if (coverImg == null) {
            showAlert("Ảnh bìa sách", "Đầu sách #" + selectedBook.getBookId() + " hiện chưa tải xong hoặc chưa có ảnh bìa.");
            return;
        }

        Dialog<Void> dlg = new Dialog<>();
        dlg.setTitle("Ảnh Bìa Sách - #" + selectedBook.getBookId());
        dlg.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        ImageView largeView = new ImageView(coverImg);
        largeView.setFitWidth(280);
        largeView.setFitHeight(392);
        largeView.setPreserveRatio(true);

        StackPane imgFrame = new StackPane(largeView);
        imgFrame.setStyle("-fx-background-color: #0f172a; -fx-padding: 6; -fx-background-radius: 10; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.25), 14, 0, 0, 4);");

        VBox metaBox = new VBox(8);
        metaBox.setPrefWidth(250);
        metaBox.setAlignment(Pos.TOP_LEFT);
        Label lblTitle = new Label(selectedBook.getTitle());
        lblTitle.setWrapText(true);
        lblTitle.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #0f172a;");

        Label lblAuthor = new Label("✍ Tác giả: " + (selectedBook.getAuthor() != null ? selectedBook.getAuthor() : "N/A"));
        lblAuthor.setWrapText(true);
        Label lblCat = new Label("🏷 Thể loại: " + (selectedBook.getCategoryName() != null ? selectedBook.getCategoryName() : "N/A"));
        lblCat.setWrapText(true);
        Label lblPub = new Label("🏢 NXB: " + (selectedBook.getPublisher() != null ? selectedBook.getPublisher() : "N/A")
                + (selectedBook.getPublishYear() > 0 ? " (" + selectedBook.getPublishYear() + ")" : ""));
        lblPub.setWrapText(true);
        Label lblIsbn = new Label("🔖 ISBN: " + (selectedBook.getIsbn() != null ? selectedBook.getIsbn() : "N/A"));
        Label lblStock = new Label(String.format("📦 Kho khả dụng: %d / %d cuốn", selectedBook.getAvailableQuantity(), selectedBook.getQuantity()));
        lblStock.setStyle("-fx-font-weight: bold; -fx-text-fill: #15803d;");

        metaBox.getChildren().addAll(lblTitle, new Separator(), lblAuthor, lblCat, lblPub, lblIsbn, lblStock);

        HBox content = new HBox(18, imgFrame, metaBox);
        content.setPadding(new Insets(14));
        content.setAlignment(Pos.CENTER_LEFT);
        dlg.getDialogPane().setContent(content);
        dlg.showAndWait();
    }

    @FXML
    public void handleUploadBookCover() {
        if (selectedBook == null) {
            showAlert("Thông báo", "Vui lòng chọn một cuốn sách trong bảng trước khi tải lên ảnh bìa.");
            return;
        }
        startFileUpload(selectedBook.getBookId(), "COVER", "Chọn ảnh bìa cho sách #" + selectedBook.getBookId(),
                "Hình ảnh (*.png, *.jpg, *.jpeg)", "*.png", "*.jpg", "*.jpeg");
    }

    @FXML
    public void handleUploadBookEbook() {
        if (selectedBook == null) {
            showAlert("Thông báo", "Vui lòng chọn một cuốn sách trong bảng trước khi tải lên E-Book.");
            return;
        }
        startFileUpload(selectedBook.getBookId(), "EBOOK", "Chọn tệp E-Book (PDF/TXT) cho sách #" + selectedBook.getBookId(),
                "Tài liệu E-Book (*.pdf, *.txt)", "*.pdf", "*.txt");
    }

    @FXML
    public void handleDownloadBookEbook() {
        if (selectedBook == null) {
            showAlert("Thông báo", "Vui lòng chọn một cuốn sách trong bảng để tải E-Book PDF.");
            return;
        }
        startEbookDownload(selectedBook.getBookId(), selectedBook.getTitle());
    }

    private void startFileUpload(int bookId, String assetType, String chooserTitle, String extDesc, String... extensions) {
        FileChooser fc = new FileChooser();
        fc.setTitle(chooserTitle);
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter(extDesc, extensions));
        Stage stage = (contentArea != null && contentArea.getScene() != null)
                ? (Stage) contentArea.getScene().getWindow() : null;
        File chosen = fc.showOpenDialog(stage);
        if (chosen == null) return;

        if (chosen.length() <= 0 || chosen.length() > 10L * 1024 * 1024) {
            showAlert("Kích thước không hợp lệ", "Vui lòng chọn tệp có dung lượng từ 1 byte đến tối đa 10 MB.");
            return;
        }

        byte[] fileBytes;
        try {
            fileBytes = Files.readAllBytes(chosen.toPath());
        } catch (IOException e) {
            showAlert("Lỗi đọc tệp", e.getMessage());
            return;
        }

        final int chunkSize = fileBytes.length <= 32 * 1024 ? 4096 : 16384;
        final int totalChunks = Math.max(1, (int) Math.ceil((double) fileBytes.length / chunkSize));

        Dialog<Void> progressDialog = new Dialog<>();
        progressDialog.setTitle("Truyền File Qua TCP Socket");
        progressDialog.setHeaderText("📤 Đang tải lên " + ("COVER".equals(assetType) ? "Ảnh bìa" : "E-Book") + ": " + chosen.getName());
        progressDialog.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);

        ProgressBar progressBar = new ProgressBar(0.0);
        progressBar.setPrefWidth(360);
        Label lblProgress = new Label("Đang khởi tạo phiên TCP Socket...");
        lblProgress.setStyle("-fx-font-size: 12px; -fx-text-fill: #334155;");

        VBox box = new VBox(10, progressBar, lblProgress);
        box.setPadding(new Insets(16));
        progressDialog.getDialogPane().setContent(box);

        final boolean[] cancelled = {false};
        progressDialog.setOnCloseRequest(ev -> cancelled[0] = true);

        new Thread(() -> {
            long startMs = System.currentTimeMillis();
            try {
                Map<String, Object> initReq = new HashMap<>();
                initReq.put("bookId", bookId);
                initReq.put("assetType", assetType);
                initReq.put("fileName", chosen.getName());
                initReq.put("totalSize", fileBytes.length);
                initReq.put("totalChunks", totalChunks);

                Response initResp = socketClient.sendRequest(new Request("UPLOAD_FILE_INIT", initReq));
                if (!"SUCCESS".equals(initResp.getStatus()) || !(initResp.getData() instanceof Map)) {
                    throw new IOException(initResp != null ? initResp.getMessage() : "Không thể khởi tạo upload");
                }
                String transferId = ((Map<?, ?>) initResp.getData()).get("transferId").toString();

                for (int i = 0; i < totalChunks; i++) {
                    if (cancelled[0]) return;
                    int offset = i * chunkSize;
                    int len = Math.min(chunkSize, fileBytes.length - offset);
                    byte[] slice = Arrays.copyOfRange(fileBytes, offset, offset + len);

                    Map<String, Object> chunkReq = new HashMap<>();
                    chunkReq.put("transferId", transferId);
                    chunkReq.put("chunkIndex", i);
                    chunkReq.put("dataBase64", Base64.getEncoder().encodeToString(slice));

                    Response chunkResp = socketClient.sendRequest(new Request("UPLOAD_FILE_CHUNK", chunkReq));
                    if (!"SUCCESS".equals(chunkResp.getStatus())) {
                        throw new IOException(chunkResp != null ? chunkResp.getMessage() : "Lỗi gửi chunk #" + i);
                    }

                    long sentBytes = offset + len;
                    int idx = i;
                    Platform.runLater(() -> updateTransferProgressUi(progressBar, lblProgress, sentBytes, fileBytes.length, startMs, idx + 1, totalChunks, "Đang gửi"));
                }

                Response compResp = socketClient.sendRequest(new Request("UPLOAD_FILE_COMPLETE", transferId));
                if (!"SUCCESS".equals(compResp.getStatus())) {
                    throw new IOException(compResp != null ? compResp.getMessage() : "Lỗi hoàn tất lưu file");
                }

                coverImageCache.remove(bookId);
                Platform.runLater(() -> {
                    progressDialog.close();
                    loadSelectedBookAssets(bookId);
                    showLiveToast("✅ Đã tải lên " + chosen.getName() + " qua TCP Socket (" + totalChunks + " chunks)!");
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    progressDialog.close();
                    if (!cancelled[0]) {
                        showAlert("Lỗi Upload File Socket", e.getMessage());
                    }
                });
            }
        }, "Socket-Upload-Thread").start();

        progressDialog.show();
    }

    private void startEbookDownload(int bookId, String fallbackTitle) {
        new Thread(() -> {
            try {
                Map<String, Object> initReq = new HashMap<>();
                initReq.put("bookId", bookId);
                initReq.put("assetType", "EBOOK");
                Response initResp = socketClient.sendRequest(new Request("DOWNLOAD_FILE_INIT", initReq));
                if (!"SUCCESS".equals(initResp.getStatus()) || !(initResp.getData() instanceof Map)) {
                    String errMsg = initResp != null ? initResp.getMessage() : "Không tìm thấy E-Book";
                    Platform.runLater(() -> showAlert("Chưa có E-Book", errMsg));
                    return;
                }

                Map<?, ?> meta = (Map<?, ?>) initResp.getData();
                String transferId = meta.get("transferId").toString();
                String serverFileName = meta.get("fileName") != null ? meta.get("fileName").toString()
                        : (VietQRUtils.sanitizeAscii(fallbackTitle, 40).replace(" ", "_") + ".pdf");
                long totalSize = Long.parseLong(meta.get("totalSize").toString());
                int totalChunks = Integer.parseInt(meta.get("totalChunks").toString());

                Platform.runLater(() -> {
                    FileChooser fc = new FileChooser();
                    fc.setTitle("Lưu E-Book PDF tải từ Máy chủ Socket");
                    fc.setInitialFileName(serverFileName);
                    fc.getExtensionFilters().addAll(
                            new FileChooser.ExtensionFilter("PDF Documents (*.pdf)", "*.pdf"),
                            new FileChooser.ExtensionFilter("All Files (*.*)", "*.*")
                    );
                    Stage stage = (contentArea != null && contentArea.getScene() != null)
                            ? (Stage) contentArea.getScene().getWindow() : null;
                    File destFile = fc.showSaveDialog(stage);
                    if (destFile == null) return;

                    Dialog<Void> progressDialog = new Dialog<>();
                    progressDialog.setTitle("Đang Tải E-Book Qua TCP Socket");
                    progressDialog.setHeaderText("📥 " + serverFileName + " (" + String.format("%.1f KB", totalSize / 1024.0) + ")");
                    progressDialog.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);

                    ProgressBar progressBar = new ProgressBar(0.0);
                    progressBar.setPrefWidth(360);
                    Label lblProgress = new Label("Đang nhận dữ liệu chunk 0/" + totalChunks + "...");
                    lblProgress.setStyle("-fx-font-size: 12px; -fx-text-fill: #334155;");

                    VBox box = new VBox(10, progressBar, lblProgress);
                    box.setPadding(new Insets(16));
                    progressDialog.getDialogPane().setContent(box);

                    final boolean[] cancelled = {false};
                    progressDialog.setOnCloseRequest(ev -> cancelled[0] = true);

                    new Thread(() -> {
                        long startMs = System.currentTimeMillis();
                        try (FileOutputStream fos = new FileOutputStream(destFile)) {
                            long received = 0;
                            for (int i = 0; i < totalChunks; i++) {
                                if (cancelled[0]) return;
                                Map<String, Object> chunkReq = new HashMap<>();
                                chunkReq.put("transferId", transferId);
                                chunkReq.put("chunkIndex", i);
                                Response chunkResp = socketClient.sendRequest(new Request("DOWNLOAD_FILE_CHUNK", chunkReq));
                                if (!"SUCCESS".equals(chunkResp.getStatus()) || !(chunkResp.getData() instanceof Map)) {
                                    throw new IOException(chunkResp != null ? chunkResp.getMessage() : "Lỗi tải chunk #" + i);
                                }
                                Map<?, ?> chunkData = (Map<?, ?>) chunkResp.getData();
                                byte[] decoded = Base64.getDecoder().decode(chunkData.get("dataBase64").toString());
                                fos.write(decoded);
                                received += decoded.length;

                                long finalRecv = received;
                                int idx = i;
                                Platform.runLater(() -> updateTransferProgressUi(progressBar, lblProgress, finalRecv, totalSize, startMs, idx + 1, totalChunks, "Đang tải"));
                            }

                            Platform.runLater(() -> {
                                progressDialog.close();
                                Alert done = new Alert(Alert.AlertType.CONFIRMATION);
                                done.setTitle("Tải E-Book thành công");
                                done.setHeaderText("✅ Đã tải xong qua TCP Socket (" + totalChunks + " chunks)");
                                done.setContentText("Tệp đã lưu tại:\n" + destFile.getAbsolutePath() + "\n\nBạn có muốn mở đọc ngay không?");
                                ButtonType btnOpen = new ButtonType("📖 Mở đọc ngay");
                                ButtonType btnClose = new ButtonType("Đóng", ButtonBar.ButtonData.CANCEL_CLOSE);
                                done.getButtonTypes().setAll(btnOpen, btnClose);
                                Optional<ButtonType> ans = done.showAndWait();
                                if (ans.isPresent() && ans.get() == btnOpen) {
                                    try {
                                        if (java.awt.Desktop.isDesktopSupported()) {
                                            java.awt.Desktop.getDesktop().open(destFile);
                                        }
                                    } catch (Exception ex) {
                                        showAlert("Không thể mở file", ex.getMessage());
                                    }
                                }
                            });
                        } catch (Exception e) {
                            Platform.runLater(() -> {
                                progressDialog.close();
                                if (!cancelled[0]) {
                                    showAlert("Lỗi tải E-Book", e.getMessage());
                                }
                            });
                        }
                    }, "Socket-Download-Thread").start();

                    progressDialog.show();
                });
            } catch (Exception e) {
                Platform.runLater(() -> showAlert("Lỗi kết nối Socket", e.getMessage()));
            }
        }, "Download-Init-Thread").start();
    }

    private void updateTransferProgressUi(ProgressBar bar, Label lbl, long doneBytes, long totalBytes, long startMs, int chunkNum, int totalChunks, String verb) {
        double pct = totalBytes > 0 ? Math.min(1.0, (double) doneBytes / totalBytes) : 1.0;
        long elapsedMs = Math.max(1, System.currentTimeMillis() - startMs);
        double kbPerSec = (doneBytes / 1024.0) / (elapsedMs / 1000.0);
        bar.setProgress(pct);
        lbl.setText(String.format("%s gói %d/%d  •  %.1f / %.1f KB (%.0f%%)  •  %.0f KB/s",
                verb, chunkNum, totalChunks, doneBytes / 1024.0, totalBytes / 1024.0, pct * 100.0, kbPerSec));
    }

    private void loadReadersData() {
        try {
            Response resp = socketClient.sendRequest(new Request("GET_READERS", null));
            if ("SUCCESS".equals(resp.getStatus())) {
                List<Reader> list = socketClient.convertData(resp.getData(), new TypeReference<List<Reader>>() {});
                allReadersList = list;
                tblReaders.setItems(FXCollections.observableArrayList(list));
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handleAddReader() {
        Reader r = getReaderFromForm();
        if (r == null) return;
        try {
            Response resp = socketClient.sendRequest(new Request("ADD_READER", r));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", "Đã thêm độc giả mới!");
                clearReaderForm();
                loadReadersData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi mạng", e.getMessage());
        }
    }

    @FXML
    public void handleUpdateReader() {
        if (selectedReader == null) {
            showAlert("Thông báo", "Chọn độc giả từ bảng để sửa.");
            return;
        }
        Reader r = getReaderFromForm();
        if (r == null) return;
        r.setReaderId(selectedReader.getReaderId());
        try {
            Response resp = socketClient.sendRequest(new Request("UPDATE_READER", r));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", "Đã cập nhật độc giả!");
                clearReaderForm();
                loadReadersData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi mạng", e.getMessage());
        }
    }

    private Reader getReaderFromForm() {
        String name = txtReaderName.getText().trim();
        String phone = txtReaderPhone.getText().trim();
        String email = txtReaderEmail.getText().trim();
        String address = txtReaderAddress.getText().trim();

        if (name.isEmpty()) {
            showAlert("Cảnh báo", "Họ tên độc giả không được trống.");
            return null;
        }

        Reader r = new Reader();
        r.setFullName(name);
        r.setPhone(phone);
        r.setEmail(email);
        r.setAddress(address);
        r.setCardStatus("ACTIVE");
        return r;
    }

    private void clearReaderForm() {
        selectedReader = null;
        txtReaderName.clear();
        txtReaderPhone.clear();
        txtReaderEmail.clear();
        txtReaderAddress.clear();
    }

    private void loadBorrowingsData() {
        try {
            Response resp = socketClient.sendRequest(new Request("GET_BORROWINGS", null));
            if ("SUCCESS".equals(resp.getStatus())) {
                List<Borrowing> list = socketClient.convertData(resp.getData(), new TypeReference<List<Borrowing>>() {});
                tblBorrowings.setItems(FXCollections.observableArrayList(list));
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handleCreateBorrowing() {
        String rIdStr = txtBorrowReaderId.getText().trim();
        String bIdsStr = txtBorrowBookIds.getText().trim();
        String daysStr = txtBorrowDays.getText().trim();

        if (rIdStr.isEmpty() || bIdsStr.isEmpty()) {
            showAlert("Cảnh báo", "Vui lòng nhập Mã độc giả và Danh sách mã sách.");
            return;
        }

        try {
            int readerId = Integer.parseInt(rIdStr);
            int days = daysStr.isEmpty() ? 14 : Integer.parseInt(daysStr);
            List<Integer> bookIds = new ArrayList<>();
            for (String part : bIdsStr.split(",")) {
                if (!part.trim().isEmpty()) {
                    bookIds.add(Integer.parseInt(part.trim()));
                }
            }

            Map<String, Object> reqData = new HashMap<>();
            reqData.put("readerId", readerId);
            reqData.put("userId", currentUser.getUserId());
            reqData.put("days", days);
            reqData.put("bookIds", bookIds);

            Response resp = socketClient.sendRequest(new Request("BORROW_BOOKS", reqData));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", "Tạo phiếu mượn thành công!");
                txtBorrowReaderId.clear();
                txtBorrowBookIds.clear();
                loadBorrowingsData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (NumberFormatException e) {
            showAlert("Cảnh báo", "Mã độc giả, mã sách và số ngày phải là định dạng số.");
        } catch (IOException e) {
            showAlert("Lỗi mạng", e.getMessage());
        }
    }

    @FXML
    public void handleReturnSelectedBorrowing() {
        Borrowing selected = tblBorrowings.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("Thông báo", "Vui lòng chọn phiếu mượn cần trả.");
            return;
        }

        try {
            Map<String, Object> reqData = new HashMap<>();
            reqData.put("borrowingId", selected.getBorrowingId());

            Response resp = socketClient.sendRequest(new Request("RETURN_BOOKS", reqData));
            if ("SUCCESS".equals(resp.getStatus())) {
                Borrowing returned = socketClient.convertData(resp.getData(), Borrowing.class);
                if (returned != null && returned.getFineAmount() > 0) {
                    showAlert("Thông báo phạt quá hạn", "Trả sách thành công! Độc giả bị phạt " +
                            String.format("%,.0f VNĐ", returned.getFineAmount()) + " do quá hạn nộp sách. Vui lòng kiểm tra tab Tiền phạt.");
                } else {
                    showAlert("Thành công", "Xử lý trả sách thành công!");
                }
                loadBorrowingsData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi mạng", e.getMessage());
        }
    }

    @FXML
    public void handleRenewSelectedBorrowing() {
        Borrowing selected = tblBorrowings.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("Thông báo", "Vui lòng chọn phiếu mượn cần gia hạn.");
            return;
        }

        if (!"BORROWED".equals(selected.getStatus())) {
            showAlert("Cảnh báo", "Chỉ có thể gia hạn phiếu mượn đang trong trạng thái 'Đang mượn' (BORROWED).");
            return;
        }

        try {
            Map<String, Object> reqData = new HashMap<>();
            reqData.put("borrowingId", selected.getBorrowingId());
            reqData.put("extraDays", 7);

            Response resp = socketClient.sendRequest(new Request("RENEW_BORROWING", reqData));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", resp.getMessage());
                loadBorrowingsData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi mạng", e.getMessage());
        }
    }

    @FXML
    public void handleShowBookQrCode() {
        if (selectedBook == null) {
            showAlert("Thông báo", "Vui lòng chọn một cuốn sách từ bảng để xem mã QR!");
            return;
        }

        String qrPayload = "BOOK:" + selectedBook.getBookId() + ":" + (selectedBook.getIsbn() != null ? selectedBook.getIsbn() : "") + ":" + selectedBook.getTitle();
        Image qrImage = QRCodeUtils.generateQRCode(qrPayload, 220, 220);

        Alert dialog = new Alert(Alert.AlertType.INFORMATION);
        dialog.setTitle("Mã QR Sách Thư Viện");
        dialog.setHeaderText("Mã QR: " + selectedBook.getTitle());

        VBox content = new VBox(10);
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(10));

        if (qrImage != null) {
            ImageView imgView = new ImageView(qrImage);
            imgView.setFitWidth(200);
            imgView.setFitHeight(200);
            content.getChildren().add(imgView);
        }

        Label lblInfo = new Label("• Mã sách (ID): " + selectedBook.getBookId() +
                "\n• ISBN: " + (selectedBook.getIsbn() != null && !selectedBook.getIsbn().isEmpty() ? selectedBook.getIsbn() : "Chưa có") +
                "\n• Tác giả: " + selectedBook.getAuthor() +
                "\n• Khả dụng: " + selectedBook.getAvailableQuantity() + " / " + selectedBook.getQuantity());
        lblInfo.setStyle("-fx-font-size: 13px; -fx-text-fill: #2c3e50;");

        Label lblTip = new Label("💡 Quét mã bằng máy quét hoặc dán vào ô 'Quét nhanh' tại quầy Mượn-Trả.");
        lblTip.setStyle("-fx-font-size: 11px; -fx-text-fill: #7f8c8d; -fx-font-style: italic;");

        content.getChildren().addAll(lblInfo, lblTip);
        dialog.getDialogPane().setContent(content);
        dialog.showAndWait();
    }

    @FXML
    public void handleSelfBorrowBook() {
        Book book = selectedBook != null ? selectedBook : tblBooks.getSelectionModel().getSelectedItem();
        if (book == null) {
            showAlert("Thông báo", "Vui lòng chọn một cuốn sách trong bảng trước khi bấm Mượn sách!");
            return;
        }
        if (book.getAvailableQuantity() <= 0) {
            Alert emptyConfirm = new Alert(Alert.AlertType.CONFIRMATION);
            emptyConfirm.setTitle("Sách tạm hết bản cứng");
            emptyConfirm.setHeaderText("Cuốn '" + book.getTitle() + "' hiện còn 0 bản khả dụng.");
            emptyConfirm.setContentText("Bạn có muốn Đặt trước sách này để được ưu tiên khi có người trả về kho không?");
            Optional<ButtonType> res = emptyConfirm.showAndWait();
            if (res.isPresent() && res.get() == ButtonType.OK) {
                handleSelfReserveBook();
            }
            return;
        }

        Dialog<Integer> dlg = new Dialog<>();
        dlg.setTitle("Đăng Ký Mượn Sách");
        dlg.setHeaderText("📚 Xác nhận mượn sách: " + book.getTitle());
        ButtonType borrowBtn = new ButtonType("✅ Xác nhận Mượn", ButtonBar.ButtonData.OK_DONE);
        dlg.getDialogPane().getButtonTypes().addAll(borrowBtn, ButtonType.CANCEL);

        VBox content = new VBox(10);
        content.setPadding(new Insets(12));
        content.setPrefWidth(390);

        Label lblAuthor = new Label("✍ Tác giả: " + book.getAuthor() + "   •   Còn lại: " + book.getAvailableQuantity() + " cuốn");
        lblAuthor.setWrapText(true);

        ComboBox<String> cbDays = new ComboBox<>(FXCollections.observableArrayList(
                "7 ngày (1 tuần)", "14 ngày (2 tuần - Mặc định)", "30 ngày (1 tháng)"
        ));
        cbDays.getSelectionModel().select(1);
        cbDays.setMaxWidth(Double.MAX_VALUE);

        Label lblNote = new Label("💡 Mượn sách miễn phí! Quá hạn sẽ tính phí 5.000 VNĐ/ngày (có thể gia hạn online tại 'Sách Của Tôi').");
        lblNote.setWrapText(true);
        lblNote.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #64748b;");

        content.getChildren().addAll(lblAuthor, new Label("Thời hạn mượn:"), cbDays, lblNote);
        dlg.getDialogPane().setContent(content);
        dlg.setResultConverter(btn -> {
            if (btn == borrowBtn) {
                int idx = cbDays.getSelectionModel().getSelectedIndex();
                return idx == 0 ? 7 : (idx == 2 ? 30 : 14);
            }
            return null;
        });

        Optional<Integer> daysOpt = dlg.showAndWait();
        if (daysOpt.isEmpty()) return;

        try {
            Map<String, Object> req = new HashMap<>();
            req.put("bookId", book.getBookId());
            req.put("days", daysOpt.get());
            Response resp = socketClient.sendRequest(new Request("SELF_BORROW_BOOK", req));
            if ("SUCCESS".equals(resp.getStatus())) {
                loadBooksData();
                showLiveToast("📚 " + resp.getMessage());

                Alert okDlg = new Alert(Alert.AlertType.CONFIRMATION);
                okDlg.setTitle("Mượn sách thành công");
                okDlg.setHeaderText(resp.getMessage());
                okDlg.setContentText("Bạn có muốn chuyển ngay sang tab '📚 Sách Của Tôi' để xem phiếu mượn vừa tạo không?");
                Optional<ButtonType> go = okDlg.showAndWait();
                if (go.isPresent() && go.get() == ButtonType.OK) {
                    showMyBorrowings();
                }
            } else {
                showAlert("Không thể mượn sách", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối Socket", e.getMessage());
        }
    }

    @FXML
    public void handleSelfReserveBook() {
        Book book = selectedBook != null ? selectedBook : tblBooks.getSelectionModel().getSelectedItem();
        if (book == null) {
            showAlert("Thông báo", "Vui lòng chọn một cuốn sách trong bảng trước khi đặt trước!");
            return;
        }
        TextInputDialog noteDlg = new TextInputDialog("Hẹn tới thư viện nhận sách sớm");
        noteDlg.setTitle("Đặt Trước Sách");
        noteDlg.setHeaderText("📌 Đặt trước cuốn: " + book.getTitle() + " (Mã #" + book.getBookId() + ")");
        noteDlg.setContentText("Ghi chú cho thủ thư:");
        Optional<String> noteOpt = noteDlg.showAndWait();
        if (noteOpt.isEmpty()) return;

        try {
            Map<String, Object> req = new HashMap<>();
            req.put("bookId", book.getBookId());
            req.put("notes", noteOpt.get().trim());
            Response resp = socketClient.sendRequest(new Request("SELF_RESERVE_BOOK", req));
            if ("SUCCESS".equals(resp.getStatus())) {
                showLiveToast("📌 Đã đặt trước '" + book.getTitle() + "' thành công!");
                showAlert("Đặt trước thành công", "Bạn đã đặt giữ chỗ thành công cho cuốn '" + book.getTitle() + "'.\nKhi có sách về kho, hệ thống sẽ gửi thông báo ưu tiên ngay cho bạn!");
            } else {
                showAlert("Không thể đặt trước", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối Socket", e.getMessage());
        }
    }

    @FXML
    public void handleQuickReserveBook() {
        Book selected = tblBooks.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("Cảnh báo", "Vui lòng chọn một cuốn sách từ bảng trước khi đặt trước!");
            return;
        }
        showReservations();
        if (txtResBookId != null) {
            txtResBookId.setText(String.valueOf(selected.getBookId()));
        }
        if (txtResNotes != null) {
            txtResNotes.setText("Đặt trước cuốn: " + selected.getTitle());
        }
        if (txtResReaderId != null) {
            txtResReaderId.requestFocus();
        }
    }

    @FXML
    public void handleRefreshReservations() {
        loadReservationsData();
    }

    public void loadReservationsData() {
        try {
            Response resp = socketClient.sendRequest(new Request("GET_RESERVATIONS", null));
            if ("SUCCESS".equals(resp.getStatus()) && resp.getData() != null) {
                allReservationsList = socketClient.convertData(resp.getData(), new TypeReference<List<Reservation>>() {});
                if (tblReservations != null) {
                    tblReservations.setItems(FXCollections.observableArrayList(allReservationsList));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @FXML
    public void handleCreateNewReservation() {
        try {
            String readerIdStr = txtResReaderId != null ? txtResReaderId.getText().trim() : "";
            String bookIdStr = txtResBookId != null ? txtResBookId.getText().trim() : "";
            String notes = txtResNotes != null ? txtResNotes.getText().trim() : "";

            if (readerIdStr.isEmpty() || bookIdStr.isEmpty()) {
                showAlert("Cảnh báo", "Vui lòng nhập Mã độc giả và Mã sách!");
                return;
            }

            int readerId = Integer.parseInt(readerIdStr);
            int bookId = Integer.parseInt(bookIdStr);

            Map<String, Object> reqData = new HashMap<>();
            reqData.put("readerId", readerId);
            reqData.put("bookId", bookId);
            reqData.put("notes", notes);

            Response resp = socketClient.sendRequest(new Request("CREATE_RESERVATION", reqData));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", "Đã tạo phiếu đặt trước sách thành công!");
                if (txtResReaderId != null) txtResReaderId.clear();
                if (txtResBookId != null) txtResBookId.clear();
                if (txtResNotes != null) txtResNotes.clear();
                loadReservationsData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (NumberFormatException e) {
            showAlert("Lỗi", "Mã độc giả và Mã sách phải là số nguyên!");
        } catch (Exception e) {
            showAlert("Lỗi", "Lỗi kết nối: " + e.getMessage());
        }
    }

    @FXML
    public void handleFulfillSelectedReservation() {
        if (tblReservations == null) return;
        Reservation selected = tblReservations.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("Cảnh báo", "Vui lòng chọn phiếu đặt trước cần hoàn tất nhận sách!");
            return;
        }
        if ("FULFILLED".equalsIgnoreCase(selected.getStatus())) {
            showAlert("Thông báo", "Phiếu đặt trước này đã hoàn tất nhận sách trước đó!");
            return;
        }
        if ("CANCELLED".equalsIgnoreCase(selected.getStatus())) {
            showAlert("Thông báo", "Phiếu đặt trước này đã bị hủy!");
            return;
        }

        try {
            Response resp = socketClient.sendRequest(new Request("FULFILL_RESERVATION", selected.getReservationId()));
            if ("SUCCESS".equals(resp.getStatus())) {
                showAlert("Thành công", "Đã xác nhận hoàn tất nhận sách cho phiếu #" + selected.getReservationId());
                loadReservationsData();
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (Exception e) {
            showAlert("Lỗi", "Lỗi gửi yêu cầu: " + e.getMessage());
        }
    }

    @FXML
    public void handleCancelSelectedReservation() {
        if (tblReservations == null) return;
        Reservation selected = tblReservations.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("Cảnh báo", "Vui lòng chọn phiếu đặt trước muốn hủy!");
            return;
        }
        if ("CANCELLED".equalsIgnoreCase(selected.getStatus())) {
            showAlert("Thông báo", "Phiếu đặt trước này đã bị hủy trước đó!");
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Bạn có chắc chắn muốn hủy phiếu đặt trước #" + selected.getReservationId() + " (" + selected.getBookTitle() + ")?", ButtonType.YES, ButtonType.NO);
        confirm.setHeaderText(null);
        Optional<ButtonType> opt = confirm.showAndWait();
        if (opt.isPresent() && opt.get() == ButtonType.YES) {
            try {
                Response resp = socketClient.sendRequest(new Request("CANCEL_RESERVATION", selected.getReservationId()));
                if ("SUCCESS".equals(resp.getStatus())) {
                    showAlert("Thành công", "Đã hủy phiếu đặt trước #" + selected.getReservationId());
                    loadReservationsData();
                } else {
                    showAlert("Lỗi", resp.getMessage());
                }
            } catch (Exception e) {
                showAlert("Lỗi", "Lỗi gửi yêu cầu: " + e.getMessage());
            }
        }
    }

    @FXML
    public void handleShowReaderQrCard() {
        if (selectedReader == null) {
            showAlert("Thông báo", "Vui lòng chọn một độc giả từ bảng để xem thẻ QR!");
            return;
        }

        String qrPayload = "READER:" + selectedReader.getReaderId() + ":" + selectedReader.getFullName();
        Image qrImage = QRCodeUtils.generateQRCode(qrPayload, 200, 200);

        Alert dialog = new Alert(Alert.AlertType.INFORMATION);
        dialog.setTitle("Thẻ Độc Giả Điện Tử");
        dialog.setHeaderText("THẺ ĐỘC GIẢ THƯ VIỆN #" + selectedReader.getReaderId());

        VBox card = new VBox(10);
        card.setAlignment(Pos.CENTER);
        card.setPadding(new Insets(15));
        card.setStyle("-fx-background-color: #f8fafc; -fx-border-color: #cbd5e1; -fx-border-radius: 8px; -fx-background-radius: 8px;");

        if (qrImage != null) {
            ImageView imgView = new ImageView(qrImage);
            imgView.setFitWidth(180);
            imgView.setFitHeight(180);
            card.getChildren().add(imgView);
        }

        Label lblName = new Label("👤 " + selectedReader.getFullName());
        lblName.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #1e3c72;");

        Label lblDetails = new Label("• Mã độc giả: " + selectedReader.getReaderId() +
                "\n• Điện thoại: " + selectedReader.getPhone() +
                "\n• Email: " + selectedReader.getEmail() +
                "\n• Trạng thái thẻ: " + selectedReader.getCardStatus());
        lblDetails.setStyle("-fx-font-size: 12px; -fx-text-fill: #334155;");

        card.getChildren().addAll(lblName, lblDetails);
        dialog.getDialogPane().setContent(card);
        dialog.showAndWait();
    }

    @FXML
    public void handleQuickScan() {
        if (txtQuickScan == null) return;
        String raw = txtQuickScan.getText().trim();
        if (raw.isEmpty()) return;

        txtQuickScan.clear();

        // 1. Check if raw is a READER QR: "READER:<id>:<name>"
        if (raw.toUpperCase().startsWith("READER:")) {
            String[] parts = raw.split(":");
            if (parts.length >= 2) {
                String rId = parts[1].trim();
                txtBorrowReaderId.setText(rId);
                showLiveToast("⚡ Đã quét Thẻ Độc giả #" + rId + (parts.length >= 3 ? " (" + parts[2] + ")" : ""));
                return;
            }
        }

        // 2. Check if raw is a BOOK QR: "BOOK:<id>:<isbn>:<title>"
        if (raw.toUpperCase().startsWith("BOOK:")) {
            String[] parts = raw.split(":");
            if (parts.length >= 2) {
                String bId = parts[1].trim();
                appendBookIdToBorrowList(bId);
                showLiveToast("⚡ Đã quét Sách #" + bId + (parts.length >= 4 ? " (" + parts[3] + ")" : ""));
                return;
            }
        }

        // 3. Numeric ID check: match Book ID first, then Reader ID
        try {
            int numericId = Integer.parseInt(raw);
            Book matchedBook = allBooksList.stream().filter(b -> b.getBookId() == numericId).findFirst().orElse(null);
            if (matchedBook != null) {
                appendBookIdToBorrowList(String.valueOf(matchedBook.getBookId()));
                showLiveToast("⚡ Đã tìm thấy sách: " + matchedBook.getTitle());
                return;
            }

            Reader matchedReader = allReadersList.stream().filter(r -> r.getReaderId() == numericId).findFirst().orElse(null);
            if (matchedReader != null) {
                txtBorrowReaderId.setText(String.valueOf(matchedReader.getReaderId()));
                showLiveToast("⚡ Đã tìm thấy độc giả: " + matchedReader.getFullName());
                return;
            }
        } catch (NumberFormatException ignored) {}

        // 4. Match by ISBN
        Book bookByIsbn = allBooksList.stream()
                .filter(b -> b.getIsbn() != null && b.getIsbn().equalsIgnoreCase(raw))
                .findFirst().orElse(null);
        if (bookByIsbn != null) {
            appendBookIdToBorrowList(String.valueOf(bookByIsbn.getBookId()));
            showLiveToast("⚡ Đã nhận diện ISBN " + raw + " ➔ " + bookByIsbn.getTitle());
            return;
        }

        showAlert("Không nhận diện được mã", "Không tìm thấy Sách hoặc Độc giả tương ứng với mã:\n" + raw);
    }

    private void appendBookIdToBorrowList(String bookId) {
        String current = txtBorrowBookIds.getText().trim();
        if (current.isEmpty()) {
            txtBorrowBookIds.setText(bookId);
        } else {
            List<String> ids = new ArrayList<>(Arrays.asList(current.split("\\s*,\\s*")));
            if (!ids.contains(bookId)) {
                ids.add(bookId);
                txtBorrowBookIds.setText(String.join(",", ids));
            }
        }
    }

    @FXML
    public void handleRefreshFines() {
        loadFinesData();
    }

    private void loadFinesData() {
        try {
            Response resp = socketClient.sendRequest(new Request("GET_FINES", null));
            if ("SUCCESS".equals(resp.getStatus())) {
                List<Fine> list = socketClient.convertData(resp.getData(), new TypeReference<List<Fine>>() {});
                tblFines.setItems(FXCollections.observableArrayList(list));
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handlePaySelectedFine() {
        Fine selected = tblFines.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("Thông báo", "Vui lòng chọn phiếu phạt cần thu tiền.");
            return;
        }

        if ("PAID".equals(selected.getStatus())) {
            showAlert("Thông báo", "Phiếu phạt #" + selected.getFineId() + " đã được thanh toán trước đó.");
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Xác nhận thu tiền");
        confirm.setHeaderText("Thu tiền phạt #" + selected.getFineId());
        confirm.setContentText("Xác nhận thu số tiền: " + String.format("%,.0f VNĐ", selected.getAmount()) +
                "\nĐộc giả: " + selected.getReaderName() +
                "\nLý do: " + selected.getReason());
        Optional<ButtonType> result = confirm.showAndWait();

        if (result.isPresent() && result.get() == ButtonType.OK) {
            try {
                Response resp = socketClient.sendRequest(new Request("PAY_FINE", selected.getFineId()));
                if ("SUCCESS".equals(resp.getStatus())) {
                    showAlert("Thành công", "Đã thu tiền phạt thành công!");
                    loadFinesData();
                } else {
                    showAlert("Lỗi", resp.getMessage());
                }
            } catch (IOException e) {
                showAlert("Lỗi mạng", e.getMessage());
            }
        }
    }

    @FXML
    public void handlePayFineWithQr() {
        Fine selected = tblFines.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("Thông báo", "Vui lòng chọn một phiếu phạt cần thanh toán QR.");
            return;
        }
        if ("PAID".equalsIgnoreCase(selected.getStatus())) {
            showAlert("Thông báo", "Phiếu phạt #" + selected.getFineId() + " đã được thanh toán trước đó.");
            return;
        }
        Map<String, Object> reqData = new HashMap<>();
        reqData.put("fineId", selected.getFineId());
        requestAndOpenQrPayment(reqData);
    }

    private void requestAndOpenQrPayment(Map<String, Object> reqData) {
        try {
            Response resp = socketClient.sendRequest(new Request("CREATE_QR_PAYMENT", reqData));
            if ("SUCCESS".equals(resp.getStatus()) && resp.getData() != null) {
                Map<String, Object> paymentData = socketClient.convertData(
                        resp.getData(),
                        new TypeReference<Map<String, Object>>() {}
                );
                openQrPaymentDialog(paymentData);
            } else {
                showAlert("Không thể tạo mã QR", resp != null ? resp.getMessage() : "Lỗi không xác định");
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối Socket", e.getMessage());
        }
    }

    private void openQrPaymentDialog(Map<String, Object> paymentData) {
        int fineId = Integer.parseInt(paymentData.get("fineId").toString());
        double amount = Double.parseDouble(paymentData.get("amount").toString());
        String readerName = String.valueOf(paymentData.getOrDefault("readerName", "Độc giả"));
        String reason = String.valueOf(paymentData.getOrDefault("reason", ""));
        String txRef = String.valueOf(paymentData.getOrDefault("txRef", ""));
        String bankName = String.valueOf(paymentData.getOrDefault("bankName", "Ngân hàng"));
        String accountNo = String.valueOf(paymentData.getOrDefault("accountNo", ""));
        String accountName = String.valueOf(paymentData.getOrDefault("accountName", ""));
        String transferContent = String.valueOf(paymentData.getOrDefault("transferContent", "SMARTLIB PHAT " + fineId));
        String vietQrPayload = String.valueOf(paymentData.getOrDefault("vietQrPayload", ""));
        String mobilePayPath = String.valueOf(paymentData.getOrDefault("mobilePayPath", "/pay?fineId=" + fineId));
        int httpPort = Integer.parseInt(paymentData.getOrDefault("httpPort", 8080).toString());

        String serverHost = socketClient.getServerHost();
        String lanHost = ("localhost".equalsIgnoreCase(serverHost) || "127.0.0.1".equals(serverHost))
                ? getLocalLanIp() : serverHost;
        String localBrowserHost = ("127.0.0.1".equals(serverHost) || "localhost".equalsIgnoreCase(serverHost))
                ? "localhost" : serverHost;

        String lanMobilePayUrl = "http://" + lanHost + ":" + httpPort + mobilePayPath;
        String localBrowserPayUrl = "http://" + localBrowserHost + ":" + httpPort + mobilePayPath;

        Image qrMobileImage = QRCodeUtils.generateQRCode(lanMobilePayUrl, 230, 230);
        Image qrVietQrImage = QRCodeUtils.generateQRCode(vietQrPayload, 230, 230);

        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("SmartLib QR Pay • Cổng Thanh Toán Mã QR");
        dialog.setHeaderText("Quét mã QR để thanh toán Phiếu phạt #" + fineId);

        VBox root = new VBox(12);
        root.setAlignment(Pos.CENTER);
        root.setPadding(new Insets(14));
        root.setPrefWidth(470);

        // Invoice card
        VBox invoiceBox = new VBox(5);
        invoiceBox.setStyle("-fx-background-color: #f8fafc; -fx-border-color: #cbd5e1; -fx-border-radius: 10; -fx-background-radius: 10; -fx-padding: 12;");
        Label lblAmount = new Label("Số tiền cần thanh toán: " + String.format("%,.0f VNĐ", amount));
        lblAmount.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: #dc2626;");
        Label lblReader = new Label("Độc giả: " + readerName + "   •   Mã GD: " + txRef);
        lblReader.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #1e293b;");
        Label lblReason = new Label("Nội dung: " + reason);
        lblReason.setStyle("-fx-font-size: 12px; -fx-text-fill: #475569;");
        lblReason.setWrapText(true);
        invoiceBox.getChildren().addAll(lblAmount, lblReader, lblReason);

        // Mode switcher
        ToggleGroup modeGroup = new ToggleGroup();
        ToggleButton btnModeMobile = new ToggleButton("📱 QR Thanh toán LAN (Tự đồng bộ)");
        ToggleButton btnModeBank = new ToggleButton("🏦 VietQR Ngân hàng 24/7");
        btnModeMobile.setToggleGroup(modeGroup);
        btnModeBank.setToggleGroup(modeGroup);
        btnModeMobile.setSelected(true);
        btnModeMobile.setStyle("-fx-cursor: hand; -fx-font-weight: bold; -fx-font-size: 12px; -fx-padding: 7 12;");
        btnModeBank.setStyle("-fx-cursor: hand; -fx-font-weight: bold; -fx-font-size: 12px; -fx-padding: 7 12;");

        HBox modeBar = new HBox(8, btnModeMobile, btnModeBank);
        modeBar.setAlignment(Pos.CENTER);

        // QR Image Container
        ImageView qrView = new ImageView(qrMobileImage);
        qrView.setFitWidth(230);
        qrView.setFitHeight(230);

        VBox qrFrame = new VBox(8, qrView);
        qrFrame.setAlignment(Pos.CENTER);
        qrFrame.setStyle("-fx-background-color: white; -fx-padding: 12; -fx-border-color: #e2e8f0; -fx-border-radius: 12; -fx-background-radius: 12;");

        Label lblQrSub = new Label("URL Quét trên điện thoại: " + lanMobilePayUrl);
        lblQrSub.setStyle("-fx-font-size: 11px; -fx-text-fill: #2563eb; -fx-font-weight: bold;");
        lblQrSub.setWrapText(true);

        Label lblQrHint = new Label("💡 Dùng Camera điện thoại hoặc Zalo quét mã trên để mở trang thanh toán di động.");
        lblQrHint.setStyle("-fx-font-size: 11px; -fx-text-fill: #64748b;");
        lblQrHint.setWrapText(true);

        Button btnOpenBrowser = new Button("🌐 Mở trang thanh toán thử trên trình duyệt");
        btnOpenBrowser.getStyleClass().add("btn-secondary");
        btnOpenBrowser.setStyle("-fx-font-size: 12px; -fx-padding: 6 12; -fx-cursor: hand;");
        btnOpenBrowser.setOnAction(ev -> {
            try {
                if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                    java.awt.Desktop.getDesktop().browse(new java.net.URI(localBrowserPayUrl));
                } else {
                    showAlert("Mở trình duyệt", "Truy cập URL sau trên trình duyệt:\n" + localBrowserPayUrl);
                }
            } catch (Exception ex) {
                showAlert("Mở trình duyệt", "Truy cập URL sau trên trình duyệt:\n" + localBrowserPayUrl);
            }
        });

        modeGroup.selectedToggleProperty().addListener((obs, oldT, newT) -> {
            if (newT == null) {
                if (oldT != null) oldT.setSelected(true);
                return;
            }
            if (btnModeMobile.isSelected()) {
                qrView.setImage(qrMobileImage);
                lblQrSub.setText("URL Quét trên điện thoại: " + lanMobilePayUrl);
                lblQrHint.setText("💡 Dùng Camera điện thoại hoặc Zalo quét mã trên để mở trang thanh toán di động.");
                btnOpenBrowser.setVisible(true);
                btnOpenBrowser.setManaged(true);
            } else {
                qrView.setImage(qrVietQrImage);
                lblQrSub.setText(bankName + " • STK: " + accountNo + " (" + accountName + ")");
                lblQrHint.setText("💡 Mở App Ngân hàng (VCB, MB, BIDV, Techcombank, Momo...) quét mã VietQR • Nội dung: " + transferContent);
                btnOpenBrowser.setVisible(false);
                btnOpenBrowser.setManaged(false);
            }
        });

        // Live Payment Status Banner
        Label lblStatusBanner = new Label("⏳ Đang chờ quét mã & xác nhận thanh toán...");
        lblStatusBanner.setMaxWidth(Double.MAX_VALUE);
        lblStatusBanner.setAlignment(Pos.CENTER);
        lblStatusBanner.setStyle("-fx-background-color: #fef3c7; -fx-text-fill: #92400e; -fx-font-weight: bold; -fx-padding: 10; -fx-background-radius: 8; -fx-font-size: 13px;");

        final boolean[] isPaidFlag = {false};

        Button btnManualConfirm = new Button("✅ Xác nhận đã thu tiền");
        btnManualConfirm.getStyleClass().add("btn-success");
        btnManualConfirm.setStyle("-fx-font-size: 13px; -fx-padding: 8 16; -fx-cursor: hand;");
        boolean isInternalForQr = currentUser != null &&
                ("ADMIN".equalsIgnoreCase(currentUser.getRole()) || "STAFF".equalsIgnoreCase(currentUser.getRole()));
        if (!isInternalForQr) {
            btnManualConfirm.setVisible(false);
            btnManualConfirm.setManaged(false);
        }

        Button btnCheckStatus = new Button("🔄 Kiểm tra ngay");
        btnCheckStatus.getStyleClass().add("btn-info");
        btnCheckStatus.setStyle("-fx-font-size: 13px; -fx-padding: 8 14; -fx-cursor: hand;");

        HBox actionBar = new HBox(10, btnCheckStatus, btnManualConfirm);
        actionBar.setAlignment(Pos.CENTER);

        Runnable markUiAsPaid = () -> {
            if (isPaidFlag[0]) return;
            isPaidFlag[0] = true;
            lblAmount.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: #059669;");
            lblStatusBanner.setText("✅ THANH TOÁN QR THÀNH CÔNG! Khoản phạt #" + fineId + " đã chuyển sang PAID.");
            lblStatusBanner.setStyle("-fx-background-color: #dcfce7; -fx-text-fill: #166534; -fx-font-weight: bold; -fx-padding: 10; -fx-background-radius: 8; -fx-font-size: 13px;");
            btnManualConfirm.setDisable(true);
            btnCheckStatus.setDisable(true);
            if (viewFines != null && viewFines.isVisible()) loadFinesData();
            if (viewMyBorrowings != null && viewMyBorrowings.isVisible()) {
                loadMyBorrowingsData();
                loadMyFinesData();
            }
            if (viewDashboard != null && viewDashboard.isVisible()) loadDashboardData();
        };

        Runnable checkFineStatusOnce = () -> {
            if (isPaidFlag[0]) return;
            try {
                Response statusResp = socketClient.sendRequest(new Request("CHECK_FINE_STATUS", fineId));
                if ("SUCCESS".equals(statusResp.getStatus()) && statusResp.getData() instanceof Map) {
                    Map<?, ?> stMap = (Map<?, ?>) statusResp.getData();
                    Object stObj = stMap.get("status");
                    if (stObj != null && "PAID".equalsIgnoreCase(stObj.toString())) {
                        Platform.runLater(markUiAsPaid);
                    }
                }
            } catch (Exception ignored) {}
        };

        btnCheckStatus.setOnAction(ev -> new Thread(checkFineStatusOnce).start());

        btnManualConfirm.setOnAction(ev -> {
            try {
                Map<String, Object> payReq = new HashMap<>();
                payReq.put("fineId", fineId);
                payReq.put("method", btnModeBank.isSelected() ? "VIETQR_BANK" : "QR_MOBILE");
                Response payResp = socketClient.sendRequest(new Request("PAY_FINE", payReq));
                if ("SUCCESS".equals(payResp.getStatus())) {
                    markUiAsPaid.run();
                } else {
                    showAlert("Lỗi thanh toán", payResp.getMessage());
                }
            } catch (IOException ex) {
                showAlert("Lỗi mạng", ex.getMessage());
            }
        });

        // Hook live broadcast listener + gentle 2-second poll while dialog is open
        activeQrPaymentSyncListener = syncText -> new Thread(checkFineStatusOnce).start();

        ScheduledExecutorService qrPoller = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "QRPaymentPoller");
            t.setDaemon(true);
            return t;
        });
        qrPoller.scheduleAtFixedRate(() -> {
            if (!isPaidFlag[0]) {
                checkFineStatusOnce.run();
            }
        }, 2, 2, TimeUnit.SECONDS);

        dialog.setOnHidden(ev -> {
            activeQrPaymentSyncListener = null;
            qrPoller.shutdownNow();
        });

        root.getChildren().addAll(invoiceBox, modeBar, qrFrame, lblQrSub, lblQrHint, btnOpenBrowser, lblStatusBanner, actionBar);
        dialog.getDialogPane().setContent(root);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();
    }

    @FXML
    public void handleConfigurePaymentAccount() {
        try {
            Response resp = socketClient.sendRequest(new Request("GET_PAYMENT_CONFIG", null));
            if (!"SUCCESS".equals(resp.getStatus()) || !(resp.getData() instanceof Map)) {
                showAlert("Lỗi", resp != null ? resp.getMessage() : "Không lấy được cấu hình tài khoản ngân hàng");
                return;
            }
            Map<?, ?> cfg = (Map<?, ?>) resp.getData();
            String curBin = String.valueOf(cfg.get("bankBin"));
            String curAccNo = String.valueOf(cfg.get("accountNo"));
            String curAccName = String.valueOf(cfg.get("accountName"));

            Dialog<ButtonType> dialog = new Dialog<>();
            dialog.setTitle("Cấu hình Tài khoản VietQR Nhận Tiền");
            dialog.setHeaderText("Thiết lập Ngân hàng & Số tài khoản hiển thị trên Mã Quét QR");

            GridPane grid = new GridPane();
            grid.setHgap(10);
            grid.setVgap(12);
            grid.setPadding(new Insets(16));

            ComboBox<String> cbBank = new ComboBox<>();
            Map<String, String> bankLabelToBin = new LinkedHashMap<>();
            String selectedLabel = null;
            for (Map.Entry<String, String> entry : VietQRUtils.getSupportedBanks().entrySet()) {
                String label = entry.getValue() + " (" + entry.getKey() + ")";
                bankLabelToBin.put(label, entry.getKey());
                cbBank.getItems().add(label);
                if (entry.getKey().equals(curBin)) {
                    selectedLabel = label;
                }
            }
            if (selectedLabel != null) {
                cbBank.getSelectionModel().select(selectedLabel);
            } else if (!cbBank.getItems().isEmpty()) {
                cbBank.getSelectionModel().selectFirst();
            }
            cbBank.setMaxWidth(Double.MAX_VALUE);

            TextField txtAccNo = new TextField(curAccNo);
            txtAccNo.setPromptText("Nhập số tài khoản ngân hàng");
            TextField txtAccName = new TextField(curAccName);
            txtAccName.setPromptText("VD: NGUYEN VAN A (Không dấu)");

            grid.add(new Label("Ngân hàng:"), 0, 0);
            grid.add(cbBank, 1, 0);
            grid.add(new Label("Số tài khoản:"), 0, 1);
            grid.add(txtAccNo, 1, 1);
            grid.add(new Label("Tên chủ tài khoản:"), 0, 2);
            grid.add(txtAccName, 1, 2);

            dialog.getDialogPane().setContent(grid);
            dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

            Optional<ButtonType> res = dialog.showAndWait();
            if (res.isPresent() && res.get() == ButtonType.OK) {
                String chosenBin = bankLabelToBin.getOrDefault(cbBank.getValue(), curBin);
                Map<String, Object> saveReq = new HashMap<>();
                saveReq.put("bankBin", chosenBin);
                saveReq.put("accountNo", txtAccNo.getText().trim());
                saveReq.put("accountName", txtAccName.getText().trim());

                Response saveResp = socketClient.sendRequest(new Request("SET_PAYMENT_CONFIG", saveReq));
                if ("SUCCESS".equals(saveResp.getStatus())) {
                    showAlert("Lưu thành công", "Đã cập nhật tài khoản VietQR nhận thanh toán mới!");
                } else {
                    showAlert("Lỗi", saveResp.getMessage());
                }
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handleToggleTheme() {
        if (btnThemeToggle == null || btnThemeToggle.getScene() == null) return;
        Scene scene = btnThemeToggle.getScene();
        Parent root = scene.getRoot();
        String lightCss = getClass().getResource("/css/style.css").toExternalForm();
        String darkCss = getClass().getResource("/css/style-dark.css").toExternalForm();

        isDarkMode = !isDarkMode;
        if (isDarkMode) {
            root.getStylesheets().setAll(lightCss, darkCss);
            scene.getStylesheets().setAll(lightCss, darkCss);
            btnThemeToggle.setText("☀ Giao diện Sáng");
            showLiveToast("🌙 Đã chuyển sang chế độ Giao diện Tối");
        } else {
            root.getStylesheets().setAll(lightCss);
            scene.getStylesheets().setAll(lightCss);
            btnThemeToggle.setText("🌙 Giao diện Tối");
            showLiveToast("☀ Đã chuyển sang chế độ Giao diện Sáng");
        }
    }

    @FXML
    public void handleLogout() {
        if (heartbeatExecutor != null && !heartbeatExecutor.isShutdown()) {
            heartbeatExecutor.shutdownNow();
        }
        ChatClientListener.getInstance().stop();
        try {
            if (socketClient.isConnected()) {
                socketClient.sendRequest(new Request("LOGOUT", socketClient.getSessionToken()));
            }
        } catch (Exception ignored) {}
        socketClient.clearSessionToken();
        socketClient.disconnect();
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/library/client/views/LoginView.fxml"));
            Parent root = loader.load();
            Stage stage = (Stage) btnNavDashboard.getScene().getWindow();
            stage.setMaximized(false);
            stage.setResizable(true);
            stage.setMinWidth(680);
            stage.setMinHeight(520);
            stage.setTitle("Quản Lý Thư Viện - Đăng Nhập & Đăng Ký");
            stage.setScene(new Scene(root, 760, 620));
            stage.centerOnScreen();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void updateTwoFactorButtonUi(boolean enabled) {
        if (currentUser != null) {
            currentUser.setTwoFactorEnabled(enabled);
        }
        if (btnSecurity2Fa != null) {
            if (enabled) {
                btnSecurity2Fa.setText("🔐 2FA: Bật");
                btnSecurity2Fa.setStyle("-fx-background-color: rgba(16,185,129,0.45); -fx-border-color: #34d399; -fx-border-radius: 6; -fx-text-fill: white; -fx-font-size: 13px; -fx-font-weight: bold; -fx-padding: 7 12; -fx-background-radius: 6; -fx-cursor: hand;");
            } else {
                btnSecurity2Fa.setText("🔐 2FA: Tắt");
                btnSecurity2Fa.setStyle("-fx-background-color: rgba(255,255,255,0.16); -fx-border-color: rgba(255,255,255,0.4); -fx-border-radius: 6; -fx-text-fill: white; -fx-font-size: 13px; -fx-font-weight: bold; -fx-padding: 7 12; -fx-background-radius: 6; -fx-cursor: hand;");
            }
        }
    }

    @FXML
    public void handleOpenProfileDialog() {
        if (currentUser == null) return;
        try {
            Response resp = socketClient.sendRequest(new Request("GET_MY_PROFILE", null));
            if (!"SUCCESS".equals(resp.getStatus()) || !(resp.getData() instanceof Map)) {
                showAlert("Lỗi hồ sơ", resp.getMessage());
                return;
            }
            Map<?, ?> profile = (Map<?, ?>) resp.getData();

            Dialog<Void> dlg = new Dialog<>();
            dlg.setTitle("Hồ Sơ Cá Nhân & Bảo Mật Tài Khoản");
            dlg.setHeaderText("👤 Tài khoản: " + profile.get("username") + " (" + profile.get("role") + ")");
            dlg.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

            VBox root = new VBox(14);
            root.setPadding(new Insets(14));
            root.setPrefWidth(460);

            // Section 1: Thông tin hồ sơ
            GridPane gridProfile = new GridPane();
            gridProfile.setHgap(10);
            gridProfile.setVgap(8);

            TextField txtProfFullName = new TextField(profile.get("fullName") != null ? profile.get("fullName").toString() : "");
            TextField txtProfPhone = new TextField(profile.get("phone") != null ? profile.get("phone").toString() : "");
            TextField txtProfEmail = new TextField(profile.get("email") != null ? profile.get("email").toString() : "");
            TextField txtProfAddress = new TextField(profile.get("address") != null ? profile.get("address").toString() : "");
            String cardInfo = profile.get("readerId") != null
                    ? ("Mã thẻ #" + profile.get("readerId") + " (" + profile.get("cardStatus") + ")")
                    : "Tài khoản nội bộ";
            Label lblCardBadge = new Label(cardInfo);
            lblCardBadge.setStyle("-fx-font-weight: bold; -fx-text-fill: #2563eb;");

            gridProfile.addRow(0, new Label("Thẻ thư viện:"), lblCardBadge);
            gridProfile.addRow(1, new Label("Họ và tên:"), txtProfFullName);
            gridProfile.addRow(2, new Label("Số điện thoại:"), txtProfPhone);
            gridProfile.addRow(3, new Label("Email:"), txtProfEmail);
            gridProfile.addRow(4, new Label("Địa chỉ:"), txtProfAddress);
            GridPane.setHgrow(txtProfFullName, Priority.ALWAYS);

            Label lblProfileMsg = new Label();
            lblProfileMsg.setWrapText(true);
            Button btnSaveProfile = new Button("💾 Lưu Thông Tin Hồ Sơ");
            btnSaveProfile.getStyleClass().add("btn-primary");
            btnSaveProfile.setMaxWidth(Double.MAX_VALUE);
            btnSaveProfile.setOnAction(ev -> {
                String fn = txtProfFullName.getText().trim();
                if (fn.isEmpty()) {
                    lblProfileMsg.setStyle("-fx-text-fill: #dc2626;");
                    lblProfileMsg.setText("Họ và tên không được để trống.");
                    return;
                }
                try {
                    Map<String, Object> up = new HashMap<>();
                    up.put("fullName", fn);
                    up.put("phone", txtProfPhone.getText().trim());
                    up.put("email", txtProfEmail.getText().trim());
                    up.put("address", txtProfAddress.getText().trim());
                    Response r = socketClient.sendRequest(new Request("UPDATE_MY_PROFILE", up));
                    if ("SUCCESS".equals(r.getStatus())) {
                        currentUser.setFullName(fn);
                        lblUserInfo.setText("Xin chào, " + fn + " (" + currentUser.getRole() + ")");
                        lblProfileMsg.setStyle("-fx-text-fill: #16a34a;");
                        lblProfileMsg.setText("✅ " + r.getMessage());
                        showLiveToast("👤 Đã cập nhật hồ sơ cá nhân!");
                    } else {
                        lblProfileMsg.setStyle("-fx-text-fill: #dc2626;");
                        lblProfileMsg.setText(r.getMessage());
                    }
                } catch (IOException ex) {
                    lblProfileMsg.setStyle("-fx-text-fill: #dc2626;");
                    lblProfileMsg.setText("Lỗi mạng: " + ex.getMessage());
                }
            });

            // Section 2: Đổi mật khẩu (BCrypt)
            Label lblPwdHeader = new Label("🔑 Đổi Mật Khẩu Đăng Nhập");
            lblPwdHeader.setStyle("-fx-font-weight: bold; -fx-font-size: 13px;");
            PasswordField txtCurPwd = new PasswordField();
            txtCurPwd.setPromptText("Mật khẩu hiện tại...");
            PasswordField txtNewPwd = new PasswordField();
            txtNewPwd.setPromptText("Mật khẩu mới (>= 6 ký tự)...");
            PasswordField txtConfirmNewPwd = new PasswordField();
            txtConfirmNewPwd.setPromptText("Nhập lại mật khẩu mới...");
            Label lblPwdMsg = new Label();
            lblPwdMsg.setWrapText(true);

            Button btnChangePwd = new Button("🔒 Đổi Mật Khẩu (BCrypt)");
            btnChangePwd.getStyleClass().add("btn-success");
            btnChangePwd.setMaxWidth(Double.MAX_VALUE);
            btnChangePwd.setOnAction(ev -> {
                String cur = txtCurPwd.getText();
                String nw = txtNewPwd.getText();
                String cf = txtConfirmNewPwd.getText();
                if (cur.isEmpty() || nw.isEmpty()) {
                    lblPwdMsg.setStyle("-fx-text-fill: #dc2626;");
                    lblPwdMsg.setText("Vui lòng nhập đầy đủ mật khẩu hiện tại và mật khẩu mới.");
                    return;
                }
                if (nw.length() < 6) {
                    lblPwdMsg.setStyle("-fx-text-fill: #dc2626;");
                    lblPwdMsg.setText("Mật khẩu mới phải có ít nhất 6 ký tự.");
                    return;
                }
                if (!nw.equals(cf)) {
                    lblPwdMsg.setStyle("-fx-text-fill: #dc2626;");
                    lblPwdMsg.setText("Mật khẩu xác nhận không khớp.");
                    return;
                }
                try {
                    Map<String, Object> ch = new HashMap<>();
                    ch.put("currentPassword", cur);
                    ch.put("newPassword", nw);
                    Response r = socketClient.sendRequest(new Request("CHANGE_MY_PASSWORD", ch));
                    if ("SUCCESS".equals(r.getStatus())) {
                        txtCurPwd.clear();
                        txtNewPwd.clear();
                        txtConfirmNewPwd.clear();
                        lblPwdMsg.setStyle("-fx-text-fill: #16a34a;");
                        lblPwdMsg.setText("✅ " + r.getMessage());
                        showLiveToast("🔒 Đổi mật khẩu thành công!");
                    } else {
                        lblPwdMsg.setStyle("-fx-text-fill: #dc2626;");
                        lblPwdMsg.setText(r.getMessage());
                    }
                } catch (IOException ex) {
                    lblPwdMsg.setStyle("-fx-text-fill: #dc2626;");
                    lblPwdMsg.setText("Lỗi mạng: " + ex.getMessage());
                }
            });

            root.getChildren().addAll(
                    gridProfile, lblProfileMsg, btnSaveProfile,
                    new Separator(),
                    lblPwdHeader, txtCurPwd, txtNewPwd, txtConfirmNewPwd, lblPwdMsg, btnChangePwd
            );
            dlg.getDialogPane().setContent(root);
            dlg.showAndWait();
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    @FXML
    public void handleOpen2FaSecurityDialog() {
        if (currentUser == null) return;
        try {
            Response statusResp = socketClient.sendRequest(new Request("GET_2FA_STATUS", null));
            boolean currentlyEnabled = currentUser.isTwoFactorEnabled();
            if ("SUCCESS".equals(statusResp.getStatus()) && statusResp.getData() instanceof Map) {
                currentlyEnabled = Boolean.TRUE.equals(((Map<?, ?>) statusResp.getData()).get("enabled"));
                updateTwoFactorButtonUi(currentlyEnabled);
            }

            if (!currentlyEnabled) {
                Response setupResp = socketClient.sendRequest(new Request("SETUP_2FA", null));
                if (!"SUCCESS".equals(setupResp.getStatus()) || !(setupResp.getData() instanceof Map)) {
                    showAlert("Lỗi 2FA", setupResp.getMessage());
                    return;
                }
                Map<?, ?> setupMap = (Map<?, ?>) setupResp.getData();
                String secret = setupMap.get("secret").toString();
                String otpAuthUri = setupMap.get("otpAuthUri").toString();
                Image qrImg = QRCodeUtils.generateQRCode(otpAuthUri, 200, 200);

                Dialog<Void> dlg = new Dialog<>();
                dlg.setTitle("Kích Hoạt Bảo Mật 2 Lớp (2FA)");
                dlg.setHeaderText("🔐 Bảo Vệ Tài Khoản '" + currentUser.getUsername() + "' Bằng Google Authenticator");
                dlg.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

                VBox rootBox = new VBox(12);
                rootBox.setPadding(new Insets(14));
                rootBox.setAlignment(Pos.CENTER);
                rootBox.setPrefWidth(420);

                Label lblStep1 = new Label("1. Mở ứng dụng Google Authenticator (hoặc Microsoft Authenticator) trên điện thoại và quét mã QR:");
                lblStep1.setWrapText(true);

                ImageView qrView = new ImageView(qrImg);
                qrView.setFitWidth(200);
                qrView.setFitHeight(200);
                VBox qrBox = new VBox(qrView);
                qrBox.setAlignment(Pos.CENTER);
                qrBox.setStyle("-fx-background-color: white; -fx-padding: 10; -fx-border-color: #cbd5e1; -fx-border-radius: 10; -fx-background-radius: 10;");

                TextField txtSecret = new TextField(secret);
                txtSecret.setEditable(false);
                txtSecret.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-weight: bold; -fx-alignment: CENTER;");
                Label lblManual = new Label("Hoặc nhập khóa thủ công:");
                lblManual.setStyle("-fx-font-size: 11px; -fx-text-fill: #64748b;");

                Label lblStep2 = new Label("2. Nhập mã OTP 6 số hiển thị trên điện thoại để hoàn tất kích hoạt:");
                lblStep2.setWrapText(true);

                TextField txtCode = new TextField();
                txtCode.setPromptText("Nhập 6 chữ số OTP (VD: 123456)");
                txtCode.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-alignment: CENTER;");

                Label lblMsg = new Label();
                lblMsg.setWrapText(true);
                lblMsg.setStyle("-fx-font-size: 12px;");

                Button btnEnable = new Button("✅ Xác nhận & Bật 2FA");
                btnEnable.getStyleClass().add("btn-success");
                btnEnable.setMaxWidth(Double.MAX_VALUE);
                btnEnable.setStyle("-fx-font-weight: bold; -fx-padding: 9 16; -fx-cursor: hand;");

                btnEnable.setOnAction(ev -> {
                    String otp = txtCode.getText().trim();
                    if (!otp.matches("\\d{6}")) {
                        lblMsg.setStyle("-fx-text-fill: #dc2626;");
                        lblMsg.setText("Vui lòng nhập đủ 6 chữ số OTP.");
                        return;
                    }
                    try {
                        Map<String, Object> req = new HashMap<>();
                        req.put("code", otp);
                        Response r = socketClient.sendRequest(new Request("ENABLE_2FA", req));
                        if ("SUCCESS".equals(r.getStatus())) {
                            updateTwoFactorButtonUi(true);
                            showLiveToast("🛡️ Đã bật Bảo mật 2 lớp (2FA) cho tài khoản " + currentUser.getUsername() + "!");
                            dlg.close();
                        } else {
                            lblMsg.setStyle("-fx-text-fill: #dc2626;");
                            lblMsg.setText(r.getMessage());
                        }
                    } catch (IOException ex) {
                        lblMsg.setStyle("-fx-text-fill: #dc2626;");
                        lblMsg.setText("Lỗi mạng: " + ex.getMessage());
                    }
                });

                rootBox.getChildren().addAll(lblStep1, qrBox, lblManual, txtSecret, lblStep2, txtCode, lblMsg, btnEnable);
                dlg.getDialogPane().setContent(rootBox);
                dlg.showAndWait();
            } else {
                Dialog<Void> dlg = new Dialog<>();
                dlg.setTitle("Quản Lý Bảo Mật 2 Lớp (2FA)");
                dlg.setHeaderText("🟢 Bảo mật 2 lớp (2FA) ĐANG BẬT cho '" + currentUser.getUsername() + "'");
                dlg.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

                VBox rootBox = new VBox(12);
                rootBox.setPadding(new Insets(14));
                rootBox.setPrefWidth(390);

                Label lblInfo = new Label("Mỗi lần đăng nhập, Server sẽ yêu cầu mã OTP 6 số từ Google Authenticator cùng với mật khẩu BCrypt và HMAC Session Token.");
                lblInfo.setWrapText(true);

                Label lblConfirm = new Label("Nếu muốn tắt 2FA, nhập mã OTP 6 số hiện tại hoặc mật khẩu tài khoản:");
                lblConfirm.setWrapText(true);

                PasswordField txtConfirm = new PasswordField();
                txtConfirm.setPromptText("Nhập mã OTP 6 số hoặc mật khẩu hiện tại...");

                Label lblMsg = new Label();
                lblMsg.setWrapText(true);

                Button btnDisable = new Button("🔓 Tắt Bảo Mật 2FA");
                btnDisable.getStyleClass().add("btn-danger");
                btnDisable.setMaxWidth(Double.MAX_VALUE);
                btnDisable.setStyle("-fx-font-weight: bold; -fx-padding: 8 14; -fx-cursor: hand;");

                btnDisable.setOnAction(ev -> {
                    String val = txtConfirm.getText().trim();
                    if (val.isEmpty()) {
                        lblMsg.setStyle("-fx-text-fill: #dc2626;");
                        lblMsg.setText("Vui lòng nhập OTP hoặc mật khẩu để xác nhận.");
                        return;
                    }
                    try {
                        Map<String, Object> req = new HashMap<>();
                        if (val.matches("\\d{6}")) {
                            req.put("code", val);
                        } else {
                            req.put("password", val);
                        }
                        Response r = socketClient.sendRequest(new Request("DISABLE_2FA", req));
                        if ("SUCCESS".equals(r.getStatus())) {
                            updateTwoFactorButtonUi(false);
                            showLiveToast("🔓 Đã tắt Bảo mật 2 lớp (2FA).");
                            dlg.close();
                        } else {
                            lblMsg.setStyle("-fx-text-fill: #dc2626;");
                            lblMsg.setText(r.getMessage());
                        }
                    } catch (IOException ex) {
                        lblMsg.setStyle("-fx-text-fill: #dc2626;");
                        lblMsg.setText("Lỗi mạng: " + ex.getMessage());
                    }
                });

                rootBox.getChildren().addAll(lblInfo, lblConfirm, txtConfirm, lblMsg, btnDisable);
                dlg.getDialogPane().setContent(rootBox);
                dlg.showAndWait();
            }
        } catch (Exception e) {
            showAlert("Lỗi bảo mật 2FA", "Không thể kết nối hoặc tạo mã QR 2FA: " + e.getMessage());
        }
    }

    @FXML
    public void handleSendChat() {
        boolean isInternal = currentUser != null &&
                ("ADMIN".equalsIgnoreCase(currentUser.getRole()) || "STAFF".equalsIgnoreCase(currentUser.getRole()));
        if (!isInternal) {
            showAlert("Từ chối truy cập", "Kênh chat nội bộ chỉ dành riêng cho Quản trị viên (ADMIN) và Thủ thư (STAFF).");
            return;
        }

        if (txtChatMessage == null) return;
        String text = txtChatMessage.getText().trim();
        if (text.isEmpty()) return;

        txtChatMessage.clear();

        String sender = currentUser != null ? currentUser.getUsername() : "User";
        String senderName = currentUser != null ? currentUser.getFullName() : "Nhân viên";
        String senderRole = currentUser != null ? currentUser.getRole() : "STAFF";

        Map<String, Object> data = new HashMap<>();
        data.put("sender", sender);
        data.put("senderName", senderName);
        data.put("senderRole", senderRole);
        data.put("message", text);
        data.put("type", "CHAT");

        new Thread(() -> {
            try {
                Response resp = socketClient.sendRequest(new Request("SEND_CHAT_MESSAGE", data));
                if (!"SUCCESS".equals(resp.getStatus())) {
                    Platform.runLater(() -> showAlert("Lỗi gửi tin", resp.getMessage()));
                }
            } catch (IOException e) {
                Platform.runLater(() -> showAlert("Lỗi mạng", "Không thể gửi tin nhắn: " + e.getMessage()));
            }
        }, "SendChat-Thread").start();
    }

    @FXML
    public void handleClearChat() {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Xác nhận");
        confirm.setHeaderText("Xóa toàn bộ lịch sử trò chuyện nội bộ?");
        confirm.setContentText("Hành động này sẽ làm sạch màn hình trò chuyện của tất cả người dùng!");
        Optional<ButtonType> result = confirm.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.OK) {
            try {
                Response resp = socketClient.sendRequest(new Request("CLEAR_CHAT_HISTORY", null));
                if ("SUCCESS".equals(resp.getStatus())) {
                    if (vboxChatMessages != null) vboxChatMessages.getChildren().clear();
                } else {
                    showAlert("Lỗi", resp.getMessage());
                }
            } catch (IOException e) {
                showAlert("Lỗi mạng", e.getMessage());
            }
        }
    }

    private void loadChatHistory() {
        boolean isInternal = currentUser != null &&
                ("ADMIN".equalsIgnoreCase(currentUser.getRole()) || "STAFF".equalsIgnoreCase(currentUser.getRole()));
        if (!isInternal) return;
        try {
            Response resp = socketClient.sendRequest(new Request("GET_CHAT_HISTORY", null));
            if ("SUCCESS".equals(resp.getStatus()) && resp.getData() != null) {
                List<ChatMessage> list = socketClient.convertData(resp.getData(), new TypeReference<List<ChatMessage>>() {});
                if (vboxChatMessages != null) {
                    vboxChatMessages.getChildren().clear();
                    for (ChatMessage msg : list) {
                        renderChatMessage(msg);
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("Không thể tải lịch sử chat: " + e.getMessage());
        }
    }

    private void renderChatMessage(ChatMessage msg) {
        if (vboxChatMessages == null) return;

        boolean isSelf = currentUser != null && currentUser.getUsername() != null
                && currentUser.getUsername().equalsIgnoreCase(msg.getSender());
        boolean isSystem = "SYSTEM".equalsIgnoreCase(msg.getType());

        HBox row = new HBox();
        row.setFillHeight(false);

        if (isSystem) {
            row.setAlignment(Pos.CENTER);
            Label lbl = new Label("🔔 " + msg.getMessage() + " (" + msg.getTimestamp() + ")");
            lbl.getStyleClass().add("chat-bubble-system");
            lbl.setWrapText(true);
            lbl.setMaxWidth(600);
            row.getChildren().add(lbl);
        } else if (isSelf) {
            row.setAlignment(Pos.CENTER_RIGHT);
            VBox bubble = new VBox(3);
            bubble.getStyleClass().add("chat-bubble-self");
            bubble.setMaxWidth(500);

            Label lblMsg = new Label(msg.getMessage());
            lblMsg.setStyle("-fx-text-fill: white; -fx-font-size: 13px;");
            lblMsg.setWrapText(true);

            Label lblTime = new Label(msg.getTimestamp());
            lblTime.setStyle("-fx-text-fill: rgba(255,255,255,0.7); -fx-font-size: 10px;");
            lblTime.setMaxWidth(Double.MAX_VALUE);
            lblTime.setAlignment(Pos.CENTER_RIGHT);

            bubble.getChildren().addAll(lblMsg, lblTime);
            row.getChildren().add(bubble);
        } else {
            row.setAlignment(Pos.CENTER_LEFT);
            row.setSpacing(8);

            String initial = (msg.getSenderName() != null && !msg.getSenderName().isEmpty())
                    ? msg.getSenderName().substring(0, 1).toUpperCase() : "?";
            Label avatar = new Label(initial);
            avatar.setStyle("-fx-background-color: #34495e; -fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 12px; -fx-min-width: 32px; -fx-min-height: 32px; -fx-max-width: 32px; -fx-max-height: 32px; -fx-alignment: center; -fx-background-radius: 16px;");

            VBox bubble = new VBox(3);
            bubble.getStyleClass().add("chat-bubble-other");
            bubble.setMaxWidth(500);

            HBox header = new HBox(6);
            header.setAlignment(Pos.CENTER_LEFT);
            Label lblName = new Label(msg.getSenderName() != null ? msg.getSenderName() : msg.getSender());
            lblName.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #2c3e50;");

            Label lblRole = new Label(msg.getSenderRole() != null ? msg.getSenderRole() : "STAFF");
            lblRole.setStyle("-fx-background-color: " + ("ADMIN".equalsIgnoreCase(msg.getSenderRole()) ? "#e74c3c" : "#3498db") + "; -fx-text-fill: white; -fx-font-size: 9px; -fx-padding: 1 5; -fx-background-radius: 4; -fx-font-weight: bold;");

            Label lblTime = new Label(msg.getTimestamp());
            lblTime.setStyle("-fx-text-fill: #95a5a6; -fx-font-size: 10px;");

            header.getChildren().addAll(lblName, lblRole, lblTime);

            Label lblMsg = new Label(msg.getMessage());
            lblMsg.setStyle("-fx-text-fill: #2c3e50; -fx-font-size: 13px;");
            lblMsg.setWrapText(true);

            bubble.getChildren().addAll(header, lblMsg);
            row.getChildren().addAll(avatar, bubble);
        }

        vboxChatMessages.getChildren().add(row);
        if (scrollChat != null) {
            scrollChat.layout();
            scrollChat.setVvalue(1.0);
        }
    }

    @FXML
    public void handleExportBooksCsv() {
        exportCsv("EXPORT_BOOKS_CSV", "danh_sach_sach.csv");
    }

    @FXML
    public void handleExportBorrowingsCsv() {
        exportCsv("EXPORT_BORROWINGS_CSV", "lich_su_muon_tra.csv");
    }

    @FXML
    public void handleExportFinesCsv() {
        exportCsv("EXPORT_FINES_CSV", "danh_sach_tien_phat.csv");
    }

    private void exportCsv(String action, String fallbackFileName) {
        try {
            Response resp = socketClient.sendRequest(new Request(action, null));
            if ("SUCCESS".equals(resp.getStatus()) && resp.getData() instanceof Map) {
                Map<?, ?> map = (Map<?, ?>) resp.getData();
                Object fnObj = map.get("fileName");
                String fileName = fnObj != null ? fnObj.toString() : fallbackFileName;
                Object dataObj = map.get("csvData");
                String csvData = dataObj != null ? dataObj.toString() : null;
                if (csvData != null) {
                    saveCsvWithFileChooser(fileName, csvData);
                } else {
                    showAlert("Lỗi xuất file", "Dữ liệu trả về từ Server bị rỗng.");
                }
            } else {
                showAlert("Lỗi", resp.getMessage());
            }
        } catch (IOException e) {
            showAlert("Lỗi kết nối", e.getMessage());
        }
    }

    private void saveCsvWithFileChooser(String defaultFileName, String csvContent) {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Lưu báo cáo CSV / Excel");
        fileChooser.setInitialFileName(defaultFileName);
        fileChooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("CSV Files (*.csv)", "*.csv"),
                new FileChooser.ExtensionFilter("All Files (*.*)", "*.*")
        );

        Stage stage = null;
        if (contentArea != null && contentArea.getScene() != null) {
            stage = (Stage) contentArea.getScene().getWindow();
        } else if (btnNavDashboard != null && btnNavDashboard.getScene() != null) {
            stage = (Stage) btnNavDashboard.getScene().getWindow();
        }
        File targetFile = fileChooser.showSaveDialog(stage);
        if (targetFile != null) {
            try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(targetFile), StandardCharsets.UTF_8)) {
                writer.write(csvContent);
                showAlert("Xuất Báo cáo thành công", "File đã được lưu tại:\n" + targetFile.getAbsolutePath());
            } catch (IOException ex) {
                showAlert("Lỗi lưu file", "Không thể ghi file: " + ex.getMessage());
            }
        }
    }

    // ==========================================
    // AI CHATBOT HANDLERS & HELPERS
    // ==========================================

    @FXML
    public void handleQuickAiPrompt1() {
        if (txtAiPrompt != null) {
            txtAiPrompt.setText("Thư viện còn sách Clean Code không?");
            handleSendAiPrompt();
        }
    }

    @FXML
    public void handleQuickAiPrompt2() {
        if (txtAiPrompt != null) {
            txtAiPrompt.setText("Tìm các sách về Lập trình Mạng và Java Socket");
            handleSendAiPrompt();
        }
    }

    @FXML
    public void handleQuickAiPrompt3() {
        if (txtAiPrompt != null) {
            txtAiPrompt.setText("Thư viện có sách nào về Trí tuệ nhân tạo (AI) không?");
            handleSendAiPrompt();
        }
    }

    @FXML
    public void handleQuickAiPrompt4() {
        if (txtAiPrompt != null) {
            txtAiPrompt.setText("Top 5 sách được mượn nhiều nhất hiện nay là gì?");
            handleSendAiPrompt();
        }
    }

    @FXML
    public void handleQuickAiPrompt5() {
        if (txtAiPrompt != null) {
            txtAiPrompt.setText("Quy chế mượn sách và tính tiền phạt quá hạn như thế nào?");
            handleSendAiPrompt();
        }
    }

    @FXML
    public void handleClearAiChat() {
        if (vboxAiChatMessages != null) {
            vboxAiChatMessages.getChildren().clear();
        }
        showAiChat();
    }

    @FXML
    public void handleConfigureGeminiKey() {
        if (currentUser == null || !"ADMIN".equalsIgnoreCase(currentUser.getRole())) {
            showAlert("Từ chối truy cập", "Chỉ Quản trị viên (ADMIN) mới có quyền cài đặt Google Gemini API Key.");
            return;
        }
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Cấu hình Google Gemini API");
        dialog.setHeaderText("Kích hoạt Trợ lý AI toàn năng (Google Gemini 1.5 Flash)\n"
                + "• Hỏi đáp mọi chủ đề khoa học, xã hội, lập trình, đời sống...\n"
                + "• Kết hợp dữ liệu tồn kho thư viện để trả lời tự nhiên nhất\n"
                + "• Đăng ký API Key miễn phí 100% tại: https://aistudio.google.com/");
        dialog.setContentText("Dán Google Gemini API Key vào đây (để trống để tắt):");

        Optional<String> result = dialog.showAndWait();
        if (result.isPresent()) {
            String key = result.get().trim();
            new Thread(() -> {
                try {
                    Response resp = socketClient.sendRequest(new Request("SET_GEMINI_API_KEY", key));
                    Platform.runLater(() -> {
                        if ("SUCCESS".equals(resp.getStatus())) {
                            showAlert("Cấu hình Gemini AI", resp.getMessage());
                            updateAiStatusBadge();
                        } else {
                            showAlert("Lỗi", resp.getMessage());
                        }
                    });
                } catch (Exception e) {
                    Platform.runLater(() -> showAlert("Lỗi kết nối", e.getMessage()));
                }
            }).start();
        }
    }

    private void updateAiStatusBadge() {
        new Thread(() -> {
            try {
                Response resp = socketClient.sendRequest(new Request("GET_AI_STATUS", null));
                if ("SUCCESS".equals(resp.getStatus()) && resp.getData() instanceof Map) {
                    Map<?, ?> map = (Map<?, ?>) resp.getData();
                    boolean isGemini = Boolean.TRUE.equals(map.get("isGeminiConfigured"));
                    Platform.runLater(() -> {
                        if (lblAiModelBadge != null) {
                            if (isGemini) {
                                lblAiModelBadge.setText("✨ Google Gemini 1.5 Flash (Online)");
                                lblAiModelBadge.setStyle("-fx-background-color: #ede9fe; -fx-text-fill: #6d28d9; -fx-padding: 4 10; -fx-background-radius: 12; -fx-font-weight: bold; -fx-font-size: 11px;");
                            } else {
                                lblAiModelBadge.setText("🟢 Local NLP Engine (Offline)");
                                lblAiModelBadge.setStyle("-fx-background-color: #dcfce7; -fx-text-fill: #15803d; -fx-padding: 4 10; -fx-background-radius: 12; -fx-font-weight: bold; -fx-font-size: 11px;");
                            }
                        }
                    });
                }
            } catch (Exception ignored) {}
        }).start();
    }

    @FXML
    public void handleSendAiPrompt() {
        if (txtAiPrompt == null) return;
        String prompt = txtAiPrompt.getText().trim();
        if (prompt.isEmpty()) return;

        addUserMessage(prompt);
        txtAiPrompt.clear();

        if (lblAiTyping != null) {
            lblAiTyping.setVisible(true);
            lblAiTyping.setManaged(true);
        }
        if (btnSendAiPrompt != null) btnSendAiPrompt.setDisable(true);

        new Thread(() -> {
            try {
                Request req = new Request("AI_CHAT_QUERY", prompt);
                Response resp = socketClient.sendRequest(req);
                String aiAnswer;
                if ("SUCCESS".equals(resp.getStatus()) && resp.getData() != null) {
                    aiAnswer = resp.getData().toString();
                } else {
                    aiAnswer = "⚠️ Không thể xử lý câu hỏi lúc này: " + (resp != null ? resp.getMessage() : "Mất kết nối");
                }
                Platform.runLater(() -> {
                    if (lblAiTyping != null) {
                        lblAiTyping.setVisible(false);
                        lblAiTyping.setManaged(false);
                    }
                    if (btnSendAiPrompt != null) btnSendAiPrompt.setDisable(false);
                    addAiMessage(aiAnswer);
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    if (lblAiTyping != null) {
                        lblAiTyping.setVisible(false);
                        lblAiTyping.setManaged(false);
                    }
                    if (btnSendAiPrompt != null) btnSendAiPrompt.setDisable(false);
                    addAiMessage("❌ Lỗi kết nối Socket đến AI Service: " + ex.getMessage());
                });
            }
        }).start();
    }

    private void addUserMessage(String text) {
        if (vboxAiChatMessages == null) return;

        HBox row = new HBox();
        row.setFillHeight(false);
        row.setAlignment(Pos.CENTER_RIGHT);
        row.setSpacing(10);

        VBox bubble = new VBox(4);
        bubble.getStyleClass().add("chat-bubble-self");
        bubble.setMaxWidth(620);

        HBox header = new HBox(6);
        header.setAlignment(Pos.CENTER_RIGHT);
        String name = (currentUser != null && currentUser.getFullName() != null) ? currentUser.getFullName() : "Bạn";
        Label lblName = new Label(name);
        lblName.setStyle("-fx-font-weight: bold; -fx-font-size: 11px; -fx-text-fill: rgba(255,255,255,0.9);");
        header.getChildren().add(lblName);

        Label lblMsg = new Label(text);
        lblMsg.setStyle("-fx-text-fill: white; -fx-font-size: 13px;");
        lblMsg.setWrapText(true);

        bubble.getChildren().addAll(header, lblMsg);

        Label avatar = new Label("👤");
        avatar.setStyle("-fx-background-color: #2563eb; -fx-text-fill: white; -fx-font-size: 15px; -fx-min-width: 34px; -fx-min-height: 34px; -fx-max-width: 34px; -fx-max-height: 34px; -fx-alignment: center; -fx-background-radius: 17px;");

        row.getChildren().addAll(bubble, avatar);
        vboxAiChatMessages.getChildren().add(row);

        if (scrollAiChat != null) {
            Platform.runLater(() -> {
                scrollAiChat.layout();
                scrollAiChat.setVvalue(1.0);
            });
        }
    }

    private void addAiMessage(String text) {
        if (vboxAiChatMessages == null) return;

        HBox row = new HBox();
        row.setFillHeight(false);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setSpacing(10);

        Label avatar = new Label("🤖");
        avatar.setStyle("-fx-background-color: #4f46e5; -fx-text-fill: white; -fx-font-size: 16px; -fx-min-width: 36px; -fx-min-height: 36px; -fx-max-width: 36px; -fx-max-height: 36px; -fx-alignment: center; -fx-background-radius: 18px;");

        VBox bubble = new VBox(6);
        bubble.setStyle("-fx-background-color: #ffffff; -fx-background-radius: 14px 14px 14px 2px; -fx-padding: 12px 16px; -fx-border-color: #e2e8f0; -fx-border-radius: 14px 14px 14px 2px; -fx-border-width: 1px; -fx-effect: dropshadow(three-pass-box, rgba(0,0,0,0.04), 4, 0, 0, 1);");
        bubble.setMaxWidth(680);

        HBox header = new HBox(8);
        header.setAlignment(Pos.CENTER_LEFT);
        Label lblName = new Label("SmartLib AI Assistant");
        lblName.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #1e1b4b;");
        Label lblBadge = new Label("TCP Socket NLP");
        lblBadge.setStyle("-fx-background-color: #e0e7ff; -fx-text-fill: #4338ca; -fx-font-size: 10px; -fx-padding: 2 6; -fx-background-radius: 4; -fx-font-weight: bold;");
        header.getChildren().addAll(lblName, lblBadge);

        Label lblMsg = new Label(text);
        lblMsg.setStyle("-fx-text-fill: #1e293b; -fx-font-size: 13px;");
        lblMsg.setWrapText(true);

        bubble.getChildren().addAll(header, lblMsg);
        row.getChildren().addAll(avatar, bubble);
        vboxAiChatMessages.getChildren().add(row);

        if (scrollAiChat != null) {
            Platform.runLater(() -> {
                scrollAiChat.layout();
                scrollAiChat.setVvalue(1.0);
            });
        }
    }

    private void showAlert(String title, String content) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(content);
        alert.showAndWait();
    }
}
