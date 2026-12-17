package com.smartresume.knowledge.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RagDatabasePreflightConfigTest {

    @Mock
    private DataSource dataSource;
    @Mock
    private Connection connection;
    @Mock
    private DatabaseMetaData metadata;
    @Mock
    private Statement statement;

    @BeforeEach
    void setUp() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metadata);
        lenient().when(connection.createStatement()).thenReturn(statement);
    }

    @Test
    void nonPostgresDatabaseIsSkippedForH2UnitTests() throws Exception {
        when(metadata.getDatabaseProductName()).thenReturn("H2");

        RagDatabasePreflightConfig.verify(dataSource);

        verify(connection, never()).createStatement();
    }

    @Test
    void postgresWithBothExtensionsInstalledPassesWithoutCreate() throws Exception {
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(statement.executeQuery(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            return sql.contains("pg_available_extensions")
                ? resultSet(List.of("vector", "pg_trgm"))
                : resultSet(List.of("vector", "pg_trgm"));
        });

        RagDatabasePreflightConfig.verify(dataSource);

        verify(statement, never()).execute(anyString());
    }

    @Test
    void missingAvailableExtensionFailsWithActionableMessage() throws Exception {
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(statement.executeQuery(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            return sql.contains("pg_available_extensions")
                ? resultSet(List.of("pg_trgm"))
                : resultSet(List.of("pg_trgm"));
        });

        assertThatThrownBy(() -> RagDatabasePreflightConfig.verify(dataSource))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("RAG 数据库预检失败")
            .hasMessageContaining("vector")
            .hasMessageContaining("pgvector");
    }

    @Test
    void extensionCreationPermissionFailureHasReadableMessage() throws Exception {
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(statement.executeQuery(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            return sql.contains("pg_available_extensions")
                ? resultSet(List.of("vector", "pg_trgm"))
                : resultSet(List.of());
        });
        when(statement.execute(contains("vector"))).thenThrow(new SQLException("permission denied"));

        assertThatThrownBy(() -> RagDatabasePreflightConfig.verify(dataSource))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("当前数据库用户无法启用扩展 vector")
            .hasMessageContaining("permission denied");
        verify(statement).execute(org.mockito.ArgumentMatchers.contains("CREATE EXTENSION IF NOT EXISTS vector"));
    }

    private ResultSet resultSet(List<String> values) throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        AtomicInteger index = new AtomicInteger(-1);
        when(rs.next()).thenAnswer(invocation -> index.incrementAndGet() < values.size());
        lenient().when(rs.getString(1)).thenAnswer(invocation -> values.get(index.get()));
        return rs;
    }
}
