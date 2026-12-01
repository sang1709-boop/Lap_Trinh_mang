package vn.ktd.taskhub.shared.dto.discussion;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Các hằng số và hàm kiểm tra dùng chung cho phân hệ Trao đổi (PH5: Bình luận, Chat nhóm, Chat riêng).
 */
public final class DiscussionRules {
    public static final int COMMENT_MAX_LENGTH = 500;
    public static final int COMMENT_COOLDOWN_SECONDS = 3;
    public static final int CHAT_MAX_LENGTH = 1000;
    public static final int CHAT_RATE_LIMIT_COUNT = 5;
    public static final int CHAT_RATE_LIMIT_WINDOW_SECONDS = 10;

    private static final Pattern MENTION_PATTERN = Pattern.compile("(?<![A-Za-z0-9])@([A-Za-z0-9]{6,12})");

    private DiscussionRules() {}

    public static boolean validCommentBody(String body) {
        if (body == null) return false;
        String trimmed = body.trim();
        return !trimmed.isEmpty() && trimmed.length() <= COMMENT_MAX_LENGTH;
    }

    public static boolean validChatBody(String body) {
        if (body == null) return false;
        String trimmed = body.trim();
        return !trimmed.isEmpty() && trimmed.length() <= CHAT_MAX_LENGTH;
    }

    /** Trích xuất danh sách MSSV được nhắc bằng cú pháp @MSSV (loại trùng, giữ nguyên thứ tự). */
    public static Set<String> extractMentionStudentIds(String body) {
        Set<String> result = new LinkedHashSet<>();
        if (body == null || body.isEmpty()) return result;
        Matcher m = MENTION_PATTERN.matcher(body);
        while (m.find()) {
            result.add(m.group(1));
        }
        return result;
    }
}
