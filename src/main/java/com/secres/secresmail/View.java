package com.secres.secresmail;

import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;

import jakarta.mail.*;
import jakarta.mail.internet.MimeUtility;
import org.jdesktop.swingx.JXTable;

import com.formdev.flatlaf.util.SystemInfo;

import javafx.application.Platform;
import javafx.embed.swing.JFXPanel;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.scene.web.WebView;

import javax.swing.table.DefaultTableModel; // Giải quyết lỗi DefaultTableModel
import jakarta.mail.Message;               // Giải quyết lỗi Message
import jakarta.mail.Address;               // Giải quyết lỗi Address
import jakarta.mail.Flags;                 // Giải quyết lỗi Flags

public class View {

	private static final Color APP_BG = new Color(240, 243, 247);
	private static final Color SIDEBAR_BG = new Color(245, 247, 250);
	private static final Color HEADER_BG = new Color(28, 36, 48);
	private static final Color ACCENT = new Color(53, 119, 242);
	private static final Color CARD_BORDER = new Color(224, 229, 235);
	private static final Color TEXT_DARK = new Color(40, 45, 52);
	private static final Color TEXT_MUTED = new Color(96, 104, 114);
	private static final Color SELECTED_BG = new Color(225, 238, 255);
	private static final Color ROW_ALT_BG = new Color(250, 251, 252);
	private static final String EMPTY_HTML =
			"<html><body style='font-family:Segoe UI,Arial,sans-serif; color:#5f6b7a; padding:28px;'>"
					+ "<div style='font-size:20px; font-weight:600; margin-bottom:10px;'>No message selected</div>"
					+ "<div>Select an email from the inbox to preview it here.</div>"
					+ "</body></html>";

	private static JFrame frame;
	private static JXTable mailTable;


	private WebView view;
	private JFXPanel contentPanel;
	private JSplitPane mainSplitPane;
	private JSplitPane readerSplitPane;
//	private JList<Object> attachmentsList;
	private JPanel attachmentsContainer;
	private JLabel subjectValueLabel;
	private JLabel fromValueLabel;
	private JLabel dateValueLabel;
	private JLabel attachmentsValueLabel;
	private JLabel statusLabel;

	private List<JCheckBox> attachmentCheckBoxes = new ArrayList<>();
	private List<BodyPart> currentAttachmentParts = new ArrayList<>();
	private static List<AttachmentInfo> currentAttachments = new ArrayList<>();
	// Method để View lấy danh sách này
	public static List<AttachmentInfo> getCurrentAttachments() {
		return currentAttachments;
	}


	private static File lastDownloadDir;
	private static String currentFolder = "INBOX"; // Theo dõi folder hiện tại

	public View() {
		createAndShowGUI();
	}

	private void createAndShowGUI() {
		frame = new JFrame("SecresMail");
		frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
		frame.addWindowListener(new WindowAdapter() {
			@Override
			public void windowClosing(WindowEvent e) {
				Main.logout();
			}
		});

		JPanel root = new JPanel(new BorderLayout());
		root.setBackground(APP_BG);

		root.add(createHeaderBar(), BorderLayout.NORTH);
		root.add(createCenterArea(), BorderLayout.CENTER);
		root.add(createStatusBar(), BorderLayout.SOUTH);

		frame.setContentPane(root);
		frame.setJMenuBar(createMenuBar());

		configureWindowIcon();

		frame.setMinimumSize(new Dimension(1200, 760));
		frame.setSize(1440, 900);
		frame.setLocationRelativeTo(null);
		frame.setVisible(true);
	}

	private JPanel createHeaderBar() {
	    JPanel header = new JPanel(new BorderLayout(14, 0));
	    header.setBackground(HEADER_BG);
	    header.setBorder(new EmptyBorder(14, 18, 14, 18));

	    JPanel brandPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
	    brandPanel.setOpaque(false);

	    JLabel brand = new JLabel("SecresMail");
	    brand.setForeground(Color.WHITE);
	    brand.setFont(new Font("Segoe UI", Font.BOLD, 20));

	    JLabel badge = new JLabel("webmail");
	    badge.setForeground(new Color(190, 200, 215));
	    badge.setFont(new Font("Segoe UI", Font.PLAIN, 12));

	    brandPanel.add(brand);
	    brandPanel.add(badge);

	    // === THÊM: Thanh search ===
	    JPanel searchPanel = createSearchPanel();
	    // === HẾT THÊM ===

	    JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
	    actionPanel.setOpaque(false);

	    JButton refreshButton = createHeaderButton("🔄 Refresh");
	    // Trong hàm createHeaderBar(), tìm đoạn refreshButton.addActionListener:
	    refreshButton.addActionListener(e -> {
			statusLabel.setText("Refreshing " + currentFolder + "...");
			new Thread(() -> {
				// Gọi loadFolderByAlias để tự nhận diện lại tên folder thật (Sent, Trash...)
				Model.loadFolderByAlias(currentFolder);
				SwingUtilities.invokeLater(() -> statusLabel.setText("Refreshed"));
			}).start();
		});

		JButton deleteButton = new JButton("🗑 Delete");
		deleteButton.setBackground(ACCENT);
		deleteButton.setForeground(Color.WHITE);
		deleteButton.setFocusPainted(false);
		deleteButton.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
		deleteButton.setFont(new Font("Segoe UI", Font.BOLD, 13));
		deleteButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
		
		deleteButton.addActionListener(e -> {
			int selectedRow = mailTable.getSelectedRow();
			if(selectedRow < 0) {
				JOptionPane.showMessageDialog(frame, "Please select an email first!", "Info", JOptionPane.INFORMATION_MESSAGE);
				return;
			}
			
			// Kiểm tra nếu đang ở Trash folder
			boolean isTrash = currentFolder.toLowerCase().contains("trash") || 
							  currentFolder.toLowerCase().contains("thùng rác");
			
			if(isTrash) {
				// Ở Trash: hiển thị dialog lựa chọn giữa Restore hay Delete Permanently
				String[] options = {"Restore", "Delete Permanently", "Cancel"};
				int choice = JOptionPane.showOptionDialog(
					frame,
					"What do you want to do with this email?",
					"Trash Options",
					JOptionPane.YES_NO_CANCEL_OPTION,
					JOptionPane.QUESTION_MESSAGE,
					null,
					options,
					options[2]
				);
				
				if(choice == 0) { // Restore
					Model.restoreMessage(selectedRow);
					statusLabel.setText("Email restored to Inbox");
				} else if(choice == 1) { // Delete Permanently
					int confirm = JOptionPane.showConfirmDialog(
						frame,
						"This action cannot be undone. Delete permanently?",
						"Confirm Permanent Delete",
						JOptionPane.YES_NO_OPTION,
						JOptionPane.WARNING_MESSAGE
					);
					if(confirm == JOptionPane.YES_OPTION) {
						Model.deletePermanently(selectedRow);
						statusLabel.setText("Email deleted permanently");
					}
				}
			} else {
				// Ở folder khác: xóa (di chuyển sang Trash)
				int confirm = JOptionPane.showConfirmDialog(
					frame,
					"Delete this email?",
					"Confirm",
					JOptionPane.YES_NO_OPTION
				);
				if(confirm == JOptionPane.YES_OPTION) {
					Model.deleteMessage(selectedRow);
					statusLabel.setText("Email moved to Trash");
				}
			}
		});

		JButton composeButton = createHeaderButton("✉ Compose");
		composeButton.addActionListener(e -> new HTMLDocumentEditor());

		JButton logoutButton = createHeaderButton("🚪 Logout");
		logoutButton.addActionListener(e -> Main.logout());

		actionPanel.add(refreshButton);
//		actionPanel.add(deleteButton);
		actionPanel.add(composeButton);
		actionPanel.add(logoutButton);

		header.add(brandPanel, BorderLayout.WEST);
		header.add(searchPanel, BorderLayout.CENTER);  // === THÊM ===
	    header.add(actionPanel, BorderLayout.EAST);

	    return header;
	}

	private JPanel createSearchPanel() {
		JPanel searchPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
		searchPanel.setOpaque(false);

		JTextField searchField = new JTextField(24);
		// Sử dụng Font.SANS_SERIF để Java tự chọn font tiếng Việt tốt nhất trên hệ thống
		searchField.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
		searchField.setBackground(Color.WHITE);
		searchField.setForeground(TEXT_DARK);

		searchField.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(new Color(200, 210, 220)),
				new EmptyBorder(6, 10, 6, 10)));
		searchField.setPreferredSize(new Dimension(280, 32));

		// Dùng text thay cho icon nếu icon bị lỗi hiển thị ô vuông
		JButton searchBtn = new JButton("Tìm kiếm");
		searchBtn.setBackground(ACCENT);
		searchBtn.setForeground(Color.WHITE);
		searchBtn.setFocusPainted(false);
		searchBtn.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 14));
		searchBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
		searchBtn.setCursor(new Cursor(Cursor.HAND_CURSOR));

		JButton clearBtn = new JButton("X");
		clearBtn.setBackground(new Color(200, 100, 100));
		clearBtn.setForeground(Color.WHITE);
		clearBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));

		searchBtn.addActionListener(e -> performSearch(searchField.getText()));
		searchField.addKeyListener(new KeyAdapter() {
			@Override
			public void keyPressed(KeyEvent e) {
				if (e.getKeyCode() == KeyEvent.VK_ENTER) {
					performSearch(searchField.getText());
				}
			}
		});

		clearBtn.addActionListener(e -> {
			searchField.setText("");
			SearchFilter.clearSearch();
			statusLabel.setText("Đã xóa tìm kiếm");
		});

		searchPanel.add(searchField);
		searchPanel.add(searchBtn);
		searchPanel.add(clearBtn);

		return searchPanel;
	}

	// === THÊM HÀM: Thực hiện tìm kiếm ===
	private void performSearch(String keyword) {
	    if (keyword == null || keyword.trim().isEmpty()) {
	        JOptionPane.showMessageDialog(frame, "Vui lòng nhập từ khóa tìm kiếm!", 
	            "Cảnh báo", JOptionPane.WARNING_MESSAGE);
	        return;
	    }

	    Message[] allMessages = Model.getMessages();
	    if (allMessages == null || allMessages.length == 0) {
	        JOptionPane.showMessageDialog(frame, "Không có email để tìm kiếm!", 
	            "Thông tin", JOptionPane.INFORMATION_MESSAGE);
	        return;
	    }

	    new Thread(() -> {
	        // Gọi hàm tìm kiếm trong SearchFilter
	        // ✅ FIX: Chuẩn hóa keyword (xóa dấu, chuyển thường) để tìm tiếng Việt chính xác
	        List<Integer> results = SearchFilter.searchEmails(allMessages, keyword);

	        SwingUtilities.invokeLater(() -> {
	            if (results.isEmpty()) {
	                JOptionPane.showMessageDialog(frame, 
	                    "Không tìm thấy email phù hợp: \"" + keyword + "\"", 
	                    "Kết quả tìm kiếm", JOptionPane.INFORMATION_MESSAGE);
	                SearchFilter.clearSearch();
	                statusLabel.setText("Không tìm thấy");
	            } else {
	                // Cập nhật bảng với kết quả tìm kiếm
	                updateTableWithSearchResults(results, allMessages);
	                statusLabel.setText("Tìm thấy " + results.size() + " email(s)");
	            }
	        });
	    }).start();
	}

//	private void updateTableWithSearchResults(List<Integer> resultIndexes, Message[] allMessages) {
//		DefaultTableModel model = (DefaultTableModel) Model.getModel();
//		if (model == null) return;
//		model.setRowCount(0);
//
//		List<Message> currentFilterResults = new ArrayList<>(); // Danh sách chứa Message đã lọc
//
//		for (int i = allMessages.length - 1; i >= 0; i--) {
//			if (resultIndexes.contains(i)) {
//				try {
//					Message msg = allMessages[i];
//					currentFilterResults.add(msg); // Lưu Message này lại
//
//					// Thực hiện addRow như cũ
//					model.addRow(new Object[]{
//							msg.getSubject(),
//							msg.isSet(Flags.Flag.SEEN),
//							false,
//							Model.getCorrespondent(currentFilterResults.size() - 1), // Dùng index mới
//							msg.getSentDate()
//					});
//				} catch (Exception e) { e.printStackTrace(); }
//			}
//		}
//		// Cập nhật danh sách này vào Model
//		Model.setDisplayMessages(currentFilterResults);
//	}

	private void updateTableWithSearchResults(List<Integer> resultIndexes, Message[] allMessages) {
		DefaultTableModel tableModel = (DefaultTableModel) Model.getModel();
		if (tableModel == null) return;
		tableModel.setRowCount(0); // Xóa trắng bảng

		List<Message> currentFilterResults = new ArrayList<>();
		SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy HH:mm"); // Định dạng ngày giờ chi tiết

		// Duyệt ngược để email mới nhất lên đầu
		for (int i = allMessages.length - 1; i >= 0; i--) {
			if (resultIndexes.contains(i)) {
				try {
					Message msg = allMessages[i];
					currentFilterResults.add(msg);

					// Lấy thông tin người gửi trực tiếp từ msg
					Address[] fromAddrs = msg.getFrom();
					String sender = (fromAddrs != null && fromAddrs.length > 0) ? fromAddrs[0].toString() : "Unknown";

					// Decode subject và sender nếu có tiếng Việt/Mime encoding
					String subject = msg.getSubject();
					if (subject != null) subject = MimeUtility.decodeText(subject);
					sender = MimeUtility.decodeText(sender);

					// Thêm vào bảng với dữ liệu đã xử lý
					tableModel.addRow(new Object[]{
							subject,
							msg.isSet(Flags.Flag.SEEN),
							false, // Attachment placeholder
							sender,
							df.format(msg.getSentDate()) // Hiển thị đúng ngày, đúng thời gian
					});
				} catch (Exception e) {
					e.printStackTrace();
				}
			}
		}
		// QUAN TRỌNG: Cập nhật danh sách này để loadSelectedMessage (hàng i) khớp với Message i
		Model.setDisplayMessages(currentFilterResults);
	}

	private JButton createHeaderButton(String text) {
		JButton button = new JButton(text);
		button.setBackground(ACCENT);
		button.setForeground(Color.WHITE);
		button.setFocusPainted(false);
		button.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
		button.setFont(new Font("Segoe UI", Font.BOLD, 13));
		button.setCursor(new Cursor(Cursor.HAND_CURSOR));
		return button;
	}

	private JPanel createCenterArea() {
		JPanel sidebar = createSidebar();
		JPanel mailArea = createMailArea();

		mainSplitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, sidebar, mailArea);
		mainSplitPane.setContinuousLayout(true);
		mainSplitPane.setDividerSize(6);
		mainSplitPane.setResizeWeight(0.18);
		mainSplitPane.setBorder(BorderFactory.createEmptyBorder());

		JPanel wrapper = new JPanel(new BorderLayout());
		wrapper.setBackground(APP_BG);
		wrapper.setBorder(new EmptyBorder(16, 16, 16, 16));
		wrapper.add(mainSplitPane, BorderLayout.CENTER);

		return wrapper;
	}

	private JPanel createSidebar() {
		JPanel sidebar = new JPanel();
		sidebar.setBackground(SIDEBAR_BG);
		sidebar.setBorder(new EmptyBorder(16, 16, 16, 16));
		sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));

		sidebar.add(createSidebarCard());
		sidebar.add(Box.createVerticalStrut(16));
		sidebar.add(createSectionLabel("Folders"));
		sidebar.add(Box.createVerticalStrut(8));
		sidebar.add(createNavItem("Inbox", true));
		sidebar.add(Box.createVerticalStrut(6));
		sidebar.add(createNavItem("Starred", false));
		sidebar.add(Box.createVerticalStrut(6));
		sidebar.add(createNavItem("Sent", false));
		sidebar.add(Box.createVerticalStrut(6));
		sidebar.add(createNavItem("Drafts", false));
		sidebar.add(Box.createVerticalStrut(6));
		sidebar.add(createNavItem("Trash", false));
		sidebar.add(Box.createVerticalGlue());
		sidebar.add(createSidebarHint());

		return sidebar;
	}

	private JPanel createSidebarCard() {
		JPanel card = new JPanel();
		card.setAlignmentX(Component.LEFT_ALIGNMENT);
		card.setBackground(Color.WHITE);
		card.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(CARD_BORDER),
				new EmptyBorder(16, 16, 16, 16)));
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));

		JLabel title = new JLabel("SecresMail");
		title.setForeground(TEXT_DARK);
		title.setFont(new Font("Segoe UI", Font.BOLD, 18));
		title.setAlignmentX(Component.LEFT_ALIGNMENT);

		JLabel subtitle = new JLabel("Secure email inbox");
		subtitle.setForeground(TEXT_MUTED);
		subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 12));
		subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);

		card.add(title);
		card.add(Box.createVerticalStrut(4));
		card.add(subtitle);

		return card;
	}

	private JLabel createSectionLabel(String text) {
		JLabel label = new JLabel(text);
		label.setAlignmentX(Component.LEFT_ALIGNMENT);
		label.setForeground(TEXT_MUTED);
		label.setFont(new Font("Segoe UI", Font.BOLD, 12));
		label.setBorder(new EmptyBorder(0, 4, 0, 0));
		return label;
	}

	private JPanel createNavItem(String title, boolean active) {
		JPanel item = new JPanel(new BorderLayout());
		item.setAlignmentX(Component.LEFT_ALIGNMENT);
		item.setCursor(new Cursor(Cursor.HAND_CURSOR));

		JLabel label = new JLabel(title);
		label.setBorder(new EmptyBorder(8, 12, 8, 12));
		item.add(label, BorderLayout.WEST);

		item.setBackground(active ? SELECTED_BG : SIDEBAR_BG);

		item.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent evt) {
				// SỬA TẠI ĐÂY: Cập nhật tên cửa sổ hiển thị
				currentFolder = title;

				JPanel mailArea = (JPanel) mainSplitPane.getRightComponent();
				JSplitPane mailAreaSplit = (JSplitPane) mailArea.getComponent(0);
				JPanel actualInboxPanel = (JPanel) mailAreaSplit.getLeftComponent();

				JLabel titleLabel = (JLabel) actualInboxPanel.getClientProperty("titleLabel");
				JLabel subtitleLabel = (JLabel) actualInboxPanel.getClientProperty("subtitleLabel");

				if(titleLabel != null) titleLabel.setText(title); // Hiển thị đúng tên cửa sổ
				if(subtitleLabel != null) subtitleLabel.setText("Messages in " + title);

				Model.loadFolderByAlias(title);
			}

			@Override
			public void mouseEntered(MouseEvent e) {
				if(!active) item.setBackground(new Color(235, 240, 245));
			}

			@Override
			public void mouseExited(MouseEvent e) {
				if(!active) item.setBackground(SIDEBAR_BG);
			}
		});


		return item;
	}

	private JPanel createSidebarHint() {
		JPanel hint = new JPanel(new BorderLayout());
		hint.setAlignmentX(Component.LEFT_ALIGNMENT);
		hint.setBackground(Color.WHITE);
		hint.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(CARD_BORDER),
				new EmptyBorder(14, 14, 14, 14)));

		JLabel title = new JLabel("Quick action");
		title.setForeground(TEXT_DARK);
		title.setFont(new Font("Segoe UI", Font.BOLD, 13));

		JLabel text = new JLabel("Use Compose to write a new message.");
		text.setForeground(TEXT_MUTED);
		text.setFont(new Font("Segoe UI", Font.PLAIN, 12));

		JPanel content = new JPanel();
		content.setOpaque(false);
		content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
		content.add(title);
		content.add(Box.createVerticalStrut(4));
		content.add(text);

		hint.add(content, BorderLayout.CENTER);
		return hint;
	}

	private JPanel createMailArea() {
		JPanel mailArea = new JPanel(new BorderLayout());
		mailArea.setBackground(APP_BG);
		mailArea.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));

		JPanel inboxPanel = createInboxPanel();
		JPanel readerPanel = createReaderPanel();

		JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, inboxPanel, readerPanel);
		split.setContinuousLayout(true);
		split.setDividerSize(6);
		split.setResizeWeight(0.36);
		split.setBorder(BorderFactory.createEmptyBorder());

		readerSplitPane = split;
		mailArea.add(split, BorderLayout.CENTER);

		return mailArea;
	}

	private JPanel createInboxPanel() {
		JPanel panel = new JPanel(new BorderLayout(0, 12));
		panel.setBackground(Color.WHITE);
		panel.setBorder(new EmptyBorder(16, 16, 16, 16));

		JPanel titleRow = new JPanel(new BorderLayout());
		titleRow.setOpaque(false);

		JLabel title = new JLabel("Inbox");
		title.setForeground(TEXT_DARK);
		title.setFont(new Font("Segoe UI", Font.BOLD, 22));

		JLabel subtitle = new JLabel("Latest messages");
		subtitle.setForeground(TEXT_MUTED);
		subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 12));

		JPanel titleStack = new JPanel();
		titleStack.setOpaque(false);
		titleStack.setLayout(new BoxLayout(titleStack, BoxLayout.Y_AXIS));
		titleStack.add(title);
		titleStack.add(Box.createVerticalStrut(2));
		titleStack.add(subtitle);

		titleRow.add(titleStack, BorderLayout.WEST);

		JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
		actionPanel.setOpaque(false);

		JButton editButton = new JButton("✏ Edit");
		editButton.setBackground(ACCENT);
		editButton.setForeground(Color.WHITE);
		editButton.setFocusPainted(false);
		editButton.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
		editButton.setFont(new Font("Segoe UI", Font.BOLD, 12));
		editButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
		editButton.setVisible(true); // Mặc định luôn hiển thị

		// Trong View.java -> createInboxPanel()
		editButton.addActionListener(e -> {
			int selectedViewRow = mailTable.getSelectedRow();
			if(selectedViewRow < 0) {
				JOptionPane.showMessageDialog(frame, "Please select an email first!", "Info", JOptionPane.INFORMATION_MESSAGE);
				return;
			}

			int selectedModelRow = mailTable.convertRowIndexToModel(selectedViewRow);
			String folder = currentFolder.toLowerCase();
			JPopupMenu popup = new JPopupMenu();

			if (folder.equals("drafts")) {
				// Drafts: Chỉnh sửa email & Move to Trash
				JMenuItem editItem = new JMenuItem("Edit & Send");
				JMenuItem trashItem = new JMenuItem("Move to Trash");

				editItem.addActionListener(ev -> {
					String to = Model.getDraftRecipient(selectedModelRow);
					String subject = Model.getDraftSubject(selectedModelRow);
					String content = Model.getDraftContent(selectedModelRow);
					new HTMLDocumentEditor(to, subject, content, selectedModelRow);
				});

				trashItem.addActionListener(ev -> Model.deleteMessage(selectedModelRow));

				popup.add(editItem);
				popup.add(trashItem);

			} else if (folder.contains("trash") || folder.contains("thùng rác")) {
				// Trash: Restore & Delete Permanently
				JMenuItem restoreItem = new JMenuItem("Restore Email");
				JMenuItem deletePermItem = new JMenuItem("Delete Permanently");

				restoreItem.addActionListener(ev -> Model.restoreMessage(selectedModelRow));
				deletePermItem.addActionListener(ev -> {
					int confirm = JOptionPane.showConfirmDialog(frame, "Xóa vĩnh viễn thư này?", "Confirm", JOptionPane.YES_NO_OPTION);
					if(confirm == JOptionPane.YES_OPTION) Model.deletePermanently(selectedModelRow);
				});

				popup.add(restoreItem);
				popup.add(deletePermItem);

			} else {
				// Inbox, Sent, Starred: Move to Trash, Reply, Forward
				JMenuItem trashItem = new JMenuItem("Move to Trash");
				JMenuItem replyItem = new JMenuItem("Reply");
				JMenuItem forwardItem = new JMenuItem("Forward");

				trashItem.addActionListener(ev -> Model.deleteMessage(selectedModelRow));
				replyItem.addActionListener(ev -> {
					String from = Model.getCorrespondent(selectedModelRow);
					String subject = "Re: " + Model.getDraftSubject(selectedModelRow);
					new HTMLDocumentEditor(from, subject, "");
				});

				forwardItem.addActionListener(ev -> {
					String subject = "Fwd: " + Model.getDraftSubject(selectedModelRow);
					String content = "<br><br>--- Forwarded message ---<br>" + Model.getDraftContent(selectedModelRow);
					new HTMLDocumentEditor("", subject, content); // Mở cửa sổ soạn thảo để chuyển tiếp[cite: 2]
				});

				popup.add(replyItem);
				popup.add(forwardItem);
				popup.addSeparator();
				popup.add(trashItem);
			}
			popup.show(editButton, 0, editButton.getHeight());
		});

		actionPanel.add(editButton);
		titleRow.add(actionPanel, BorderLayout.EAST);

		panel.add(titleRow, BorderLayout.NORTH);

		mailTable = new JXTable() {
			private static final long serialVersionUID = 7038819780398948914L;

			@Override
			public void changeSelection(int rowIndex, int columnIndex, boolean toggle, boolean extend) {
				if(convertColumnIndexToModel(columnIndex) == 1) {
					return;
				}
				super.changeSelection(rowIndex, columnIndex, toggle, extend);
			}
		};

		configureMailTable();

		JScrollPane tableScrollPane = new JScrollPane(mailTable);
		tableScrollPane.setBorder(BorderFactory.createLineBorder(CARD_BORDER));
		tableScrollPane.getViewport().setBackground(Color.WHITE);

		panel.add(tableScrollPane, BorderLayout.CENTER);
		
		panel.putClientProperty("editButton", editButton);
		panel.putClientProperty("titleLabel", title);
		panel.putClientProperty("subtitleLabel", subtitle);

		return panel;
	}

	private void configureMailTable() {
		try {
			mailTable.setAutoCreateRowSorter(true);
		} catch(Exception e) {
			/* ignore sorting issues */ }

		mailTable.setCellSelectionEnabled(true);
		mailTable.setRowSelectionAllowed(true);
		mailTable.setColumnSelectionAllowed(true);
		mailTable.setShowGrid(false);
		mailTable.setShowHorizontalLines(false);
		mailTable.setShowVerticalLines(false);
		mailTable.setIntercellSpacing(new Dimension(0, 0));
		mailTable.setFillsViewportHeight(true);
		mailTable.setRowHeight(34);
		mailTable.setBackground(Color.WHITE);
		mailTable.setSelectionBackground(SELECTED_BG);
		mailTable.setSelectionForeground(TEXT_DARK);
		mailTable.setFont(new Font("Segoe UI", Font.PLAIN, 13));
		mailTable.setGridColor(new Color(235, 239, 244));

		if(mailTable.getTableHeader() != null) {
			mailTable.getTableHeader().setReorderingAllowed(false);
			mailTable.getTableHeader().setBackground(new Color(247, 248, 250));
			mailTable.getTableHeader().setForeground(TEXT_DARK);
			mailTable.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 13));
		}

		mailTable.setDefaultRenderer(String.class, createMailRenderer(false));
		mailTable.setDefaultRenderer(Date.class, createMailRenderer(true));
		mailTable.setDefaultRenderer(Boolean.class, createBooleanRenderer());

		class ForcedListSelectionModel extends DefaultListSelectionModel {
			private static final long serialVersionUID = -8193032676014906509L;

			public ForcedListSelectionModel() {
				setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
			}

			@Override
			public void clearSelection() {
				super.clearSelection();
			}

			@Override
			public void removeSelectionInterval(int index0, int index1) {
			}
		}

		mailTable.setSelectionModel(new ForcedListSelectionModel());

		mailTable.getColumnModel().setSelectionModel(new DefaultListSelectionModel() {
			private static final long serialVersionUID = 5039886252977060577L;

			@Override
			public boolean isSelectedIndex(int index) {
				return mailTable.convertColumnIndexToModel(index) != 1 && mailTable.convertColumnIndexToModel(index) != 2;
			}
		});

		// Sửa trong View.java -> configureMailTable
		mailTable.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting()) {
				// Chỉ gọi duy nhất hàm này của bạn
				loadSelectedMessage();
			}
		});
	}

	private DefaultTableCellRenderer createMailRenderer(final boolean dateColumn) {
		return new DefaultTableCellRenderer() {
			private static final long serialVersionUID = 1L;

			@Override
			public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
														   boolean hasFocus, int row, int column) {

				// Định dạng ngày tháng nếu là cột Date
				if(dateColumn && value instanceof Date) {
					value = new SimpleDateFormat("dd MMM yyyy HH:mm").format((Date) value);
				}

				super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
				setBorder(noFocusBorder); // Xóa viền focus cho đẹp

				// Logic in đậm cho mail chưa đọc (Unread)
				try {
					int modelRow = table.convertRowIndexToModel(row);
					// Giả định cột 1 (index 1) trong Model của bạn là Boolean "Read/Seen"
					Object isSeen = table.getModel().getValueAt(modelRow, 1);
					boolean unread = (isSeen instanceof Boolean) && !((Boolean) isSeen);

					if (unread) {
						setFont(getFont().deriveFont(Font.BOLD));
					} else {
						setFont(getFont().deriveFont(Font.PLAIN));
					}
				} catch (Exception e) {
					/* Bỏ qua lỗi khi bảng đang cập nhật */
				}

				// Màu sắc dòng
				if (isSelected) {
					setBackground(SELECTED_BG);
					setForeground(TEXT_DARK);
				} else {
					setBackground(Color.WHITE);
					setForeground(TEXT_DARK);
				}

				return this;
			}
		};
	}

	private DefaultTableCellRenderer createBooleanRenderer() {
		return new DefaultTableCellRenderer() {
			private static final long serialVersionUID = 1L;

			@Override
			public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
														   boolean hasFocus, int row, int column) {
				JCheckBox checkBox = new JCheckBox();
				checkBox.setSelected(value instanceof Boolean && (Boolean) value);
				checkBox.setHorizontalAlignment(JCheckBox.CENTER);

				if(isSelected) {
					checkBox.setBackground(SELECTED_BG);
				} else {
					boolean unread = false;
					try {
						int modelRow = table.convertRowIndexToModel(row);
						Object flag = table.getModel().getValueAt(modelRow, 1);
						unread = flag instanceof Boolean && !((Boolean) flag);
					} catch(Exception ex) { }
					checkBox.setBackground(unread ? Color.WHITE : ROW_ALT_BG);
				}
				checkBox.setOpaque(true);
				return checkBox;
			}
		};
	}

	private JPanel createReaderPanel() {
		JPanel reader = new JPanel(new BorderLayout(0, 12));
		reader.setBackground(Color.WHITE);
		reader.setBorder(new EmptyBorder(16, 16, 16, 16));

		JPanel metaPanel = createMetaPanel();
		reader.add(metaPanel, BorderLayout.NORTH);

		contentPanel = createJavaFXPanel();

		JPanel attachmentsPanel = createAttachmentsPanel();

		readerSplitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, contentPanel, attachmentsPanel);
		readerSplitPane.setContinuousLayout(true);
		readerSplitPane.setDividerSize(6);
		readerSplitPane.setResizeWeight(0.82);
		readerSplitPane.setBorder(BorderFactory.createEmptyBorder());

		reader.add(readerSplitPane, BorderLayout.CENTER);

		return reader;
	}

	private JPanel createMetaPanel() {
		JPanel meta = new JPanel();
		meta.setOpaque(false);
		meta.setLayout(new BoxLayout(meta, BoxLayout.Y_AXIS));

		subjectValueLabel = new JLabel("No message selected");
		subjectValueLabel.setForeground(TEXT_DARK);
		subjectValueLabel.setFont(new Font("Segoe UI", Font.BOLD, 22));
		subjectValueLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

		JPanel infoRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 16, 0));
		infoRow.setOpaque(false);
		infoRow.setAlignmentX(Component.LEFT_ALIGNMENT);

		fromValueLabel = createMetaLabel("From: -");
		dateValueLabel = createMetaLabel("Date: -");
		attachmentsValueLabel = createMetaLabel("Attachments: 0");

		infoRow.add(fromValueLabel);
		infoRow.add(dateValueLabel);
		infoRow.add(attachmentsValueLabel);

		meta.add(subjectValueLabel);
		meta.add(Box.createVerticalStrut(8));
		meta.add(infoRow);

		return meta;
	}

	private JLabel createMetaLabel(String text) {
		JLabel label = new JLabel(text);
		label.setForeground(TEXT_MUTED);
		label.setFont(new Font("Segoe UI", Font.PLAIN, 12));
		return label;
	}

	private JPanel createAttachmentsPanel() {
		JPanel attachmentsPanel = new JPanel(new BorderLayout(0, 8));
		attachmentsPanel.setBackground(Color.WHITE);
		attachmentsPanel.setBorder(BorderFactory.createLineBorder(CARD_BORDER));

		JPanel header = new JPanel(new BorderLayout());
		header.setOpaque(true);
		header.setBackground(new Color(247, 248, 250));
		header.setBorder(new EmptyBorder(8, 12, 8, 12));

		JLabel title = new JLabel("Attachments");
		title.setForeground(TEXT_DARK);
		title.setFont(new Font("Segoe UI", Font.BOLD, 13));

		// Đổi thành nút Download Selected
		JButton downloadSelectedButton = new JButton("⬇ Download Selected");
		downloadSelectedButton.setFont(new Font("Segoe UI", Font.PLAIN, 11));
		downloadSelectedButton.setBackground(ACCENT);
		downloadSelectedButton.setForeground(Color.WHITE);
		downloadSelectedButton.setFocusPainted(false);
		downloadSelectedButton.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
		downloadSelectedButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
		downloadSelectedButton.addActionListener(e -> downloadSelectedAttachments());

		header.add(title, BorderLayout.WEST);
		header.add(downloadSelectedButton, BorderLayout.EAST);
		attachmentsPanel.add(header, BorderLayout.NORTH);

		// Khởi tạo container chứa checkbox
		attachmentsContainer = new JPanel();
		attachmentsContainer.setLayout(new BoxLayout(attachmentsContainer, BoxLayout.Y_AXIS));
		attachmentsContainer.setBackground(Color.WHITE);

		JScrollPane listScrollPane = new JScrollPane(attachmentsContainer);
		listScrollPane.setBorder(new EmptyBorder(5, 5, 5, 5));
		listScrollPane.getViewport().setBackground(Color.WHITE);

		attachmentsPanel.add(listScrollPane, BorderLayout.CENTER);
		return attachmentsPanel;
	}


	private void downloadSelectedAttachments() {
		if (attachmentCheckBoxes == null || attachmentCheckBoxes.isEmpty()) {
			JOptionPane.showMessageDialog(frame, "No attachments to download", "Info", JOptionPane.INFORMATION_MESSAGE);
			return;
		}

		List<Integer> selectedIndexes = new ArrayList<>();
		for (int i = 0; i < attachmentCheckBoxes.size(); i++) {
			if (attachmentCheckBoxes.get(i).isSelected()) {
				selectedIndexes.add(i);
			}
		}

		if (selectedIndexes.isEmpty()) {
			JOptionPane.showMessageDialog(frame, "Please select at least one file!", "Warning", JOptionPane.WARNING_MESSAGE);
			return;
		}

		File downloadDir = getDownloadFolder();
		if (downloadDir == null) return;

		// Hiển thị một ProgressDialog nếu cần, hoặc đơn giản là chạy thread ngầm
		new Thread(() -> {
			int successCount = 0;
			for (int index : selectedIndexes) {
				if (Model.downloadAttachment(index, downloadDir)) {
					successCount++;
				}
			}

			final int finalCount = successCount;
			SwingUtilities.invokeLater(() -> {
				JOptionPane.showMessageDialog(frame,
						"Downloaded " + finalCount + " of " + selectedIndexes.size() + " files to:\n" + downloadDir.getAbsolutePath(),
						"Download Complete",
						JOptionPane.INFORMATION_MESSAGE);
			});
		}).start();
	}

	// 1. XÓA hàm downloadAttachment(int index) cũ (nếu còn)
	// 2. GIỮ LẠI hàm getDownloadFolder()
	private File getDownloadFolder() {
		JFileChooser chooser = new JFileChooser();
		chooser.setDialogTitle("Chọn thư mục lưu file đính kèm");
		chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);

		if(lastDownloadDir != null && lastDownloadDir.exists()) {
			chooser.setCurrentDirectory(lastDownloadDir);
		} else {
			String home = System.getProperty("user.home");
			File downloads = new File(home, "Downloads");
			if(downloads.exists()) {
				chooser.setCurrentDirectory(downloads);
			} else {
				chooser.setCurrentDirectory(new File(home));
			}
		}

		int result = chooser.showOpenDialog(frame);
		if (result == JFileChooser.APPROVE_OPTION) {
			lastDownloadDir = chooser.getSelectedFile();
			return lastDownloadDir;
		}
		return null;
	}

	public static void loadAttachments(Message message) throws Exception {
		currentAttachments.clear(); // Xóa danh sách cũ của email trước đó

		if (message.isMimeType("multipart/*")) {
			Multipart multipart = (Multipart) message.getContent();
			for (int i = 0; i < multipart.getCount(); i++) {
				BodyPart bodyPart = multipart.getBodyPart(i);

				// Kiểm tra xem part này có phải là file đính kèm không
				if (Part.ATTACHMENT.equalsIgnoreCase(bodyPart.getDisposition()) ||
						(bodyPart.getFileName() != null && !bodyPart.getFileName().isEmpty())) {

					String name = bodyPart.getFileName();
					currentAttachments.add(new AttachmentInfo(name, bodyPart));
				}
			}
		}
	}

	private JPanel createStatusBar() {
		JPanel statusBar = new JPanel(new BorderLayout());
		statusBar.setBackground(new Color(248, 250, 252));
		statusBar.setBorder(new EmptyBorder(8, 16, 8, 16));

		statusLabel = new JLabel("Ready");
		statusLabel.setForeground(TEXT_MUTED);
		statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));

		statusBar.add(statusLabel, BorderLayout.WEST);
		return statusBar;
	}

	private JMenuBar createMenuBar() {
		JMenuBar menuBar = new JMenuBar();
		JMenu fileMenu = new JMenu("File");
		JMenuItem sendMenuItem = new JMenuItem("Send...");
		sendMenuItem.addActionListener(e -> new HTMLDocumentEditor());
		fileMenu.add(sendMenuItem);
		menuBar.add(fileMenu);
		return menuBar;
	}

	private void configureWindowIcon() {
		Toolkit defaultToolkit = Toolkit.getDefaultToolkit();
		URL imageResource = getClass().getResource("/mail-logo.png");
		if(imageResource == null) {
			return;
		}

		Image image = defaultToolkit.getImage(imageResource);
		try {
			Taskbar taskbar = Taskbar.getTaskbar();
			taskbar.setIconImage(image);
		} catch(Exception e) {
			frame.setIconImage(image);
		}
	}

//	private void loadSelectedMessage() {
//
//		final Message[] currentMessages = Model.getMessages();
//
//		if(currentMessages == null || currentMessages.length == 0) {
//			showEmptyReader();
//			return;
//		}
//
//		// 2. Lấy dòng đang chọn trên giao diện (VIEW INDEX)
//		int selectedViewRow = mailTable.getSelectedRow();
//
//		// 3. KIỂM TRA AN TOÀN
//		if(selectedViewRow < 0 || selectedViewRow >= mailTable.getRowCount()) {
//			showEmptyReader();
//			return;
//		}
//
//		final int selectedModelRow;
//		final Message message;
//		try {
//			// Chuyển đổi từ View Index sang Model Index
//			selectedModelRow = mailTable.convertRowIndexToModel(selectedViewRow);
//
//			// ⚠ FIX: Tính toán message index ĐÚNG theo thứ tự hiển thị
//			// Các message được thêm NGƯỢC từ dưới lên, nên:
//			// selectedModelRow 0 = message cuối cùng (messages.length - 1)
//			// selectedModelRow (n-1) = message đầu tiên (0)
//			int messageIndex = (currentMessages.length - 1) - selectedModelRow;
//
//			if(messageIndex < 0 || messageIndex >= currentMessages.length) {
//				showEmptyReader();
//				return;
//			}
//			message = currentMessages[messageIndex];
//		} catch(Exception ex) {
//			showEmptyReader();
//			return;
//		}
//
//		if(message == null) {
//			showEmptyReader();
//			return;
//		}
//
//		statusLabel.setText("Loading message...");
//
//		Thread loader = new Thread(() -> {
//			String email = "";
//			List<Model.AttachmentInfo> attachmentFiles = new ArrayList<>();
//
//			synchronized (Model.class) {
//				try {
//					Folder folder = Model.getFolder();
//					if(folder == null) return;
//					if(!folder.isOpen()) folder.open(Folder.READ_ONLY);
//
//					// Kiểm tra message còn hiệu lực không
//					message.getSize();
//
//					Object content = message.getContent();
//					email = getText(message); // Hàm getText bạn đã viết khá ổn
//
//					// Xử lý attachment
//					if(content instanceof Multipart) {
//						Multipart multipart = (Multipart) content;
//						for(int i = 0; i < multipart.getCount(); i++) {
//							BodyPart bodyPart = multipart.getBodyPart(i);
//							String disp = bodyPart.getDisposition();
//
//							if (Part.ATTACHMENT.equalsIgnoreCase(disp) || Part.INLINE.equalsIgnoreCase(disp)) {
//								String fileName = bodyPart.getFileName();
//								if(fileName != null) {
//									// Giải mã tên file nếu là tiếng Việt/ký tự đặc biệt
//									fileName = MimeUtility.decodeText(fileName);
//									attachmentFiles.add(new Model.AttachmentInfo(fileName, bodyPart));
//								}
//							}
//						}
//					}
//				} catch(Exception e) {
//					System.err.println("❌ Lỗi đọc mail: " + e.getMessage());
//				}
//			}
//
//			// Cập nhật giao diện
//			final String finalEmail = (email == null || email.isEmpty()) ? "<html><body>No content</body></html>" : email;
//
//			Platform.runLater(() -> {
//				if(view != null) view.getEngine().loadContent(finalEmail);
//			});
//
//			SwingUtilities.invokeLater(() -> {
//				updateReaderMetadata(message, attachmentFiles.size());
//
//				// Reset UI
//				attachmentsContainer.removeAll();
//				attachmentCheckBoxes.clear();
//				// currentAttachmentParts.clear(); // Nếu bạn dùng list này, hãy đảm bảo nó đã được khởi tạo
//
//				for(Model.AttachmentInfo info : attachmentFiles) {
//					JCheckBox cb = new JCheckBox(info.getFileName());
//					cb.setBackground(Color.WHITE);
//
//					attachmentCheckBoxes.add(cb);
//					// Quan trọng: info.getPart() bây giờ sẽ không còn null nữa
//					// currentAttachmentParts.add((BodyPart) info.getPart());
//
//					attachmentsContainer.add(cb);
//				}
//
//				// Lưu danh sách vào Model để khi nhấn nút Download sẽ lấy được dữ liệu
//				Model.setCurrentAttachments(attachmentFiles);
//
//				attachmentsContainer.revalidate();
//				attachmentsContainer.repaint();
//				statusLabel.setText("Loaded message");
//			});
//		}, "MailPreviewLoader");
//
//		loader.setDaemon(true);
//		loader.start();
//	}


	private void loadSelectedMessage() {
		// 1. Lấy dòng đang chọn trên giao diện (View Index)
		int selectedViewRow = mailTable.getSelectedRow();

		// 2. Kiểm tra an toàn
		if (selectedViewRow < 0) {
			showEmptyReader();
			return;
		}

		// 3. Chuyển đổi View Index sang Model Index (phòng trường hợp người dùng sắp xếp cột)
		int selectedModelRow = mailTable.convertRowIndexToModel(selectedViewRow);

		// 4. LẤY MESSAGE CHÍNH XÁC: Lấy từ danh sách đang hiển thị (displayMessages)
		// Model.getMessageAt(index) đã được thiết kế để trả về đúng Message tại hàng đó
		final Message message = Model.getMessageAt(selectedModelRow);

		if (message == null) {
			showEmptyReader();
			return;
		}

		statusLabel.setText("Loading message...");

		// Chạy Thread để không treo giao diện khi tải nội dung nặng
		Thread loader = new Thread(() -> {
			String email = "";
			List<Model.AttachmentInfo> attachmentFiles = new ArrayList<>();

			synchronized (Model.class) {
				try {
					// Đảm bảo Folder mở để đọc
					Folder folder = message.getFolder();
					if (folder != null && !folder.isOpen()) {
						folder.open(Folder.READ_ONLY);
					}

					// Lấy nội dung thông qua hàm bổ trợ (đảm bảo lấy được cả HTML và Text)
					email = Model.getEmailContent(message);

					// Xử lý Attachment (Giữ nguyên logic của bạn nhưng tối ưu hơn)
					if (message.getContent() instanceof Multipart) {
						Multipart multipart = (Multipart) message.getContent();
						for (int i = 0; i < multipart.getCount(); i++) {
							BodyPart bodyPart = multipart.getBodyPart(i);
							String disp = bodyPart.getDisposition();
							if (Part.ATTACHMENT.equalsIgnoreCase(disp) || Part.INLINE.equalsIgnoreCase(disp)) {
								String fileName = bodyPart.getFileName();
								if (fileName != null) {
									fileName = MimeUtility.decodeText(fileName);
									attachmentFiles.add(new Model.AttachmentInfo(fileName, bodyPart));
								}
							}
						}
					}
				} catch (Exception e) {
					System.err.println("❌ Lỗi load nội dung: " + e.getMessage());
					email = "Lỗi khi tải nội dung email.";
				}
			}

			final String finalEmail = email;

			// Cập nhật lên JavaFX WebView
			Platform.runLater(() -> {
				if (webView != null) {
					webView.getEngine().loadContent(finalEmail);
				}
			});

			// Cập nhật các thông tin Header và Attachment lên Swing UI
			SwingUtilities.invokeLater(() -> {
				try {
					// Hiển thị Người gửi, Tiêu đề, Ngày giờ thật
					updateReaderMetadata(message, attachmentFiles.size());

					// Cập nhật khu vực Attachment
					attachmentsContainer.removeAll();
					attachmentCheckBoxes.clear();

					for (Model.AttachmentInfo info : attachmentFiles) {
						JCheckBox cb = new JCheckBox(info.getFileName());
						cb.setBackground(Color.WHITE);
						attachmentCheckBoxes.add(cb);
						attachmentsContainer.add(cb);
					}

					// Lưu vào Model để có thể Download sau này
					Model.setCurrentAttachments(attachmentFiles);

					attachmentsContainer.revalidate();
					attachmentsContainer.repaint();
					statusLabel.setText("Loaded: " + message.getSubject());
				} catch (Exception ex) {
					ex.printStackTrace();
				}
			});
		}, "MailPreviewLoader");

		loader.setDaemon(true);
		loader.start();
	}


	private void updateReaderMetadata(Message message, int attachmentCount) {
		subjectValueLabel.setText(safeText(getMessageSubject(message), "No subject"));
		fromValueLabel.setText("From: " + safeText(getMessageFrom(message), "Unknown"));
		dateValueLabel.setText("Date: " + safeText(formatDate(getMessageDate(message)), "-"));
		attachmentsValueLabel.setText("Attachments: " + attachmentCount);
	}

	private void showEmptyReader() {
		Platform.runLater(() -> {
			if(view != null) {
				view.getEngine().loadContent(EMPTY_HTML);
			}
		});

		SwingUtilities.invokeLater(() -> {
			subjectValueLabel.setText("No message selected");
			fromValueLabel.setText("From: -");
			dateValueLabel.setText("Date: -");
			attachmentsValueLabel.setText("Attachments: 0");

			// SỬA LỖI TẠI ĐÂY: Reset Panel thay vì JList
			if(attachmentsContainer != null) {
				attachmentsContainer.removeAll();
				attachmentCheckBoxes.clear();
				currentAttachmentParts.clear();
				attachmentsContainer.revalidate();
				attachmentsContainer.repaint();
			}

			statusLabel.setText("Ready");
		});
	}

	private String safeText(String value, String fallback) {
		return (value == null || value.trim().isEmpty()) ? fallback : value;
	}

	private String getMessageSubject(Message message) {
		try {
			return message.getSubject();
		} catch(MessagingException e) {
			return null;
		}
	}

	private String getMessageFrom(Message message) {
		try {
			Address[] from = message.getFrom();
			if(from == null || from.length == 0) {
				return null;
			}

			StringBuilder sb = new StringBuilder();
			for(int i = 0; i < from.length; i++) {
				if(i > 0) {
					sb.append(", ");
				}
				sb.append(from[i].toString());
			}
			return sb.toString();
		} catch(MessagingException e) {
			return null;
		}
	}

	private Date getMessageDate(Message message) {
		try {
			return message.getSentDate();
		} catch(MessagingException e) {
			return null;
		}
	}

	private String formatDate(Date date) {
		if(date == null) {
			return null;
		}
		return new SimpleDateFormat("dd MMM yyyy HH:mm").format(date);
	}

	private JFXPanel createJavaFXPanel() {
		JFXPanel panel = new JFXPanel();
		panel.setPreferredSize(new Dimension(780, 480));

		Platform.runLater(() -> {
			view = new WebView();
			view.setZoom(1.0);

			StackPane root = new StackPane();
			root.getChildren().add(view);
			root.getStylesheets().add(SystemInfo.isMacOS ? "/style_mac.css" : "/style_win.css");

			Scene scene = new Scene(root);
			panel.setScene(scene);
			view.getEngine().loadContent(EMPTY_HTML);
		});

		return panel;
	}

	private int getAttachmentCount(Message message) {
		if(message == null) {
			return 0;
		}

		int count = 0;
		try {
			Object object = message.getContent();
			if(object instanceof Multipart) {
				Multipart parts = (Multipart) object;
				for(int i = 0; i < parts.getCount(); ++i) {
					BodyPart part = parts.getBodyPart(i);
					if(Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())) {
						++count;
					}
				}
			}
		} catch(IOException | MessagingException e) {
			e.printStackTrace();
		}
		return count;
	}

	/**
	 * Return the primary text content of the message.
	 *
	 * @param p the <code>Part</code>
	 * @return String the primary text content
	 */
	private String getText(Part p) throws MessagingException, IOException {
		if(p == null) {
			return null;
		}

		if(p.isMimeType("text/*")) {
			String s = (String) p.getContent();
			return s;
		}

		if(p.isMimeType("multipart/alternative")) {
			Multipart mp = (Multipart) p.getContent();
			String text = null;
			for(int i = 0; i < mp.getCount(); i++) {
				Part bp = mp.getBodyPart(i);
				if(bp.isMimeType("text/plain")) {
					if(text == null) {
						text = getText(bp);
					}
					continue;
				} else if(bp.isMimeType("text/html")) {
					String s = getText(bp);
					if(s != null) {
						return s;
					}
				} else {
					return getText(bp);
				}
			}
			return text;
		} else if(p.isMimeType("multipart/*")) {
			Multipart mp = (Multipart) p.getContent();
			for(int i = 0; i < mp.getCount(); i++) {
				String s = getText(mp.getBodyPart(i));
				if(s != null) {
					return s;
				}
			}
		}

		return null;
	}

	private void setDividerLocation(final JSplitPane splitter, final double proportion) {
		if(splitter.isShowing()) {
			if((splitter.getWidth() > 0) && (splitter.getHeight() > 0)) {
				splitter.setDividerLocation(proportion);
			} else {
				splitter.addComponentListener(new ComponentAdapter() {
					@Override
					public void componentResized(ComponentEvent ce) {
						splitter.removeComponentListener(this);
						setDividerLocation(splitter, proportion);
					}
				});
			}
		} else {
			splitter.addHierarchyListener(new HierarchyListener() {
				@Override
				public void hierarchyChanged(HierarchyEvent e) {
					if(((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) && splitter.isShowing()) {
						splitter.removeHierarchyListener(this);
						setDividerLocation(splitter, proportion);
					}
				}
			});
		}
	}

	public static JFrame getFrame() {
		return frame;
	}

	public static JTable getTable() {
		return mailTable;
	}

//	public static class AttachmentInfo {
//		private BodyPart bodyPart;
//		private String fileName;
//
//		// Constructor này được dùng trong code của bạn
//		public AttachmentInfo(String fileName, BodyPart bodyPart) {
//			this.fileName = fileName;
//			this.bodyPart = bodyPart;
//		}
//
//		public BodyPart getBodyPart() {
//			return bodyPart;
//		}
//
//		public String getFileName() {
//			return fileName;
//		}
//
//		// Trả về BodyPart dưới dạng Object để khớp với code View của bạn
//		public Object getPart() {
//			return bodyPart;
//		}
//	}

}
