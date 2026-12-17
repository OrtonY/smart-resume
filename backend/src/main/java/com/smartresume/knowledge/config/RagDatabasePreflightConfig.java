package com.smartresume.knowledge.config;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Runs a readable preflight before Flyway touches a PostgreSQL database.
 *
 * <p>Internal Compose PostgreSQL is a pgvector image, but an external PostgreSQL may lack
 * pgvector / pg_trgm or the current role may be unable to create them. Failing with an actionable
 * message here is much clearer than a generic migration SQL error.
 */
@Configuration
public class RagDatabasePreflightConfig {

    private static final String REQUIRED_EXTENSIONS = "vector, pg_trgm";

    @Bean
    public FlywayMigrationStrategy ragDatabasePreflightMigrationStrategy(DataSource dataSource) {
        return flyway -> {
            verify(dataSource);
            flyway.migrate();
        };
    }

    static void verify(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection()) {
            String product = connection.getMetaData().getDatabaseProductName();
            if (product == null || !product.toLowerCase(Locale.ROOT).contains("postgresql")) {
                // Unit tests use H2; RAG extensions are PostgreSQL-specific by contract.
                return;
            }
            Set<String> available = new LinkedHashSet<>();
            Set<String> installed = new LinkedHashSet<>();
            try (Statement statement = connection.createStatement()) {
                try (ResultSet rs = statement.executeQuery(
                    "SELECT name FROM pg_available_extensions WHERE name IN ('vector', 'pg_trgm')")) {
                    while (rs.next()) {
                        available.add(rs.getString(1));
                    }
                }
                try (ResultSet rs = statement.executeQuery(
                    "SELECT extname FROM pg_extension WHERE extname IN ('vector', 'pg_trgm')")) {
                    while (rs.next()) {
                        installed.add(rs.getString(1));
                    }
                }
                for (String extension : new String[] {"vector", "pg_trgm"}) {
                    if (!available.contains(extension)) {
                        throw new IllegalStateException(
                            "RAG 数据库预检失败：PostgreSQL 未提供扩展 " + extension
                                + "。请使用带 pgvector 的镜像（如 pgvector/pgvector:pg17），"
                                + "或在外部数据库预装 vector 与 pg_trgm 后重试。缺少: " + REQUIRED_EXTENSIONS
                        );
                    }
                    if (installed.contains(extension)) {
                        continue;
                    }
                    try {
                        statement.execute("CREATE EXTENSION IF NOT EXISTS " + extension);
                    } catch (SQLException e) {
                        throw new IllegalStateException(
                            "RAG 数据库预检失败：当前数据库用户无法启用扩展 " + extension
                                + "。请使用超级用户授予创建扩展权限，或由管理员预先安装 vector 与 pg_trgm。"
                                + "原因: " + e.getMessage(),
                            e
                        );
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException(
                "RAG 数据库预检失败：无法读取 PostgreSQL 扩展信息或建立连接，请检查 "
                    + "SMART_RESUME_DB_URL / 用户名 / 密码与数据库权限。原因: " + e.getMessage(),
                e
            );
        }
    }
}
