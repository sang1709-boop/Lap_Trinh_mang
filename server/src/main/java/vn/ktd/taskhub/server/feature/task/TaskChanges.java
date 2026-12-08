package vn.ktd.taskhub.server.feature.task;

import com.google.gson.JsonObject;
import java.sql.SQLException;
import vn.ktd.taskhub.server.feature.TeamRequest;
import vn.ktd.taskhub.server.feature.account.Sql;
import vn.ktd.taskhub.server.feature.audit.AuditTrail;

public final class TaskChanges {
    public static JsonObject apply(TeamRequest q,String action)throws SQLException{
        long group=q.id("groupId"),id=q.id("taskId");
        Sql.rows(q.db(),"SELECT group_id FROM student_groups WHERE group_id=? FOR UPDATE",group);
        q.role(group,true);
        boolean descriptionOnly=action.equals("TASK_EDIT") && q.data().has("description")
                && !q.data().has("title") && !q.data().has("priority");
        var rows=Sql.rows(q.db(),"""
            WITH RECURSIVE branch(id) AS (
               SELECT task_id FROM tasks WHERE task_id=? AND group_id=? AND deleted_at IS NULL
               UNION ALL SELECT t.task_id FROM tasks t JOIN branch b ON t.parent_task_id=b.id
               WHERE t.group_id=? AND t.deleted_at IS NULL
            ) SELECT t.task_id,t.title,t.priority,t.task_status,DATE_FORMAT(t.updated_at,'%Y-%m-%d %H:%i:%s.%f') AS version
              FROM tasks t JOIN branch b ON b.id=t.task_id ORDER BY t.task_id FOR UPDATE
            """,id,group,group);
        JsonObject old=null;
        for(var entry:rows){
            var t=entry.getAsJsonObject();
            if(!descriptionOnly && !t.get("task_status").getAsString().equals("not_started"))throw new IllegalArgumentException("TASK_CHANGED");
            if(t.get("task_id").getAsLong()==id)old=t;
        }
        if(old==null||!old.get("version").getAsString().equals(q.field("version")))throw new IllegalArgumentException("TASK_CHANGED");
        if(descriptionOnly){
            if(!java.util.Set.of("not_started","in_progress").contains(old.get("task_status").getAsString()))
                throw new IllegalArgumentException("TASK_CHANGED");
            String description=q.field("description");
            if(description.length()>5000)throw TeamRequest.invalid();
            Sql.update(q.db(),"UPDATE tasks SET description=? WHERE task_id=?",description,id);
        }else if(action.equals("TASK_EDIT")){
            String title=q.field("title"),description=q.field("description"),priority=q.field("priority");
            if(title.length()<3||title.length()>100||description.length()>5000||!java.util.Set.of("high","medium","low").contains(priority))
                throw TeamRequest.invalid();
            Sql.update(q.db(),"UPDATE tasks SET title=?,description=?,priority=? WHERE task_id=?",title,description,priority,id);
        }else{
            for(var entry:rows){
                long child=entry.getAsJsonObject().get("task_id").getAsLong();
                Sql.update(q.db(),"UPDATE tasks SET deleted_at=NOW(3) WHERE task_id=?",child);
                Sql.update(q.db(),"""
                    INSERT INTO task_revisions(task_id,effective_at,reason,actor_id,parent_task_id,assignment_id,round_no,
                            task_type,task_status,hidden,estimated_hours,deadline,deadline_version)
                    SELECT t.task_id,NOW(3),'TASK_ARCHIVE',?,t.parent_task_id,a.assignment_id,t.round_no,t.task_type,t.task_status,
                           1,t.estimated_hours,t.deadline,t.deadline_version FROM tasks t
                    JOIN task_assignments a ON a.current_task_key=t.task_id WHERE t.task_id=?
                    """,q.user(),child);
            }
        }
        AuditTrail.append(q.db(),q.session(),q.user(),group,action,"task",Long.toString(id),old,null,null);
        return new JsonObject();
    }
}
