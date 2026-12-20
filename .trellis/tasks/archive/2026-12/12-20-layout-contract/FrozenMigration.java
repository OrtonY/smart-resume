import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;

class FrozenMigration {
    public static void main(String[] args) throws Exception {
        var migrations = Path.of("backend/src/main/resources/db/migration");
        try (var db = DriverManager.getConnection("jdbc:postgresql://127.0.0.1:55439/postgres", "layout", "");
             var sql = db.createStatement()) {
            db.setAutoCommit(false);
            sql.execute("create schema frozen_fixture");
            sql.execute("set local search_path to frozen_fixture");
            sql.execute(Files.readString(migrations.resolve("V1__init_schema.sql")));
            sql.execute("insert into resumes(id,title,template_key,created_at,updated_at) values('r','fixture','deleted-key',now(),now())");
            sql.execute("insert into resume_versions(id,resume_id,version_number,title,template_key,content_json,created_at) values('v','r',1,'fixture','deleted-key','{}',now())");
            sql.execute(Files.readString(migrations.resolve("V34__freeze_resume_template.sql")));
            try (var rs = sql.executeQuery("select v.content_json, v.template_snapshot_json, r.template_snapshot_json from resume_versions v join resumes r on v.resume_id=r.id")) {
                if (!rs.next() || !"{}".equals(rs.getString(1)) || rs.getString(2)!=null || rs.getString(3)!=null) throw new AssertionError();
            }
            System.out.println(db.getMetaData().getDatabaseProductVersion() + " V1 fixture migrated to nullable snapshot columns; legacy content intact.");
            db.rollback();
        }
    }
}
