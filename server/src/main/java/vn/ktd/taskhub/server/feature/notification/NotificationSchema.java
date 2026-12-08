package vn.ktd.taskhub.server.feature.notification;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;

final class NotificationSchema {
    static void installMissing(Connection db) throws SQLException, IOException {
        var existing = new HashSet<String>();
        try (var query = db.createStatement(); var rows = query.executeQuery("""
                SELECT trigger_name FROM information_schema.triggers WHERE trigger_schema=DATABASE()
                UNION ALL SELECT routine_name FROM information_schema.routines WHERE routine_schema=DATABASE()
                """)) {
            while (rows.next()) existing.add(rows.getString(1));
        }
        try (var resource = NotificationSchema.class.getResourceAsStream("/015_tv4_notifications.sql");
             var ddl = db.createStatement()) {
            if (resource == null) throw new IOException("Missing 015_tv4_notifications.sql in server resources");
            String script = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            String definitions = script.substring(script.indexOf("DELIMITER //") + "DELIMITER //".length(),
                    script.lastIndexOf("DELIMITER ;"));
            for (String definition : definitions.split("//")) {
                String sql = definition.strip();
                if (sql.isEmpty()) continue;
                String name = sql.split("[ (\\s]+", 4)[2];
                if (!existing.contains(name)) ddl.execute(sql);
            }
        }
    }
}
