import java.nio.file.*;
import java.sql.*;
class CheckMigration {
 public static void main(String[] args) throws Exception {
  try(var c=DriverManager.getConnection("jdbc:postgresql://127.0.0.1:55439/postgres","layout","");var s=c.createStatement()){
   c.setAutoCommit(false);
   s.execute(Files.readString(Path.of("backend/src/main/resources/db/migration/V2__create_resume_templates.sql")));
   String migration=Files.readString(Path.of("backend/src/main/resources/db/migration/V33__add_layout_templates.sql"));
   s.execute(migration);
   try(var r=s.executeQuery("select count(*) from resume_templates")){r.next();if(r.getInt(1)!=0)throw new AssertionError("empty bootstrap");}
   s.execute("insert into resume_templates(key,name,summary,category,layout,theme_json,preview_json,built_in,created_at,updated_at) select k,k,k,k,'classic','{}','{}',k not in ('mine','date-rail'),now(),now() from unnest(array['north-star','grid-slate','ink-flow','pure-form','mine','date-rail']) k");
   s.execute(migration);
   s.execute(migration);
   try(var r=s.executeQuery("select key,layout,built_in from resume_templates order by key")){
    int count=0;
    while(r.next()){count++;System.out.println(r.getString(1)+" "+r.getString(2)+" "+r.getBoolean(3));}
    if(count!=8)throw new AssertionError(count);
   }
   c.rollback();
  }
 }
}
