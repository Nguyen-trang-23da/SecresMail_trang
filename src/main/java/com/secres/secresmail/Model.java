package com.secres.secresmail;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.awt.Component;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.Timer;

//import javax.mail.BodyPart;
import jakarta.mail.*;
import jakarta.mail.internet.*;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;

import org.jdesktop.swingx.auth.LoginEvent;

import com.sun.mail.imap.IMAPFolder;

import jakarta.mail.event.ConnectionAdapter;
import jakarta.mail.event.ConnectionEvent;
import jakarta.mail.event.MessageChangedEvent;
import jakarta.mail.event.MessageChangedListener;
import jakarta.mail.event.MessageCountAdapter;
import jakarta.mail.event.MessageCountEvent;
import jakarta.mail.BodyPart;

public class Model {

	private static DefaultTableModel model;
	private String[] header;
	private static Message[] messages;
	private static Folder emailFolder;
	private static Session emailSession;
	private static Properties properties;
	private static Timer timer;
	private static NewMessageTimer task;

	private static final int DELAY = 0;
	private static final int PERIOD = 10000;
	private final int IMAPS_PORT = 993;
	private static volatile boolean running = true;
	private static List<Message> displayMessages = new ArrayList<>(); // Danh sách email đang hiển thị (sau lọc)

	private static Store store;

//	private static List<AttachmentInfo> currentAttachments;
	// Thêm khai báo này vào phần biến static của class Model
	private static List<AttachmentInfo> currentAttachments = new ArrayList<>();

	// Thêm getter để View có thể lấy thông tin file (tên file) để hiển thị thông báo
	public static List<AttachmentInfo> getCurrentAttachments() {
		return currentAttachments;
	}

	// Hàm download chính (giữ nguyên logic fix MimeUtility của bạn nhưng bọc try-catch kỹ hơn)
	public static boolean downloadAttachment(int index, File downloadDir) {
		return downloadAttachment(index, downloadDir, null);
	}


	public Model(final String host, final String user, final String password) {
		class Worker extends SwingWorker<Void, String> {
			@Override
			protected Void doInBackground() {
				header = new String[] { "Subject", "Read", "Important", "Correspondents", "Date" };

				model = new DefaultTableModel(header, 0) {
					private static final long serialVersionUID = -2116346605141053545L;

					@Override
					public Class<?> getColumnClass(int columnIndex) {
						Class<?> clazz = String.class;
						switch(columnIndex) {
						case 1: // Read
						case 2: // Important
							clazz = Boolean.class;
							break;
						case 4: // Date
							clazz = Date.class;
						}
						return clazz;
					}

					@Override
					public boolean isCellEditable(int row, int col) {
						switch(col) {
						case 1: // Read
						case 2: // Important
							return true;
						default:
							return false;
						}
					}

					@Override
					public void setValueAt(Object value, int row, int col) {
						super.setValueAt(value, row, col);
						if(!emailFolder.isOpen()) {
							try {
								emailFolder.open(Folder.READ_WRITE);
							} catch (MessagingException e) {
								e.printStackTrace();
							}
						}
						
						int messageIndex = (messages.length - 1) - row;
						if(messageIndex < 0 || messageIndex >= messages.length) return;
						
						Message msg = messages[messageIndex];
						
						if(col == 1) { // Read flag
							if((Boolean) this.getValueAt(row, col) == true) {
								try {
									emailFolder.setFlags(new Message[] { msg }, new Flags(Flags.Flag.SEEN), true);
								} catch (MessagingException e) {
									e.printStackTrace();
								}
							}
							else if((Boolean) this.getValueAt(row, col) == false) {
								try {
									emailFolder.setFlags(new Message[] { msg }, new Flags(Flags.Flag.SEEN), false);
								} catch (MessagingException e) {
									e.printStackTrace();
								}
							}
						}
						else if(col == 2) { // Important (Flagged) flag
							try {
								emailFolder.setFlags(new Message[] { msg }, new Flags(Flags.Flag.FLAGGED), (Boolean) this.getValueAt(row, col));
							} catch (MessagingException e) {
								e.printStackTrace();
							}
						}
					}
				};
				View.getTable().setModel(model);
				View.getTable().getColumnModel().getColumn(1).setMaxWidth(60);
				View.getTable().getColumnModel().getColumn(2).setMaxWidth(80);

				TableCellRenderer tableCellRenderer = new DefaultTableCellRenderer() {
					private static final long serialVersionUID = -7189272880275372668L;

					public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
						if(value instanceof Date) {
							value = new SimpleDateFormat().format(value);
						}
						super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
						setBorder(noFocusBorder);
						return this;
					}
				};

				View.getTable().getColumnModel().getColumn(4).setCellRenderer(tableCellRenderer); // for correct sorting

				readMail(host, user, password);
				return null;
			}
		}
		new Worker().execute();
	}

	public static void setCurrentDisplayList(List<Message> fullList) {
		displayMessages.clear();
		displayMessages.addAll(fullList);
		System.out.println("✅ Đã đồng bộ danh sách hiển thị: " + fullList.size() + " thư.");
	}
	// Thêm hàm này để các file khác có thể cập nhật danh sách hiển thị


	public static void setDisplayMessages(List<Message> newDisplayList) {
		displayMessages = newDisplayList;
	}

	// Thêm 2 hàm này để SearchFilter có thể cập nhật dữ liệu
	public static List<Message> getDisplayMessages() {
		return displayMessages;
	}
	// Bổ sung vào class Model
	public static String getEmailContent(Message message) {
		try {
			return getTextFromPart(message);
		} catch (Exception e) {
			e.printStackTrace();
			return "Lỗi khi đọc nội dung email: " + e.getMessage();
		}
	}

	// Hàm phụ trợ để xử lý đệ quy các thành phần của Email (Text, HTML, Multipart)
	private static String getTextFromPart(Part p) throws MessagingException, IOException {
		// Nếu nội dung là văn bản thuần túy hoặc HTML
		if (p.isMimeType("text/*")) {
			return (String) p.getContent();
		}

		// Nếu nội dung là Multipart (có nhiều phần như text + attachment)
		if (p.isMimeType("multipart/alternative")) {
			// Ưu tiên lấy định dạng HTML nếu có
			Multipart mp = (Multipart) p.getContent();
			String text = null;
			for (int i = 0; i < mp.getCount(); i++) {
				Part bp = mp.getBodyPart(i);
				if (bp.isMimeType("text/plain")) {
					if (text == null) text = getTextFromPart(bp);
					continue;
				} else if (bp.isMimeType("text/html")) {
					String s = getTextFromPart(bp);
					if (s != null) return s;
				} else {
					return getTextFromPart(bp);
				}
			}
			return text;
		} else if (p.isMimeType("multipart/*")) {
			Multipart mp = (Multipart) p.getContent();
			for (int i = 0; i < mp.getCount(); i++) {
				String s = getTextFromPart(mp.getBodyPart(i));
				if (s != null) return s;
			}
		}

		return "";
	}

	private void readMail(String host, String user, String password) {
		try {
			// create properties field
			properties = new Properties();
			properties.setProperty("mail.imaps.partialfetch", "false");
			properties.setProperty("mail.smtp.ssl.enable", "true");
			properties.setProperty("mail.user", user);
			properties.setProperty("mail.password", password);
			properties.setProperty("mail.smtp.host", "smtp.gmail.com");
			properties.setProperty("mail.smtp.port", "465");
			properties.setProperty("mail.smtp.auth", "true");

			emailSession = Session.getDefaultInstance(properties);

			store = emailSession.getStore("imaps");

			try {
				store.connect(host, IMAPS_PORT, user, password);
				System.out.println("Connected to IMAP");

				// ✅ ĐẶT Ở ĐÂY MỚI ĐÚNG
				System.out.println("=== DANH SÁCH FOLDER ===");
				Folder[] folders = store.getDefaultFolder().list("*");
				for(Folder f : folders){
					System.out.println("👉 " + f.getFullName());
				}
				System.out.println("=======================");

			} catch (Exception e) {
				e.printStackTrace();
				Main.getLoginListener().loginFailed(new LoginEvent(e));
				return;
			}

			View.getFrame().setVisible(true);

			// create the folder object and open it
			emailFolder = store.getFolder("INBOX");
			emailFolder.open(Folder.READ_WRITE);

			// retrieve the messages from the folder in an array and print it
			messages = emailFolder.getMessages();

			emailFolder.addConnectionListener(new ConnectionAdapter() {
				@Override
				public void closed(ConnectionEvent e) {
					try {
						emailFolder.open(Folder.READ_WRITE);
					} catch (MessagingException e1) {
						e1.printStackTrace();
					}
				}
			});

			// Adding a MessageCountListener to "listen" to new messages
			emailFolder.addMessageCountListener(new MessageCountAdapter() {
				@Override
				public void messagesAdded(MessageCountEvent ev) {
					try {
						if(!emailFolder.isOpen()) {
							emailFolder.open(Folder.READ_WRITE);
						}
						Message[] msgs = ev.getMessages();
						for(Message message : msgs) {
							model.insertRow(0, new Object[] { message.getSubject(), message.isSet(Flags.Flag.SEEN), message.isSet(Flags.Flag.FLAGGED), message.getFrom()[0], new SimpleDateFormat().format(message.getSentDate()) });
							messages = emailFolder.getMessages(); // update messages array length
						}
					} catch (MessagingException ex) {
						ex.printStackTrace();
					}
				}

				@Override
				public void messagesRemoved(MessageCountEvent ev) {
					SwingUtilities.invokeLater(() -> {
						synchronized (folderLock) {
							try {
								// Xóa trắng bảng cũ trước khi nạp lại danh sách mới
								model.setRowCount(0);
								messages = emailFolder.getMessages();
								for (int i = messages.length - 1; i >= 0; i--) {
									safeAddRow(messages[i]);
								}
							} catch (Exception ex) {
								ex.printStackTrace();
							}
						}
					});
				}
			});

			emailFolder.addMessageChangedListener(new MessageChangedListener() {
				@Override
	            public void messageChanged(MessageChangedEvent e) {
	                if(e.getMessageChangeType() == MessageChangedEvent.FLAGS_CHANGED) {
	                	try {
							if((Boolean) View.getTable().getModel().getValueAt((messages.length - 1) - Arrays.asList(messages).indexOf(e.getMessage()), 1) == e.getMessage().isSet(Flags.Flag.SEEN)) {
								// If this flag (SEEN) is not the one that has changed i.e. the read values on client and server are same, return
								return;
							}
							else {
								// Set message read value to server's value
								View.getTable().getModel().setValueAt(e.getMessage().isSet(Flags.Flag.SEEN), (messages.length - 1) - Arrays.asList(messages).indexOf(e.getMessage()), 1);
							}
						} catch (Exception e1) {
							e1.printStackTrace();
						}
	                }
	            }
	        });

			// Sửa đoạn cuối hàm readMail(String host, String user, String password)
			// 1. Chạy Timer trước
			startTimer();

// 2. Nạp dữ liệu ban đầu cực kỳ an toàn
			synchronized (folderLock) {
				try {
					if (emailFolder == null || !emailFolder.isOpen()) {
						emailFolder.open(Folder.READ_WRITE);
					}

					// Đảm bảo bảng trống trước khi nạp lần đầu
					SwingUtilities.invokeLater(() -> model.setRowCount(0));

					for(int i = messages.length - 1; i >= 0; i--) {
						// safeAddRow đã có sẵn try-catch và check folder.isOpen()
						safeAddRow(messages[i]);
					}
					System.out.println("✅ Đã nạp xong danh sách thư ban đầu.");
				} catch (Exception e) {
					System.err.println("❌ Lỗi nạp mail ban đầu: " + e.getMessage());
				}
			}
		} catch (NoSuchProviderException e) {
			e.printStackTrace();
		} catch (MessagingException e) {
			e.printStackTrace();
		}
	}

	static class NewMessageTimer extends TimerTask {
		private static String lastCheckedFolder = "INBOX"; // Theo dõi folder được check lần cuối

		@Override
		public void run() {
			if (!running) return;

			synchronized (folderLock) {
				try {
					if (emailFolder == null || !emailFolder.isOpen()) return;

					// ⚠ KIỂM TRA: Nếu folder đã thay đổi, không cập nhật UI để tránh nhảy qua lại
					String currentFolderName = emailFolder.getFullName();
					if (!currentFolderName.equals(lastCheckedFolder)) {
						// Folder vừa được thay đổi bởi người dùng, dừng refresh cũ
						return;
					}

					int remoteCount = emailFolder.getMessageCount();

					if (messages == null || remoteCount != messages.length) {
						messages = emailFolder.getMessages();

						SwingUtilities.invokeLater(() -> {
							if (model != null && currentFolderName.equals(emailFolder.getFullName())) {
								// Chỉ cập nhật nếu folder vẫn là folder hiện tại
								model.setRowCount(0);
								for (int i = messages.length - 1; i >= 0; i--) {
									safeAddRow(messages[i]);
								}
								System.out.println("🔄 Cập nhật: " + currentFolderName);
							}
						});
					}
				} catch (Exception e) {
					// Bỏ qua lỗi
				}
			}
		}
	}

	private static void startTimer() {
		running = true;
		timer = new Timer(true); // daemon thread
		task = new NewMessageTimer();
		timer.schedule(task, 0, 5000); // 5s check 1 lần
	}

	private static final Object folderLock = new Object(); // Dùng để đồng bộ hóa

	// Thêm vào file Model.java
	// Thêm vào file Model.java
	public static void validateCredentials(String host, String user, String password) throws Exception {
		Properties props = new Properties();
		props.setProperty("mail.store.protocol", "imaps");
		props.setProperty("mail.imaps.host", host);
		props.setProperty("mail.imaps.port", "993");
		props.setProperty("mail.imaps.ssl.enable", "true");

		// Khởi tạo session và store của Jakarta Mail
		Session session = Session.getInstance(props);
		Store store = session.getStore("imaps");

		// Thử kết nối. Nếu Username/Password sai, hàm này sẽ ném ra MessagingException
		store.connect(host, 993, user, password);

		// Nếu kết nối thành công, đóng store và không làm gì thêm
		store.close();
	}

	public static void loadFolderByAlias(String alias) {
		new Thread(() -> {
			String targetFolder = "INBOX";
			try {
				Folder[] folders = store.getDefaultFolder().list("*");
				String aliasLower = alias.toLowerCase();

				for (Folder f : folders) {
					if (f instanceof com.sun.mail.imap.IMAPFolder) {
						String[] attributes = ((com.sun.mail.imap.IMAPFolder) f).getAttributes();
						for (String attr : attributes) {
							if (aliasLower.equals("starred") && attr.equalsIgnoreCase("\\Starred")) targetFolder = f.getFullName();
							if (aliasLower.equals("drafts") && attr.equalsIgnoreCase("\\Drafts")) targetFolder = f.getFullName();
							if (aliasLower.equals("sent") && attr.equalsIgnoreCase("\\Sent")) targetFolder = f.getFullName();
							if (aliasLower.equals("trash") && attr.equalsIgnoreCase("\\Trash")) targetFolder = f.getFullName();
						}
					}
					// Dự phòng theo tên hiển thị (tiếng Anh/Việt)[cite: 5]
					String name = f.getFullName().toLowerCase();
					if (targetFolder.equals("INBOX")) {
						if (aliasLower.equals("starred") && (name.contains("starred") || name.contains("sao"))) targetFolder = f.getFullName();
						if (aliasLower.equals("sent") && (name.contains("sent") || name.contains("đã gửi"))) targetFolder = f.getFullName();
					}
				}
				loadFolder(targetFolder); // Bây giờ lệnh này sẽ hết lỗi[cite: 5]
			} catch (Exception e) {
				loadFolder("INBOX");
			}
		}).start();
	}

	// Thêm hàm này vào Model.java

	// Thêm từ khóa static vào trước void
	public static void loadFolder(String folderName) {
		new Thread(() -> {
			synchronized (folderLock) { // Sử dụng folderLock đã có trong Model_3.java
				try {
					// 1. Tạm dừng Timer để tránh xung đột dữ liệu
					running = false;
					if (timer != null) {
						timer.cancel();
						timer = null;
					}

					// 2. Đóng folder hiện tại an toàn
					if (emailFolder != null && emailFolder.isOpen()) {
						emailFolder.close(false);
					}

					// 3. Mở folder mới[cite: 5]
					emailFolder = store.getFolder(folderName);
					emailFolder.open(Folder.READ_WRITE);
					messages = emailFolder.getMessages();

					// 4. Cập nhật giao diện người dùng trên Event Dispatch Thread[cite: 5]
					SwingUtilities.invokeLater(() -> {
						if (model != null) {
							model.setRowCount(0); // Xóa trắng bảng cũ[cite: 5]
							for (int i = messages.length - 1; i >= 0; i--) {
								safeAddRow(messages[i]); // Nạp dữ liệu mới[cite: 5]
							}
						}
					});

					// 5. Khởi động lại Timer cho folder mới[cite: 5]
					startTimer();

				} catch (Exception e) {
					System.err.println("❌ Lỗi khi chuyển đổi folder: " + e.getMessage());
					e.printStackTrace();
				}
			}
		}).start();
	}

	public static void stopTimer() {
		if (timer != null) {
			timer.cancel();
			timer.purge();
			timer = null; // Đặt về null để khi sang folder mới sẽ khởi tạo lại nếu cần
		}
	}

	public static String findSentFolder() {
		try {
			Folder[] folders = store.getDefaultFolder().list("*");
			for (Folder f : folders) {
				String name = f.getFullName().toLowerCase();

				// hỗ trợ đa ngôn ngữ Gmail
				if (name.contains("sent") ||
						name.contains("đã gửi") ||
						name.contains("sent mail")) {

					System.out.println("👉 Found SENT folder: " + f.getFullName());
					return f.getFullName();
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}

		System.out.println("⚠ Không tìm thấy SENT → fallback INBOX");
		return "INBOX";
	}

	public static Properties getProperties() {
		return properties;
	}

	public static Session getSession() {
		return emailSession;
	}

	public static Message[] getMessages() {
		return messages;
	}

	public static DefaultTableModel getModel() {
		return model;
	}

	public static Folder getFolder() {
		return emailFolder;
	}

	public static void logout() {
		running = false;

		if(task != null) {
			task.cancel();
			task = null;
		}

		if(timer != null) {
			timer.cancel();
			timer = null;
		}

		try {
			if(emailFolder != null && emailFolder.isOpen()) {
				emailFolder.close(false);
			}
		} catch (MessagingException e) {
			e.printStackTrace();
		}

		try {
			if(store != null && store.isConnected()) {
				store.close();
			}
		} catch (MessagingException e) {
			e.printStackTrace();
		}

		messages = null;
		emailFolder = null;
		store = null;
		emailSession = null;
		properties = null;
		model = null;
	}

	public static void deleteMessage(int selectedRow) {
		synchronized (folderLock) {
			try {
				if (messages == null || messages.length == 0) return;

				int messageIndex = (messages.length - 1) - selectedRow;
				if (messageIndex < 0 || messageIndex >= messages.length) return;

				Message msg = messages[messageIndex];

				if (!emailFolder.isOpen()) {
					emailFolder.open(Folder.READ_WRITE);
				}

				// Phép thử: Kiểm tra xem mail còn sống không trước khi thao tác
				msg.getSize();

				Folder trashFolder = findTrashFolder();
				if (trashFolder == null) {
					System.err.println("❌ Không tìm thấy folder Trash");
					return;
				}

				if (!trashFolder.isOpen()) {
					trashFolder.open(Folder.READ_WRITE);
				}

				// 1. COPY SANG TRASH (Nếu mail đã mất từ trước, nó sẽ ném lỗi ra catch lớn)
				emailFolder.copyMessages(new Message[] { msg }, trashFolder);

				// 2. XÓA BẢN GỐC Ở INBOX
				try {
					msg.setFlag(Flags.Flag.DELETED, true);
					emailFolder.expunge();
				} catch (jakarta.mail.MessageRemovedException e) {
					// Gmail đã tự động Auto-Expunge bản gốc khi copy, ta bỏ qua lỗi này
					System.out.println("⚠ Gmail đã tự động xóa bản gốc. Bỏ qua bước xóa thủ công.");
				}

				System.out.println("✅ Email đã được di chuyển đến Trash");

				// Cập nhật lại mảng dữ liệu ngay lập tức
				messages = emailFolder.getMessages();

				// Xóa dòng hiển thị trên Table
				SwingUtilities.invokeLater(() -> {
					if (model != null && selectedRow >= 0 && selectedRow < model.getRowCount()) {
						model.removeRow(selectedRow);
					}
				});

			} catch (jakarta.mail.MessageRemovedException e) {
				System.err.println("⚠ Cảnh báo: Email không còn trên server. Đang dọn dẹp giao diện...");
				SwingUtilities.invokeLater(() -> {
					if (model != null && selectedRow >= 0 && selectedRow < model.getRowCount()) {
						model.removeRow(selectedRow);
					}
					JOptionPane.showMessageDialog(View.getFrame(), "Email này đã bị xóa từ thiết bị khác.", "Thông báo", JOptionPane.WARNING_MESSAGE);
				});
				try { messages = emailFolder.getMessages(); } catch (Exception ex) {}
			} catch (Exception e) {
				System.err.println("❌ Lỗi khi xóa email: " + e.getMessage());
				e.printStackTrace();
			}
		}
	}

	public static void restoreMessage(int selectedRow) {
		synchronized (folderLock) {
			try {
				if(messages == null || messages.length == 0) return;

				int messageIndex = (messages.length - 1) - selectedRow;
				if(messageIndex < 0 || messageIndex >= messages.length) return;

				Message msg = messages[messageIndex];

				if(!emailFolder.isOpen()) {
					emailFolder.open(Folder.READ_WRITE);
				}

				msg.getSize(); // Phép thử

				Folder inboxFolder = store.getFolder("INBOX");
				if(!inboxFolder.isOpen()) {
					inboxFolder.open(Folder.READ_WRITE);
				}

				// 1. COPY VỀ LẠI INBOX
				emailFolder.copyMessages(new Message[] { msg }, inboxFolder);

				// 2. XÓA BẢN GỐC Ở TRASH
				try {
					msg.setFlag(Flags.Flag.DELETED, true);
					emailFolder.expunge();
				} catch (jakarta.mail.MessageRemovedException e) {
					System.out.println("⚠ Gmail đã tự động xóa trong Trash. Bỏ qua bước xóa thủ công.");
				}

				System.out.println("✅ Email đã được khôi phục về Inbox");

				messages = emailFolder.getMessages();
				SwingUtilities.invokeLater(() -> {
					if (model != null && selectedRow >= 0 && selectedRow < model.getRowCount()) {
						model.removeRow(selectedRow);
					}
				});
			} catch (jakarta.mail.MessageRemovedException e) {
				SwingUtilities.invokeLater(() -> {
					if (model != null && selectedRow >= 0 && selectedRow < model.getRowCount()) model.removeRow(selectedRow);
					JOptionPane.showMessageDialog(View.getFrame(), "Email không còn tồn tại.", "Thông báo", JOptionPane.WARNING_MESSAGE);
				});
				try { messages = emailFolder.getMessages(); } catch (Exception ex) {}
			} catch(Exception e) {
				System.err.println("❌ Lỗi khi khôi phục email: " + e.getMessage());
				e.printStackTrace();
			}
		}
	}

	public static void deletePermanently(int selectedRow) {
		synchronized (folderLock) {
			try {
				if(messages == null || messages.length == 0) return;

				int messageIndex = (messages.length - 1) - selectedRow;
				if(messageIndex < 0 || messageIndex >= messages.length) return;

				Message msg = messages[messageIndex];

				if(!emailFolder.isOpen()) {
					emailFolder.open(Folder.READ_WRITE);
				}

				msg.getSize(); // Phép thử

				msg.setFlag(Flags.Flag.DELETED, true);
				emailFolder.expunge();

				System.out.println("✅ Email đã bị xóa vĩnh viễn");

				messages = emailFolder.getMessages();
				SwingUtilities.invokeLater(() -> {
					if (model != null && selectedRow >= 0 && selectedRow < model.getRowCount()) {
						model.removeRow(selectedRow);
					}
				});
			} catch (jakarta.mail.MessageRemovedException e) {
				SwingUtilities.invokeLater(() -> {
					if (model != null && selectedRow >= 0 && selectedRow < model.getRowCount()) model.removeRow(selectedRow);
				});
				try { messages = emailFolder.getMessages(); } catch (Exception ex) {}
			} catch(Exception e) {
				System.err.println("❌ Lỗi khi xóa vĩnh viễn: " + e.getMessage());
				e.printStackTrace();
			}
		}
	}

	private static Folder findTrashFolder() {
		try {
			Folder[] folders = store.getDefaultFolder().list("*");
			for(Folder f : folders) {
				String folderName = f.getFullName().toLowerCase();
				if(folderName.contains("trash") || folderName.contains("thùng rác") || folderName.contains("deleted")) {
					return f;
				}
			}
		} catch(Exception e) {
			e.printStackTrace();
		}
		return null;
	}

	// ...existing code...

	public static void setCurrentAttachments(List<AttachmentInfo> attachments) {
		currentAttachments = attachments;
	}

	public static boolean downloadAttachment(int index, File downloadDir, String customFileName) {
		try {
			if (currentAttachments == null || index < 0 || index >= currentAttachments.size()) {
				System.err.println("❌ Invalid attachment index: " + index);
				return false;
			}

			AttachmentInfo attachInfo = currentAttachments.get(index);
			BodyPart bodyPart = attachInfo.getBodyPart();
			// Lấy tên file gốc từ BodyPart nếu customFileName null
			String fileName = (customFileName != null) ? customFileName : attachInfo.getFileName();

			if (fileName == null || fileName.trim().isEmpty()) {
				fileName = "unnamed_file_" + index;
			}

			// Fix lỗi hiển thị tiếng Việt/ký tự đặc biệt trong tên file
			fileName = MimeUtility.decodeText(fileName);

			File outputFile = new File(downloadDir, fileName);

			// Xử lý trùng tên: file (1).jpg, file (2).jpg...
			int counter = 1;
			String nameWithoutExt = fileName.contains(".") ? fileName.substring(0, fileName.lastIndexOf(".")) : fileName;
			String extension = fileName.contains(".") ? fileName.substring(fileName.lastIndexOf(".")) : "";

			while (outputFile.exists()) {
				outputFile = new File(downloadDir, nameWithoutExt + " (" + counter + ")" + extension);
				counter++;
			}

			try (InputStream is = bodyPart.getInputStream();
				 FileOutputStream fos = new FileOutputStream(outputFile)) {
				byte[] buffer = new byte[8192];
				int bytesRead;
				while ((bytesRead = is.read(buffer)) != -1) {
					fos.write(buffer, 0, bytesRead);
				}
			}

			System.out.println("✅ Downloaded: " + outputFile.getAbsolutePath());
			return true;
		} catch (Exception e) {
			e.printStackTrace();
			return false;
		}
	}

	public static void saveDraft(String toAddress, String subject, String message, File[] attachFiles) throws Exception {
		Folder draftFolder = null;
		try {
			// Tìm folder Draft (nên cache draftFolder nếu có thể để tăng hiệu suất)
			Folder defaultFolder = store.getDefaultFolder();
			Folder[] folders = defaultFolder.list("*");

			for (Folder f : folders) {
				if (f instanceof com.sun.mail.imap.IMAPFolder) {
					String[] attributes = ((com.sun.mail.imap.IMAPFolder) f).getAttributes();
					for (String attr : attributes) {
						if ("\\Drafts".equalsIgnoreCase(attr)) { draftFolder = f; break; }
					}
				}
				if (draftFolder != null) break;
				String name = f.getName().toLowerCase();
				if (name.contains("draft") || name.contains("nháp")) { draftFolder = f; break; }
			}

			if (draftFolder == null) throw new Exception("Không tìm thấy thư mục Drafts.");

			// Mở folder để ghi
			if (!draftFolder.isOpen()) draftFolder.open(Folder.READ_WRITE);

			// Tạo message
			MimeMessage draftMsg = new MimeMessage(emailSession);
			draftMsg.setFrom(new InternetAddress(properties.getProperty("mail.user")));
			if (toAddress != null && !toAddress.isEmpty()) {
				draftMsg.setRecipients(Message.RecipientType.TO, InternetAddress.parse(toAddress));
			}
			draftMsg.setSubject(subject);
			draftMsg.setSentDate(new Date());

			// Content
			MimeBodyPart textPart = new MimeBodyPart();
			textPart.setContent(message, "text/html; charset=UTF-8");

			Multipart multipart = new MimeMultipart();
			multipart.addBodyPart(textPart);

			if (attachFiles != null) {
				for (File aFile : attachFiles) {
					MimeBodyPart attachPart = new MimeBodyPart();
					attachPart.attachFile(aFile);
					multipart.addBodyPart(attachPart);
				}
			}

			draftMsg.setContent(multipart);
			draftMsg.setFlag(Flags.Flag.DRAFT, true);

			// Lưu và ĐÓNG folder để commit thay đổi
			draftFolder.appendMessages(new Message[]{draftMsg});
			System.out.println("✅ Đã lưu vào bản nháp.");

		} finally {
			if (draftFolder != null && draftFolder.isOpen()) {
				draftFolder.close(false);
			}
		}
	}

	private static void safeAddRow(Message m) {
		if (m == null || model == null) return;
		try {
			String subject = m.getSubject();
			if (subject == null || subject.isEmpty()) subject = "(No Subject)";

			boolean seen = m.isSet(Flags.Flag.SEEN);
			boolean flagged = m.isSet(Flags.Flag.FLAGGED);

			// Nếu là folder Drafts, hiển thị người nhận. Nếu folder khác, hiển thị người gửi.
			String correspondent = "Unknown";
			Address[] addrs = m.getFolder().getName().equalsIgnoreCase("Drafts")
					? m.getRecipients(Message.RecipientType.TO)
					: m.getFrom();

			if (addrs != null && addrs.length > 0) correspondent = addrs[0].toString();

			Date date = m.getSentDate();
			if (date == null) date = new Date();

			final Object[] rowData = new Object[] { subject, seen, flagged, correspondent, date };
			SwingUtilities.invokeLater(() -> model.addRow(rowData));
		} catch (Exception e) {
			// Tránh crash UI khi folder bị đóng đột ngột
		}
	}

	public static String getDraftContent(int selectedRow) {
		synchronized (folderLock) {
			try {
				int messageIndex = (messages.length - 1) - selectedRow;
				Message msg = messages[messageIndex];
				return getMessageContent(msg); // Gọi hàm helper bên dưới
			} catch (Exception e) { return ""; }
		}
	}

	// Hàm bổ trợ để đọc nội dung thư
	private static String getMessageContent(Part p) throws Exception {
		if (p.isMimeType("text/*")) return (String) p.getContent();
		if (p.isMimeType("multipart/*")) {
			Multipart mp = (Multipart) p.getContent();
			for (int i = 0; i < mp.getCount(); i++) {
				String s = getMessageContent(mp.getBodyPart(i));
				if (s != null) return s;
			}
		}
		return "";
	}

	public static String getDraftRecipient(int selectedRow) {
		synchronized (folderLock) {
			try {
				if(messages == null || messages.length == 0) return "";

				int messageIndex = (messages.length - 1) - selectedRow;
				if(messageIndex < 0 || messageIndex >= messages.length) return "";

				Message msg = messages[messageIndex];
				Address[] recipients = msg.getRecipients(Message.RecipientType.TO);
				if(recipients != null && recipients.length > 0) {
					return recipients[0].toString();
				}
				return "";
			} catch(Exception e) {
				System.err.println("❌ Lỗi lấy người nhận draft: " + e.getMessage());
				return "";
			}
		}
	}

	public static String getDraftSubject(int selectedRow) {
		synchronized (folderLock) {
			try {
				if(messages == null || messages.length == 0) return "";

				int messageIndex = (messages.length - 1) - selectedRow;
				if(messageIndex < 0 || messageIndex >= messages.length) return "";

				Message msg = messages[messageIndex];
				return msg.getSubject() != null ? msg.getSubject() : "";
			} catch(Exception e) {
				System.err.println("❌ Lỗi lấy tiêu đề draft: " + e.getMessage());
				return "";
			}
		}
	}

	public static void sendDraft(int selectedRow, String toAddress, String subject, String message, File[] attachFiles) throws Exception {
		synchronized (folderLock) {
			// 1. Gửi email trước
			EmailUtility.sendEmail(properties, toAddress, subject, message, attachFiles);

			try {
				if (messages == null) return;
				int messageIndex = (messages.length - 1) - selectedRow;
				Message draftMsg = messages[messageIndex];

				// Lấy folder chứa message đó (thường là emailFolder đang mở)
				Folder f = draftMsg.getFolder();
				if (!f.isOpen()) f.open(Folder.READ_WRITE);

				// 2. Đánh dấu xóa và Expunge
				draftMsg.setFlag(Flags.Flag.DELETED, true);
				f.expunge();

				// 3. Cập nhật cache local
				messages = f.getMessages();

				// 4. Cập nhật UI
				SwingUtilities.invokeLater(() -> {
					if (model != null && selectedRow < model.getRowCount()) {
						model.removeRow(selectedRow);
					}
				});

				System.out.println("✅ Đã gửi và dọn dẹp bản nháp thành công.");
			} catch (Exception e) {
				System.err.println("⚠️ Thư đã gửi nhưng không thể xóa bản nháp: " + e.getMessage());
			}
		}
	}


	// Thêm hàm này vào cuối file Model.java
	private static String getText(Part p) throws Exception {
		if (p.isMimeType("text/*")) {
			return (String) p.getContent();
		}
		if (p.isMimeType("multipart/alternative")) {
			Multipart mp = (Multipart) p.getContent();
			String text = null;
			for (int i = 0; i < mp.getCount(); i++) {
				Part bp = mp.getBodyPart(i);
				if (bp.isMimeType("text/plain")) {
					if (text == null) text = getText(bp);
					continue;
				} else if (bp.isMimeType("text/html")) {
					String s = getText(bp);
					if (s != null) return s;
				} else {
					return getText(bp);
				}
			}
			return text;
		} else if (p.isMimeType("multipart/*")) {
			Multipart mp = (Multipart) p.getContent();
			for (int i = 0; i < mp.getCount(); i++) {
				String s = getText(mp.getBodyPart(i));
				if (s != null) return s;
			}
		}
		return null;
	}

	public static boolean isMessageValid(Message msg) {
		synchronized (folderLock) {
			try {
				if(msg == null || emailFolder == null) return false;
				if(!emailFolder.isOpen()) {
					emailFolder.open(Folder.READ_WRITE);
				}
				// Thử lấy size, nếu không ném exception thì message vẫn còn
				msg.getSize();
				return true;
			} catch(jakarta.mail.MessageRemovedException e) {
				return false;
			} catch(Exception e) {
				return false;
			}
		}
	}

//	// Trong Model.java
//	public static String getCorrespondent(int selectedRow) {
//		synchronized (folderLock) {
//			try {
//				int messageIndex = (messages.length - 1) - selectedRow;
//				Address[] addrs = messages[messageIndex].getFrom();
//				if (addrs != null && addrs.length > 0) return addrs[0].toString();
//			} catch (Exception e) { e.printStackTrace(); }
//			return "";
//		}
//	}

	// Hàm cập nhật danh sách đang hiển thị
	// Thêm hàm này để cập nhật danh sách message đang hiển thị trên bảng
//	public static void setDisplayMessages(List<Message> newMessages) {
//		displayMessages.clear();
//		displayMessages.addAll(newMessages);
//	}

	// Hàm lấy Message cực kỳ quan trọng: Lấy dựa trên hàng của bảng
//	public static Message getMessageAt(int row) {
//		if (row >= 0 && row < displayMessages.size()) {
//			return displayMessages.get(row);
//		}
//		return null;
//	}
	// Thêm hoặc sửa lại hàm này để lấy Message chuẩn theo hàng đã chọn
	public static Message getMessageAt(int row) {
		if (displayMessages != null && row >= 0 && row < displayMessages.size()) {
			return displayMessages.get(row);
		}
		return null;
	}

	// Sửa lại các hàm tiện ích để dùng getMessageAt
	public static String getCorrespondent(int selectedRow) {
		try {
			Message msg = getMessageAt(selectedRow);
			if (msg != null) {
				Address[] addrs = msg.getFrom();
				if (addrs != null && addrs.length > 0) return addrs[0].toString();
			}
		} catch (Exception e) { e.printStackTrace(); }
		return "Unknown";
	}

	public static class AttachmentInfo {
		private BodyPart bodyPart;
		private String fileName;

		// Constructor: Đã chỉnh lại thứ tự (String fileName, BodyPart bodyPart)
		// để khớp với lệnh: new AttachmentInfo(fileName, bodyPart) trong View.java
		public AttachmentInfo(String fileName, BodyPart bodyPart) {
			this.fileName = fileName;
			this.bodyPart = bodyPart;
		}

		// Getter cho BodyPart
		public BodyPart getBodyPart() {
			return bodyPart;
		}

		// Getter cho FileName
		public String getFileName() {
			return fileName;
		}

		public void setBodyPart(BodyPart bodyPart) {
			this.bodyPart = bodyPart;
		}

		public void setFileName(String fileName) {
			this.fileName = fileName;
		}

		// HOÀN THIỆN METHOD NÀY:
		// Trả về bodyPart để phục vụ lệnh ép kiểu (BodyPart) info.getPart()
		public Object getPart() {
			return bodyPart;
		}

		@Override
		public String toString() {
			return fileName;
		}
	}
}
