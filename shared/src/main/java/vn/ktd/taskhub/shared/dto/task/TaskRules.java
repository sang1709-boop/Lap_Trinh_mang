package vn.ktd.taskhub.shared.dto.task;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Các hằng số và hàm kiểm tra hợp lệ dùng chung giữa client và server cho phân hệ Công việc (3.1, 3.3).
 */
public final class TaskRules {
    public static final int TITLE_MIN = 3;
    public static final int SUBTASK_TITLE_MIN = 1;
    public static final int TITLE_MAX = 100;
    public static final int REASON_MAX = 500;
    public static final int MAX_EVIDENCE_FILES = 5;
    public static final long MAX_EVIDENCE_FILE_BYTES = 20L * 1024L * 1024L;

    public static final Set<String> VALID_PRIORITIES = Set.of("high", "medium", "low");
    public static final Set<String> VALID_TYPES = Set.of("simple", "multi_stage");
    public static final Set<String> VALID_STATUSES = Set.of("not_started", "in_progress", "completed", "cancelled");
    public static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "docx", "xlsx", "pptx", "png", "jpg", "jpeg", "zip");

    private TaskRules() {}

    public static boolean validTitle(String title, boolean isSubtask) {
        if (title == null) return false;
        String trimmed = title.trim();
        int min = isSubtask ? SUBTASK_TITLE_MIN : TITLE_MIN;
        return trimmed.length() >= min && trimmed.length() <= TITLE_MAX;
    }

    public static boolean validPriority(String priority) {
        return priority != null && VALID_PRIORITIES.contains(priority);
    }

    public static boolean validType(String taskType) {
        return taskType != null && VALID_TYPES.contains(taskType);
    }

    public static boolean validStatus(String status) {
        return status != null && VALID_STATUSES.contains(status);
    }

    public static boolean validEstimatedHours(double hours) {
        return Double.isFinite(hours) && hours > 0.0;
    }

    public static String fileExtension(String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) return "";
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public static boolean validEvidenceExtension(String fileName) {
        return ALLOWED_EXTENSIONS.contains(fileExtension(fileName));
    }

    public static boolean validEvidenceFiles(List<EvidenceFilePayload> files) {
        if (files == null || files.isEmpty() || files.size() > MAX_EVIDENCE_FILES) return false;
        for (EvidenceFilePayload f : files) {
            if (f == null || f.fileName == null || f.fileName.isBlank()) return false;
            if (!validEvidenceExtension(f.fileName)) return false;
            if (f.sizeBytes <= 0 || f.sizeBytes > MAX_EVIDENCE_FILE_BYTES) return false;
        }
        return true;
    }

    public record EvidenceFilePayload(String fileName, String contentType, long sizeBytes, String base64Content) {}
}
