package com.secres.secresmail;

import java.awt.Desktop;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

import org.jdesktop.swingx.JXLoginPane;
import org.jdesktop.swingx.auth.LoginAdapter;
import org.jdesktop.swingx.auth.LoginEvent;
import org.jdesktop.swingx.auth.LoginListener;
import org.jdesktop.swingx.auth.LoginService;

import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.util.SystemInfo;

public class Main {

	private static final String HOST = "imap.gmail.com";
	private static LoginListener loginListener;
	private static JXLoginPane loginPane;
	private static JXLoginPane.JXLoginFrame loginDialog;

	public static void main(String[] args) {
		System.setProperty("apple.laf.useScreenMenuBar", "true");
		System.setProperty("apple.awt.application.name", "SecresMail");
		System.setProperty("apple.awt.application.appearance", "system");
		System.setProperty("apple.awt.antialiasing", "true");
		System.setProperty("apple.awt.textantialiasing", "true");

		if(SystemInfo.isMacOS) {
			try {
				SwingUtilities.invokeLater(() -> {
					Desktop desktop = Desktop.getDesktop();

					desktop.setAboutHandler(e -> {
						JOptionPane.showMessageDialog(View.getFrame(), "About Dialog", "About SecresMail", JOptionPane.PLAIN_MESSAGE);
					});
					desktop.setPreferencesHandler(e -> {
						JOptionPane.showMessageDialog(View.getFrame(), "Preferences", "Preferences", JOptionPane.INFORMATION_MESSAGE);
					});
					desktop.setQuitHandler((e, r) -> {
						System.exit(0);
					});
				});
			} catch (Exception e) {
				e.printStackTrace();
			}
		}

		SwingUtilities.invokeLater(() -> {
			FlatLightLaf.install();
			setupLoginPane();
			createLoginDialog();
		});
	}

	private static void setupLoginPane() {
		loginPane = new JXLoginPane();

		// Tìm đoạn này trong Main.java
		LoginService loginService = new LoginService() {
			@Override
			public boolean authenticate(String name, char[] password, String server) throws Exception {
				try {
					// GỌI XÁC THỰC THẬT: Kiểm tra kết nối IMAP trước khi cho phép vào
					Model.validateCredentials(HOST, name, String.valueOf(password));
					return true;
				} catch (Exception e) {
					// Nếu sai mật khẩu ứng dụng hoặc lỗi mạng, ném lỗi để JXLoginPane hiển thị
					throw new Exception("Đăng nhập thất bại: " + e.getMessage());
				}
			}
		};

		loginListener = new LoginAdapter() {
			@Override
			public void loginSucceeded(LoginEvent source) {
				try {
					// 1. Tạo View TRƯỚC khi đóng Login để đảm bảo View chạy được
					View mainView = new View();

					// 2. Khởi tạo Model
					new Model(HOST, loginPane.getUserName(), String.valueOf(loginPane.getPassword()));

					// 3. Nếu mọi thứ ổn thì mới đóng cửa sổ Login
					if(loginDialog != null) {
						loginDialog.dispose();
						loginDialog = null;
					}
				} catch (Throwable t) {
					// BẪY LỖI: Nếu View.java bị crash do thiếu JavaFX, nó sẽ hiện thông báo thay vì tắt app
					t.printStackTrace();
					JOptionPane.showMessageDialog(null,
							"Lỗi khởi động giao diện chính. Kiểm tra thư viện JavaFX!\nChi tiết: " + t.toString(),
							"Lỗi Hệ Thống",
							JOptionPane.ERROR_MESSAGE);
				}
			}

			@Override
			public void loginFailed(LoginEvent source) {
				// Không cần gọi setupLoginPane() ở đây vì JXLoginPane sẽ tự giữ cửa sổ để nhập lại
			}
		};

		loginService.addLoginListener(loginListener);
		loginPane.setLoginService(loginService);
	}

	private static void createLoginDialog() {
		if(loginDialog != null) {
			loginDialog.dispose();
			loginDialog = null;
		}

		loginDialog = new JXLoginPane.JXLoginFrame(loginPane);
		loginDialog.addWindowListener(new WindowAdapter() {
			@Override
			public void windowClosing(WindowEvent e) {
				System.exit(0);
			}
		});
		loginDialog.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
		loginDialog.setVisible(true);
	}

	public static void logout() {
		int choice = JOptionPane.showConfirmDialog(
				View.getFrame(),
				"Bạn có chắc chắn muốn đăng xuất?",
				"Xác nhận đăng xuất",
				JOptionPane.YES_NO_OPTION,
				JOptionPane.QUESTION_MESSAGE
		);

		if(choice != JOptionPane.YES_OPTION) {
			return;
		}

		Model.logout();

		if(View.getFrame() != null) {
			View.getFrame().dispose();
		}

		SwingUtilities.invokeLater(() -> {
			setupLoginPane();
			createLoginDialog();
		});
	}

	public static LoginListener getLoginListener() {
		return loginListener;
	}

}
