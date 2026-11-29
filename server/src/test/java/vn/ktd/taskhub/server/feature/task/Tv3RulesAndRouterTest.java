package vn.ktd.taskhub.server.feature.task;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Properties;
import vn.ktd.taskhub.server.feature.task.handler.Tv3ActionRouter;
import vn.ktd.taskhub.server.security.SocketSession;
import vn.ktd.taskhub.shared.dto.discussion.DiscussionRules;
import vn.ktd.taskhub.shared.dto.task.TaskRules;

/**
 * Kiểm thử các quy tắc dùng chung và điều phối handler của TV3.
 */
public final class Tv3RulesAndRouterTest {
    public static void main(String[] args) throws Exception {
        // 1. TaskRules
        check(TaskRules.validTitle("Lam bao cao", false), "validTitle task");
        check(!TaskRules.validTitle("AB", false), "short title task rejected");
        check(TaskRules.validTitle("B1", true), "validTitle subtask");
        check(TaskRules.validPriority("high") && !TaskRules.validPriority("urgent"), "priority check");
        check(TaskRules.validType("simple") && TaskRules.validType("multi_stage"), "type check");
        check(TaskRules.validEstimatedHours(2.5) && !TaskRules.validEstimatedHours(0), "hours check");
        check(TaskRules.validEvidenceExtension("bao_cao.PDF") && !TaskRules.validEvidenceExtension("virus.exe"), "ext check");
        check(TaskRules.validEvidenceFiles(List.of(
            new TaskRules.EvidenceFilePayload("a.pdf", "application/pdf", 1024, "AA==")
        )), "evidence valid");
        check(!TaskRules.validEvidenceFiles(List.of(
            new TaskRules.EvidenceFilePayload("a.pdf", "application/pdf", TaskRules.MAX_EVIDENCE_FILE_BYTES + 1, "AA==")
        )), "evidence > 20MB rejected");

        // 2. DiscussionRules
        check(DiscussionRules.validCommentBody("Cap nhat tien do @SV0001"), "valid comment");
        check(!DiscussionRules.validCommentBody("   "), "blank comment rejected");
        check(!DiscussionRules.validCommentBody("a".repeat(501)), "comment > 500 rejected");
        check(DiscussionRules.validChatBody("a".repeat(1000)) && !DiscussionRules.validChatBody("a".repeat(1001)), "chat length check");
        var mentions = DiscussionRules.extractMentionStudentIds("Chao @SV0001 va @SV0002, @SV0001 check email test@ktd.edu");
        check(mentions.size() == 2 && mentions.contains("SV0001") && mentions.contains("SV0002"), "mention extraction");

        // 3. Tv3ActionRouter & Unauthenticated guard
        check(Tv3ActionRouter.supports("TASK_CREATE") && Tv3ActionRouter.supports("EVIDENCE_SUBMIT"), "supports task actions");
        check(Tv3ActionRouter.supports("COMMENT_CREATE") && Tv3ActionRouter.supports("CHAT_PRIVATE_SEND"), "supports discussion actions");
        check(!Tv3ActionRouter.supports("PING"), "does not hijack TV1 actions");

        SocketSession unauthSession = new SocketSession(new Properties(), null, "127.0.0.1");
        JsonObject res = Tv3ActionRouter.dispatch(null, unauthSession, "TASK_CREATE", new JsonObject());
        check("UNAUTHENTICATED".equals(res.get("error").getAsString()), "unauthenticated blocked");
        JsonObject res2 = Tv3ActionRouter.dispatch(null, unauthSession, "CHAT_GROUP_SEND", new JsonObject());
        check("UNAUTHENTICATED".equals(res2.get("error").getAsString()), "unauthenticated chat blocked");

        System.out.println("TV3_ALL_CHECKS_PASSED");
    }

    private static void check(boolean cond, String label) {
        if (!cond) throw new AssertionError("FAILED: " + label);
    }
}
