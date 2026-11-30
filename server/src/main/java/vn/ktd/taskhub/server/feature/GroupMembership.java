package vn.ktd.taskhub.server.feature;

import com.google.gson.*;
import java.sql.SQLException;
import java.security.SecureRandom;
import vn.ktd.taskhub.server.feature.account.Sql;
import vn.ktd.taskhub.server.feature.audit.AuditTrail;

final class GroupMembership {
    static JsonObject directory(TeamRequest q)throws SQLException{
        var result=TeamRequest.result("groups",Sql.rows(q.db(),"""
            SELECT g.group_id,g.name,g.description,m.member_role,
              (SELECT COUNT(*) FROM memberships x WHERE x.group_id=g.group_id AND x.membership_status='active') member_count,
              (SELECT COUNT(*) FROM tasks t WHERE t.group_id=g.group_id AND t.deleted_at IS NULL) task_count
            FROM memberships m JOIN student_groups g USING(group_id)
            WHERE m.active_user_key=? AND g.group_status='active' ORDER BY g.name
            """,q.user()));
        result.add("invites",Sql.rows(q.db(),"""
            SELECT i.invitation_id,i.group_id,g.name,u.full_name,i.expires_at
            FROM group_invitations i JOIN student_groups g USING(group_id) JOIN users u ON u.user_id=i.invited_by
            WHERE i.invited_user_id=? AND i.invitation_status='pending' AND i.expires_at>NOW() AND g.group_status='active'
            ORDER BY i.created_at DESC
            """,q.user()));
        result.add("pending",Sql.rows(q.db(),"""
            SELECT g.name FROM group_join_requests r JOIN student_groups g USING(group_id)
            WHERE r.user_id=? AND r.request_status='pending' AND g.group_status='active'
            """,q.user()));
        result.add("archived",Sql.rows(q.db(),"""
            SELECT DISTINCT g.group_id,g.name,g.disbanded_at FROM student_groups g JOIN memberships m USING(group_id)
            WHERE g.group_status='disbanded' AND m.user_id=? AND m.joined_at<=g.disbanded_at
              AND (m.ended_at IS NULL OR m.ended_at>=g.disbanded_at)
            ORDER BY g.disbanded_at DESC
            """,q.user()));
        return result;
    }
    private static void canJoin(TeamRequest q,long group,long user)throws SQLException{
        if(!Sql.rows(q.db(),"SELECT 1 FROM group_blocks WHERE group_id=? AND user_id=? UNION ALL SELECT 1 FROM memberships WHERE group_id=? AND active_user_key=?",group,user,group,user).isEmpty())
            throw new IllegalArgumentException("GROUP_UNAVAILABLE");
    }
    private static void admit(TeamRequest q,long group,long user)throws SQLException{
        canJoin(q,group,user);
        Sql.update(q.db(),"INSERT INTO memberships(group_id,user_id) VALUES(?,?)",group,user);
        Sql.update(q.db(),"UPDATE group_join_requests SET request_status='approved',decided_at=NOW(),decided_by=? WHERE group_id=? AND pending_user_key=?",q.user(),group,user);
        Sql.update(q.db(),"UPDATE group_invitations SET invitation_status='accepted',responded_at=NOW() WHERE group_id=? AND pending_user_key=? AND expires_at>NOW()",group,user);
    }
    private static final SecureRandom RANDOM=new SecureRandom();
    static JsonObject execute(TeamRequest q,String action)throws SQLException{
        if(action.equals("GROUP_DIRECTORY"))return directory(q);
        if(action.equals("GROUP_ARCHIVE_HISTORY")){
            return TeamRequest.result("rows",Sql.rows(q.db(),"""
                SELECT a.occurred_at,a.action,a.result FROM audit_logs a JOIN student_groups g USING(group_id)
                WHERE a.group_id=? AND g.group_status='disbanded' AND EXISTS(
                    SELECT 1 FROM memberships m WHERE m.group_id=g.group_id AND m.user_id=?
                    AND m.joined_at<=a.occurred_at AND m.joined_at<=g.disbanded_at
                    AND (m.ended_at IS NULL OR m.ended_at>=g.disbanded_at)
                    AND (m.member_role='leader' OR a.user_id=m.user_id))
                ORDER BY a.audit_id DESC LIMIT 100
                """,q.id("groupId"),q.user()));
        }
        var db=q.db();
        boolean join=action.equals("GROUP_JOIN");
        var found=Sql.rows(db,"SELECT group_id,CAST(approval_enabled AS UNSIGNED) AS approval_enabled,invite_code FROM student_groups WHERE group_status='active' AND "+
                (join?"invite_code=? AND code_revoked_at IS NULL":"group_id=?")+" FOR UPDATE",join?q.field("code"):q.id("groupId"));
        if(found.isEmpty())throw new IllegalArgumentException("GROUP_UNAVAILABLE");
        var g=found.get(0).getAsJsonObject();long group=g.get("group_id").getAsLong();
        var result=new JsonObject();
        if(join){
            canJoin(q,group,q.user());
            if(g.get("approval_enabled").getAsInt()==0)admit(q,group,q.user());
            else if(Sql.rows(db,"SELECT 1 FROM group_join_requests WHERE group_id=? AND pending_user_key=?",group,q.user()).isEmpty())
                Sql.update(db,"INSERT INTO group_join_requests(group_id,user_id) VALUES(?,?)",group,q.user());
        }else if(action.equals("GROUP_RESPOND")){
            long id=q.id("invitationId");
            if(Sql.rows(db,"SELECT 1 FROM group_invitations WHERE invitation_id=? AND group_id=? AND pending_user_key=? AND expires_at>NOW() FOR UPDATE",id,group,q.user()).isEmpty())
                throw new IllegalArgumentException("INVITATION_CLOSED");
            if(q.field("decision").equals("accept"))admit(q,group,q.user());
            else if(q.field("decision").equals("decline"))Sql.update(db,"UPDATE group_invitations SET invitation_status='declined',responded_at=NOW() WHERE invitation_id=?",id);
            else throw TeamRequest.invalid();
        }else if(action.equals("GROUP_LEAVE")){
            if(q.role(group,false).equals("leader")||!Sql.rows(db,"SELECT 1 FROM task_assignments a JOIN tasks t USING(task_id) WHERE t.group_id=? AND a.assignee_user_id=? AND a.is_current=1 AND t.deleted_at IS NULL AND t.task_status IN ('not_started','in_progress') LIMIT 1",group,q.user()).isEmpty())
                throw new IllegalArgumentException("GROUP_RESPONSIBILITY");
            Sql.update(db,"UPDATE memberships SET membership_status='left',ended_at=NOW() WHERE group_id=? AND active_user_key=?",group,q.user());
        }else{
            q.role(group,true);
            switch(action){
                case "GROUP_INVITE" -> {
                    String target=q.field("recipient");
                    var user=Sql.rows(db,"SELECT user_id FROM users WHERE student_id=? OR email=?",target,target);
                    if(user.size()!=1)throw new IllegalArgumentException("USER_NOT_FOUND");
                    long id=user.get(0).getAsJsonObject().get("user_id").getAsLong();canJoin(q,group,id);
                    Sql.update(db,"UPDATE group_invitations SET invitation_status='expired' WHERE group_id=? AND pending_user_key=? AND expires_at<=NOW()",group,id);
                    if(!Sql.rows(db,"SELECT 1 FROM group_invitations WHERE group_id=? AND pending_user_key=?",group,id).isEmpty())throw new IllegalArgumentException("INVITATION_PENDING");
                    Sql.update(db,"INSERT INTO group_invitations(group_id,invited_user_id,invited_by,expires_at) VALUES(?,?,?,NOW()+INTERVAL 7 DAY)",group,id,q.user());
                }
                case "GROUP_REVOKE" -> {
                    if(Sql.update(db,"UPDATE group_invitations SET invitation_status='revoked',responded_at=NOW() WHERE invitation_id=? AND group_id=? AND invitation_status='pending'",q.id("invitationId"),group)!=1)throw new IllegalArgumentException("INVITATION_CLOSED");
                }
                case "GROUP_DECIDE" -> {
                    var req=Sql.rows(db,"SELECT user_id FROM group_join_requests WHERE request_id=? AND group_id=? AND request_status='pending' FOR UPDATE",q.id("requestId"),group);
                    if(req.isEmpty())throw new IllegalArgumentException("INVITATION_CLOSED");
                    if(q.field("decision").equals("accept"))admit(q,group,req.get(0).getAsJsonObject().get("user_id").getAsLong());
                    else if(q.field("decision").equals("decline"))Sql.update(db,"UPDATE group_join_requests SET request_status='rejected',decided_at=NOW(),decided_by=? WHERE request_id=?",q.user(),q.id("requestId"));
                    else throw TeamRequest.invalid();
                }
                case "GROUP_CODE" -> {
                    byte[] bytes=new byte[6];RANDOM.nextBytes(bytes);
                    String code=java.util.HexFormat.of().formatHex(bytes);
                    Sql.update(db,"UPDATE student_groups SET invite_code=?,code_revoked_at=NULL WHERE group_id=?",code,group);
                    result.addProperty("code",code);
                }
                default -> throw TeamRequest.invalid();
            }
        }
        AuditTrail.append(db,q.session(),q.user(),group,action,"group",Long.toString(group),null,null,null);
        return result;
    }
}
