package com.smartresume.ai.config;

import javax.sql.DataSource;
import org.springframework.ai.chat.memory.repository.jdbc.JdbcChatMemoryRepository;
import org.springframework.ai.chat.memory.repository.jdbc.JdbcChatMemoryRepositoryDialect;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration
public class AiChatMemoryConfig {

    @Bean
    public JdbcChatMemoryRepository jdbcChatMemoryRepository(
        DataSource dataSource,
        PlatformTransactionManager transactionManager
    ) {
        return JdbcChatMemoryRepository.builder()
            .dataSource(dataSource)
            .transactionManager(transactionManager)
            .dialect(new LegacySchemaChatMemoryDialect())
            .build();
    }

    /**
     * Spring AI 2.1 introduced a {@code sequence_id} column on
     * {@code SPRING_AI_CHAT_MEMORY} and orders messages by it. The project schema is
     * intentionally unchanged (see {@code V7__create_spring_ai_chat_memory.sql}), so
     * this dialect keeps reading/writing the legacy columns and orders by timestamp.
     * The Spring AI 2.1 batch insert always binds five parameters (the fifth being the
     * sequence id); the generated INSERT therefore accepts a fifth parameter that is
     * intentionally ignored.
     */
    static final class LegacySchemaChatMemoryDialect implements JdbcChatMemoryRepositoryDialect {

        @Override
        public String getSelectMessagesSql() {
            return "SELECT content, type, timestamp FROM SPRING_AI_CHAT_MEMORY "
                + "WHERE conversation_id = ? ORDER BY timestamp";
        }

        @Override
        public String getInsertMessageSql() {
            return "INSERT INTO SPRING_AI_CHAT_MEMORY (conversation_id, content, type, timestamp) "
                + "SELECT ?, ?, ?, ? WHERE ? IS NOT NULL";
        }
    }
}
