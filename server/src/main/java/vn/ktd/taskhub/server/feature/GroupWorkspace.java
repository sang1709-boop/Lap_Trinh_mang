package vn.ktd.taskhub.server.feature;

import com.google.gson.JsonObject;
import java.sql.SQLException;
import vn.ktd.taskhub.server.feature.account.Sql;
import vn.ktd.taskhub.server.feature.audit.AuditTrail;

final class GroupWorkspace {
    private static JsonObject downloadEvidence(TeamRequest q, long group, String role) throws SQLException {
        var rows = Sql.rows(q.db(), """
            SELECT f.storage_path, f.file_size_bytes
            FROM evidence_files f JOIN evidence_submissions s USING(submission_id)
            JOIN tasks t ON t.task_id=s.task_id
            LEFT JOIN task_assignments a ON a.current_task_key=t.task_id
            WHERE t.group_id=? AND t.task_id=? AND t.deleted_at IS NULL AND s.submission_id=? AND f.slot_no=?
              AND (?='leader' OR (a.assignee_user_id=? AND s.submitted_by=?))
            """, group, q.id("taskId"), q.id("submissionId"), q.id("slot"), role, q.user(), q.user());
        if (rows.isEmpty()) throw new IllegalArgumentException("FORBIDDEN");
        var row = rows.get(0).getAsJsonObject();
        long size = row.get("file_size_bytes").getAsLong();
        int offset;
        try { offset = Integer.parseInt(q.field("offset")); }
        catch (NumberFormatException ex) { throw TeamRequest.invalid(); }
        return evidenceChunk(java.nio.file.Path.of(row.get("storage_path").getAsString()), size, offset);
    }

    static JsonObject evidenceChunk(java.nio.file.Path storedPath, long size, int offset) {
        if (offset < 0 || offset >= size) throw TeamRequest.invalid();
        try {
            var root = java.nio.file.Path.of("storage", "evidence").toRealPath();
            var path = storedPath.toRealPath();
            if (!path.startsWith(root)) throw new java.io.IOException();
            try (var file = new java.io.RandomAccessFile(path.toFile(), "r")) {
                if (file.length() != size) throw new java.io.IOException();
                file.seek(offset);
                byte[] bytes = new byte[(int)Math.min(size - offset, 384 * 1024)];
                file.readFully(bytes);
                var result = new JsonObject();
                result.addProperty("content", java.util.Base64.getEncoder().encodeToString(bytes));
                result.addProperty("size", size);
                return result;
            }
        } catch (java.io.IOException ex) {
            throw new IllegalArgumentException("EVIDENCE_UNAVAILABLE");
        }
    }

    static JsonObject execute(TeamRequest q,String action) throws SQLException {
        if(action.equals("GROUP_HISTORY")){
            return TeamRequest.result("rows",Sql.rows(q.db(),"""
                SELECT g.name,m.joined_at,m.ended_at,
                    CASE WHEN m.membership_status='active' THEN (
                        SELECT CASE WHEN COUNT(*)=COUNT(t.completed_at)
                                    AND MIN(t.task_status='completed')=1 THEN MAX(t.completed_at) END
                        FROM task_assignments a JOIN tasks t USING(task_id)
                        WHERE a.assignee_user_id=m.user_id AND t.group_id=m.group_id
                          AND a.is_current=1 AND a.assigned_at>=m.joined_at
                          AND t.deleted_at IS NULL AND t.task_status<>'cancelled'
                    ) END AS finished_at
                FROM memberships m JOIN student_groups g USING(group_id)
                WHERE m.user_id=? ORDER BY m.joined_at DESC,m.membership_id DESC
                """,q.user()));
        }
        if(action.equals("GROUP_CREATE")){
            String name=q.field("name");
            if(name.length()<3 || name.length()>50)throw TeamRequest.invalid();
            Sql.update(q.db(),"INSERT INTO student_groups(name,created_by) VALUES(?,?)",name,q.user());
            long id=Sql.rows(q.db(),"SELECT LAST_INSERT_ID() AS id").get(0).getAsJsonObject().get("id").getAsLong();
            Sql.update(q.db(),"INSERT INTO memberships(group_id,user_id,member_role) VALUES(?,?,'leader')",id,q.user());
            AuditTrail.append(q.db(),q.session(),q.user(),id,action,"group",Long.toString(id),null,null,null);
            JsonObject result=new JsonObject();
            result.addProperty("group_id",id);result.addProperty("name",name);result.addProperty("member_role","leader");
            return result;
        }
        long group=q.id("groupId");
        String role=q.role(group,false);
        if(action.startsWith("SCHEDULE_")){
            if(action.equals("SCHEDULE_SLOT")){
                int day,start;
                try{day=Integer.parseInt(q.field("day"));start=Integer.parseInt(q.field("start"));}
                catch(NumberFormatException ex){throw TeamRequest.invalid();}
                if(day<0||day>6||!java.util.Set.of(420,540,780,900,1140,1260).contains(start))throw TeamRequest.invalid();
                boolean enable=switch(q.field("enabled")){case "true"->true;case "false"->false;default->throw TeamRequest.invalid();};
                Sql.rows(q.db(),"SELECT user_id FROM users WHERE user_id=? FOR UPDATE",q.user());
                var overlaps=Sql.rows(q.db(),"SELECT start_minute,end_minute FROM availability_slots WHERE group_id=? AND user_id=? AND weekday=? AND start_minute<? AND end_minute>? FOR UPDATE",group,q.user(),day,start+120,start);
                for(var slot:overlaps){var row=slot.getAsJsonObject();
                    if(row.get("start_minute").getAsInt()!=start||row.get("end_minute").getAsInt()!=start+120)throw new IllegalArgumentException("SLOT_OVERLAP");}
                if(enable&&overlaps.isEmpty())Sql.update(q.db(),"INSERT INTO availability_slots(group_id,user_id,weekday,start_minute,end_minute) VALUES(?,?,?,?,?)",group,q.user(),day,start,start+120);
                if(!enable)Sql.update(q.db(),"DELETE FROM availability_slots WHERE group_id=? AND user_id=? AND weekday=? AND start_minute=? AND end_minute=?",group,q.user(),day,start,start+120);
                AuditTrail.append(q.db(),q.session(),q.user(),group,action,"schedule",Long.toString(q.user()),null,null,null);
            }
            return TeamRequest.result("slots",Sql.rows(q.db(),"SELECT weekday,start_minute,end_minute FROM availability_slots WHERE group_id=? AND user_id=? ORDER BY weekday,start_minute",group,q.user()));
        }
        if(action.equals("TASK_LIST")){
            var rows=Sql.rows(q.db(),"""
                WITH RECURSIVE descendants(root,id) AS (
                    SELECT task_id,task_id FROM tasks WHERE group_id=? AND deleted_at IS NULL AND task_status<>'cancelled'
                    UNION ALL SELECT d.root,c.task_id FROM descendants d JOIN tasks c ON c.parent_task_id=d.id
                    WHERE c.group_id=? AND c.deleted_at IS NULL AND c.task_status<>'cancelled'
                ), progress AS (
                    SELECT d.root,ROUND(100*AVG(leaf.task_status='completed')) AS pct FROM descendants d JOIN tasks leaf ON leaf.task_id=d.id
                    LEFT JOIN task_assignments owner ON owner.current_task_key=leaf.task_id
                    WHERE leaf.task_type='simple' AND (?='leader' OR owner.assignee_user_id=?) AND NOT EXISTS(
                        SELECT 1 FROM tasks c WHERE c.parent_task_id=leaf.task_id AND c.deleted_at IS NULL)
                    GROUP BY d.root
                )
                SELECT t.task_id,t.title,t.priority,t.task_type,t.estimated_hours,t.task_status,t.deadline,a.assignee_user_id AS owner,u.full_name,p.pct,
                  CASE WHEN t.task_status NOT IN ('not_started','in_progress') THEN '' WHEN t.deadline<NOW() THEN 'overdue'
                       WHEN t.deadline<=NOW()+INTERVAL 72 HOUR THEN 'warning' ELSE 'safe' END AS threshold
                FROM tasks t LEFT JOIN task_assignments a ON a.current_task_key=t.task_id LEFT JOIN users u ON u.user_id=a.assignee_user_id LEFT JOIN progress p ON p.root=t.task_id
                WHERE t.group_id=? AND t.deleted_at IS NULL AND (?='leader' OR a.assignee_user_id=?)
                ORDER BY FIELD(t.priority,'high','medium','low'),t.deadline,t.task_id
                """,group,group,role,q.user(),group,role,q.user());
            return TeamRequest.result("tasks",rows);
        }
        if(action.equals("EVIDENCE_DOWNLOAD_CHUNK")) return downloadEvidence(q, group, role);
        if(action.equals("TASK_DETAIL")){
            long id=q.id("taskId");
            var task=Sql.rows(q.db(),"""
                SELECT t.title,t.description,t.priority,DATE_FORMAT(t.updated_at,'%Y-%m-%d %H:%i:%s.%f') AS version FROM tasks t LEFT JOIN task_assignments a ON a.current_task_key=t.task_id
                WHERE t.task_id=? AND t.group_id=? AND t.deleted_at IS NULL AND (?='leader' OR a.assignee_user_id=?)
                """,id,group,role,q.user());
            if(task.isEmpty())throw new IllegalArgumentException("FORBIDDEN");
            var result=task.get(0).getAsJsonObject();
            result.add("personalStages", PersonalStages.list(q, id, role.equals("leader")));
            result.add("history",Sql.rows(q.db(),"SELECT h.changed_at,u.full_name,h.new_status FROM task_status_history h JOIN users u ON u.user_id=h.changed_by WHERE h.task_id=? ORDER BY h.history_id DESC LIMIT 50",id));
            result.add("evidence",Sql.rows(q.db(),"SELECT s.submission_id,s.submitted_by,s.version_no,s.review_status,s.review_reason,s.submitted_at,f.slot_no,f.file_name FROM evidence_submissions s LEFT JOIN evidence_files f USING(submission_id) WHERE s.task_id=? AND (?='leader' OR s.submitted_by=?) ORDER BY s.submission_id DESC,f.slot_no LIMIT 100",id,role,q.user()));
            result.add("stages",Sql.rows(q.db(),"""
                SELECT c.task_id,c.title,c.task_status,c.task_type,c.estimated_hours,c.deadline,a.assignee_user_id AS owner
                FROM tasks c LEFT JOIN task_assignments a ON a.current_task_key=c.task_id
                WHERE c.group_id=? AND c.parent_task_id=? AND c.deleted_at IS NULL AND (?='leader' OR a.assignee_user_id=?)
                ORDER BY c.sort_order,c.task_id
                """,group,id,role,q.user()));
            result.add("comments",Sql.rows(q.db(),"""
                SELECT * FROM (SELECT c.comment_id,c.user_id,u.full_name,c.created_at,c.body FROM task_comments c JOIN users u USING(user_id)
                WHERE c.task_id=? AND c.hidden_at IS NULL ORDER BY c.comment_id DESC LIMIT 30) recent ORDER BY comment_id
                """,id));
            return result;
        }
        if(action.equals("GROUP_MEMBERS")){
            var data=TeamRequest.result("members",Sql.rows(q.db(),"""
                SELECT u.user_id,u.full_name,u.student_id,m.member_role,(SELECT COUNT(*) FROM task_assignments a JOIN tasks t USING(task_id)
                WHERE a.is_current=1 AND a.assignee_user_id=u.user_id AND t.group_id=m.group_id AND t.deleted_at IS NULL AND t.task_status IN ('in_progress','not_started')) task_count
                FROM memberships m JOIN users u USING(user_id)
                WHERE m.group_id=? AND m.membership_status='active' ORDER BY m.member_role,u.full_name
                """,group));
            if(role.equals("leader")){
                data.add("invites",Sql.rows(q.db(),"SELECT invitation_id,u.email,expires_at FROM group_invitations i JOIN users u ON u.user_id=i.invited_user_id WHERE i.group_id=? AND invitation_status='pending' AND expires_at>NOW()",group));
                data.add("requests",Sql.rows(q.db(),"SELECT request_id,u.student_id,u.full_name FROM group_join_requests r JOIN users u USING(user_id) WHERE r.group_id=? AND request_status='pending'",group));
                data.add("settings",Sql.rows(q.db(),"SELECT name,description,invite_code FROM student_groups WHERE group_id=?",group).get(0));
            }
            return data;
        }
        if(action.equals("GROUP_CHAT_SEND")){
            String body=q.field("body");
            if(body.isEmpty() || body.length()>1000)throw TeamRequest.invalid();
            Sql.update(q.db(),"INSERT INTO chat_messages(group_id,sender_user_id,conversation_type,body) VALUES(?,?,'group',?)",group,q.user(),body);
        }
        return TeamRequest.result("messages",Sql.rows(q.db(),"""
            SELECT c.message_id,u.full_name,c.body,c.created_at FROM chat_messages c JOIN users u ON u.user_id=c.sender_user_id
            WHERE c.group_id=? AND c.conversation_type='group' ORDER BY c.message_id DESC LIMIT 50
            """,group));
    }
}
