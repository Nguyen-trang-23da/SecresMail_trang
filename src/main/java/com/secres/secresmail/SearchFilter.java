package com.secres.secresmail;

import jakarta.mail.*;
import javax.swing.table.DefaultTableModel;
import java.text.Normalizer;
import java.util.*;

/**
 * Xử lý tìm kiếm email đồng bộ với giao diện và dữ liệu Model
 */
public class SearchFilter {

    // ✅ Hàm chuẩn hóa tiếng Việt (xóa dấu)
    private static String removeVietnameseDiacritics(String text) {
        if (text == null) return "";
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFD);
        return normalized.replaceAll("\\p{M}", "");
    }

    // ✅ Hàm thực hiện tìm kiếm và cập nhật giao diện
    public static void applySearch(String keyword) {
        Message[] allMessages = Model.getMessages();
        DefaultTableModel tableModel = Model.getModel();
        if (allMessages == null || tableModel == null) return;

        tableModel.setRowCount(0);
        List<Message> filteredMessages = new ArrayList<>();
        String searchTerm = removeVietnameseDiacritics(keyword).toLowerCase().trim();

        for (int i = allMessages.length - 1; i >= 0; i--) {
            Message msg = allMessages[i];
            if (checkMatch(msg, searchTerm)) {
                filteredMessages.add(msg);

                try {
                    String subject = msg.getSubject();
                    if (subject == null || subject.isEmpty()) subject = "(No Subject)";

                    boolean seen = msg.isSet(Flags.Flag.SEEN);
                    boolean flagged = msg.isSet(Flags.Flag.FLAGGED);

                    // Lấy thông tin người gửi/người nhận tùy folder
                    String correspondent = "Unknown";
                    Address[] addrs = msg.getFolder().getName().equalsIgnoreCase("Sent")
                            ? msg.getRecipients(Message.RecipientType.TO)
                            : msg.getFrom();
                    if (addrs != null && addrs.length > 0) correspondent = addrs[0].toString();

                    Date date = msg.getSentDate();
                    if (date == null) date = new Date();

                    tableModel.addRow(new Object[]{subject, seen, flagged, correspondent, date});
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }

//        // Cập nhật danh sách quản lý để khi click vào hàng sẽ không bị sai lệch email
//        Model.setCurrentDisplayList(filteredMessages);

        // THÊM DÒNG NÀY VÀO ĐÂY (ngay sau dấu ngoặc nhọn kết thúc vòng for)
        Model.setDisplayMessages(filteredMessages);
        // Dòng này sẽ giúp Model biết danh sách "đã lọc" là gì
    }

    // ✅ Kiểm tra nội dung email có khớp với từ khóa không
    private static boolean checkMatch(Message msg, String searchTerm) {
        if (msg == null) return false;
        if (searchTerm.isEmpty()) return true;

        try {
            // Kiểm tra Tiêu đề
            String subject = msg.getSubject();
            if (subject != null && removeVietnameseDiacritics(subject).toLowerCase().contains(searchTerm)) return true;

            // Kiểm tra Người gửi/nhận
            Address[] from = msg.getFrom();
            if (from != null) {
                for (Address a : from)
                    if (removeVietnameseDiacritics(a.toString()).toLowerCase().contains(searchTerm)) return true;
            }

            // Kiểm tra Nội dung
            String content = getEmailContent(msg);
            if (content != null && removeVietnameseDiacritics(content).toLowerCase().contains(searchTerm)) return true;

            // Kiểm tra Tên file đính kèm
            if (searchInAttachments(msg, searchTerm)) return true;

        } catch (Exception e) {
            return false;
        }
        return false;
    }

    // ✅ Trích xuất nội dung text từ email
    private static String getEmailContent(Message msg) {
        try {
            Object content = msg.getContent();
            if (content instanceof String) return (String) content;
            if (content instanceof Multipart) return extractTextFromMultipart((Multipart) content);
        } catch (Exception e) { }
        return "";
    }

    private static String extractTextFromMultipart(Multipart multipart) {
        StringBuilder text = new StringBuilder();
        try {
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart part = multipart.getBodyPart(i);
                if (part.isMimeType("text/*")) {
                    text.append(part.getContent().toString()).append(" ");
                } else if (part.isMimeType("multipart/*")) {
                    text.append(extractTextFromMultipart((Multipart) part.getContent()));
                }
            }
        } catch (Exception e) { }
        return text.toString();
    }

    // ✅ Tìm trong tên file đính kèm
    private static boolean searchInAttachments(Message msg, String keyword) {
        try {
            if (msg.getContent() instanceof Multipart) {
                Multipart mp = (Multipart) msg.getContent();
                for (int i = 0; i < mp.getCount(); i++) {
                    String name = mp.getBodyPart(i).getFileName();
                    if (name != null && removeVietnameseDiacritics(name).toLowerCase().contains(keyword)) return true;
                }
            }
        } catch (Exception e) { }
        return false;
    }

    // ✅ Hủy tìm kiếm và nạp lại toàn bộ email
    public static void clearSearch() {
        applySearch(""); // Gọi applySearch với từ khóa rỗng để nạp lại tất cả
    }

    /**
     * Tìm kiếm các email khớp với từ khóa và trả về danh sách các chỉ số (index) trong mảng gốc.
     * @param allMessages Mảng tất cả các message
     * @param keyword Từ khóa tìm kiếm
     * @return Danh sách các số nguyên là vị trí của email trong mảng allMessages
     */
    public static List<Integer> searchEmails(Message[] allMessages, String keyword) {
        List<Integer> matchedIndices = new ArrayList<>();

        // Kiểm tra đầu vào hợp lệ
        if (allMessages == null || keyword == null) {
            return matchedIndices;
        }

        // Chuẩn hóa từ khóa tìm kiếm (xóa dấu, viết thường, cắt khoảng trắng)
        String searchTerm = removeVietnameseDiacritics(keyword).toLowerCase().trim();

        // Duyệt qua toàn bộ danh sách email
        for (int i = 0; i < allMessages.length; i++) {
            // Sử dụng lại hàm checkMatch đã có để đảm bảo tính nhất quán
            if (checkMatch(allMessages[i], searchTerm)) {
                matchedIndices.add(i);
            }
        }

        return matchedIndices;
    }
}