package com.library.client.controller;

import com.library.client.net.DiscoveryClient;
import com.library.client.net.SocketClient;
import com.library.common.model.User;
import com.library.common.protocol.Request;
import com.library.common.protocol.Response;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public class LoginController {

    @FXML private TextField txtHost;
    @FXML private TextField txtPort;
    @FXML private Button btnDiscover;
    @FXML private Label lblDiscoveryStatus;

    // Login Form Elements
    @FXML private VBox vboxLogin;
    @FXML private TextField txtUsername;
    @FXML private PasswordField txtPassword;
    @FXML private Button btnLogin;
    @FXML private Button btnSwitchLogin;

    // Register Form Elements
    @FXML private VBox vboxRegister;
    @FXML private TextField txtRegFullName;
    @FXML private TextField txtRegUsername;
    @FXML private PasswordField txtRegPassword;
    @FXML private PasswordField txtRegConfirmPassword;
    @FXML private Button btnRegister;
    @FXML private Button btnSwitchRegister;

    // Feedback message
    @FXML private Label lblError;

    @FXML
    public void handleDiscoverServer() {
        if (btnDiscover != null) {
            btnDiscover.setDisable(true);
            btnDiscover.setText("⏳ Đang dò...");
        }
        if (lblDiscoveryStatus != null) {
            lblDiscoveryStatus.setStyle("-fx-font-size: 11px; -fx-text-fill: #2980b9;");
            lblDiscoveryStatus.setText("Đang phát gói tin UDP Broadcast tìm kiếm máy chủ...");
        }

        DiscoveryClient.discoverServerAsync(2500).thenAccept(server -> {
            Platform.runLater(() -> {
                if (btnDiscover != null) {
                    btnDiscover.setDisable(false);
                    btnDiscover.setText("🔍 Dò tìm Server");
                }
                if (server != null) {
                    txtHost.setText(server.getHost());
                    txtPort.setText(String.valueOf(server.getPort()));
                    if (lblDiscoveryStatus != null) {
                        lblDiscoveryStatus.setStyle("-fx-font-size: 11px; -fx-text-fill: #27ae60; -fx-font-weight: bold;");
                        lblDiscoveryStatus.setText("✓ Đã tìm thấy: " + server.getServerName() + " (" + server.getHost() + ":" + server.getPort() + ")");
                    }
                } else {
                    if (lblDiscoveryStatus != null) {
                        lblDiscoveryStatus.setStyle("-fx-font-size: 11px; -fx-text-fill: #e67e22;");
                        lblDiscoveryStatus.setText("⚠ Không tìm thấy Server tự động. Vui lòng nhập IP thủ công (ví dụ: localhost).");
                    }
                }
            });
        });
    }

    @FXML
    public void showLoginForm() {
        vboxLogin.setVisible(true);
        vboxLogin.setManaged(true);
        vboxRegister.setVisible(false);
        vboxRegister.setManaged(false);

        btnSwitchLogin.getStyleClass().removeAll("auth-tab-btn-active");
        btnSwitchRegister.getStyleClass().removeAll("auth-tab-btn-active");
        btnSwitchLogin.getStyleClass().add("auth-tab-btn-active");

        lblError.setText("");
    }

    @FXML
    public void showRegisterForm() {
        vboxLogin.setVisible(false);
        vboxLogin.setManaged(false);
        vboxRegister.setVisible(true);
        vboxRegister.setManaged(true);

        btnSwitchLogin.getStyleClass().removeAll("auth-tab-btn-active");
        btnSwitchRegister.getStyleClass().removeAll("auth-tab-btn-active");
        btnSwitchRegister.getStyleClass().add("auth-tab-btn-active");

        lblError.setText("");
    }

    @FXML
    public void handleLogin() {
        String host = txtHost.getText().trim();
        String portStr = txtPort.getText().trim();
        String username = txtUsername.getText().trim();
        String password = txtPassword.getText().trim();

        if (host.isEmpty() || portStr.isEmpty() || username.isEmpty() || password.isEmpty()) {
            showError("Vui lòng điền đầy đủ thông tin đăng nhập.");
            return;
        }

        try {
            int port = Integer.parseInt(portStr);
            SocketClient client = SocketClient.getInstance();

            boolean connected = client.connect(host, port);
            if (!connected) {
                showError("Không thể kết nối đến Server " + host + ":" + port);
                return;
            }

            client.clearSessionToken();
            Map<String, String> creds = new HashMap<>();
            creds.put("username", username);
            creds.put("password", password);

            Request request = new Request("LOGIN", creds);
            Response response = client.sendRequest(request);

            if ("SUCCESS".equals(response.getStatus())) {
                User user = client.convertData(response.getData(), User.class);
                client.setSessionToken(user.getSessionToken());
                openMainWindow(user);
            } else if ("2FA_REQUIRED".equals(response.getStatus()) && response.getData() instanceof Map) {
                Map<?, ?> twoFaInfo = (Map<?, ?>) response.getData();
                String preAuthToken = twoFaInfo.get("preAuthToken") != null ? twoFaInfo.get("preAuthToken").toString() : "";
                promptAndVerify2Fa(client, preAuthToken, username);
            } else {
                showError(response.getMessage());
            }

        } catch (NumberFormatException e) {
            showError("Cổng (Port) phải là số nguyên.");
        } catch (IOException e) {
            showError("Lỗi kết nối Socket: " + e.getMessage());
        }
    }

    @FXML
    public void handleRegister() {
        String host = txtHost.getText().trim();
        String portStr = txtPort.getText().trim();
        String fullName = txtRegFullName.getText().trim();
        String username = txtRegUsername.getText().trim();
        String password = txtRegPassword.getText().trim();
        String confirmPassword = txtRegConfirmPassword.getText().trim();

        if (host.isEmpty() || portStr.isEmpty() || fullName.isEmpty() || username.isEmpty() || password.isEmpty()) {
            showError("Vui lòng điền đầy đủ các thông tin đăng ký.");
            return;
        }

        if (username.length() < 3) {
            showError("Tên đăng nhập phải có ít nhất 3 ký tự.");
            return;
        }

        if (password.length() < 6) {
            showError("Mật khẩu phải có ít nhất 6 ký tự.");
            return;
        }

        if (!password.equals(confirmPassword)) {
            showError("Mật khẩu xác nhận không khớp.");
            return;
        }

        try {
            int port = Integer.parseInt(portStr);
            SocketClient client = SocketClient.getInstance();

            boolean connected = client.connect(host, port);
            if (!connected) {
                showError("Không thể kết nối đến Server " + host + ":" + port);
                return;
            }

            Map<String, String> regData = new HashMap<>();
            regData.put("fullName", fullName);
            regData.put("username", username);
            regData.put("password", password);
            regData.put("role", "USER"); // Đăng ký bên ngoài dành riêng cho Độc giả

            Request request = new Request("REGISTER", regData);
            Response response = client.sendRequest(request);

            if ("SUCCESS".equals(response.getStatus())) {
                txtUsername.setText(username);
                txtPassword.clear();
                txtRegFullName.clear();
                txtRegUsername.clear();
                txtRegPassword.clear();
                txtRegConfirmPassword.clear();

                showLoginForm();
                showSuccess("Đăng ký tài khoản Độc giả thành công! Hãy nhập mật khẩu để đăng nhập.");
            } else {
                showError(response.getMessage());
            }

        } catch (NumberFormatException e) {
            showError("Cổng (Port) phải là số nguyên.");
        } catch (IOException e) {
            showError("Lỗi kết nối Socket: " + e.getMessage());
        }
    }

    private void promptAndVerify2Fa(SocketClient client, String preAuthToken, String username) {
        String inlineError = null;
        while (true) {
            Dialog<String> dlg = new Dialog<>();
            dlg.setTitle("Xác Thực 2 Lớp (2FA)");
            dlg.setHeaderText("🔐 Tài khoản '" + username + "' đang bật Google Authenticator");

            ButtonType verifyBtnType = new ButtonType("Xác nhận OTP", ButtonBar.ButtonData.OK_DONE);
            dlg.getDialogPane().getButtonTypes().addAll(verifyBtnType, ButtonType.CANCEL);

            VBox box = new VBox(10);
            box.setPadding(new Insets(12));
            box.setPrefWidth(360);

            Label lblHint = new Label("Mở ứng dụng Google Authenticator trên điện thoại và nhập mã 6 số:");
            lblHint.setWrapText(true);

            TextField txtOtp = new TextField();
            txtOtp.setPromptText("Nhập 6 chữ số OTP (VD: 482910)");
            txtOtp.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-alignment: CENTER;");

            Label lblDlgErr = new Label(inlineError != null ? inlineError : "");
            lblDlgErr.setStyle("-fx-text-fill: #e74c3c; -fx-font-size: 12px;");
            lblDlgErr.setWrapText(true);
            lblDlgErr.setVisible(inlineError != null);
            lblDlgErr.setManaged(inlineError != null);

            box.getChildren().addAll(lblHint, txtOtp, lblDlgErr);
            dlg.getDialogPane().setContent(box);
            Platform.runLater(txtOtp::requestFocus);

            dlg.setResultConverter(btn -> btn == verifyBtnType ? txtOtp.getText().trim() : null);

            Optional<String> result = dlg.showAndWait();
            if (result.isEmpty()) {
                showError("Đã hủy xác minh 2FA.");
                return;
            }

            String otp = result.get();
            if (!otp.matches("\\d{6}")) {
                inlineError = "Vui lòng nhập đủ 6 chữ số OTP.";
                continue;
            }

            try {
                Map<String, String> verifyData = new HashMap<>();
                verifyData.put("preAuthToken", preAuthToken);
                verifyData.put("code", otp);
                Response vResp = client.sendRequest(new Request("VERIFY_2FA", verifyData));
                if ("SUCCESS".equals(vResp.getStatus())) {
                    User user = client.convertData(vResp.getData(), User.class);
                    client.setSessionToken(user.getSessionToken());
                    openMainWindow(user);
                    return;
                } else {
                    inlineError = vResp.getMessage();
                    if (inlineError != null && inlineError.contains("hết hạn")) {
                        showError(inlineError);
                        return;
                    }
                }
            } catch (IOException ex) {
                showError("Lỗi kết nối khi xác thực 2FA: " + ex.getMessage());
                return;
            }
        }
    }

    private void showError(String msg) {
        lblError.setStyle("-fx-text-fill: #e74c3c;");
        lblError.setText(msg);
    }

    private void showSuccess(String msg) {
        lblError.setStyle("-fx-text-fill: #27ae60;");
        lblError.setText(msg);
    }

    private void openMainWindow(User user) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/library/client/views/MainView.fxml"));
            Parent root = loader.load();

            MainController controller = loader.getController();
            controller.initUser(user);

            Stage stage = (Stage) btnLogin.getScene().getWindow();
            stage.setTitle("Quản Lý Thư Viện - " + user.getFullName() + " (" + user.getRole() + ")");
            stage.setScene(new Scene(root, 1100, 720));
            stage.setResizable(true);
            stage.setMinWidth(1000);
            stage.setMinHeight(650);
            stage.centerOnScreen();
        } catch (IOException e) {
            e.printStackTrace();
            showError("Lỗi khởi tạo giao diện chính: " + e.getMessage());
        }
    }
}
