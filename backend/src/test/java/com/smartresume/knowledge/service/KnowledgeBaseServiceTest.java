package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.smartresume.knowledge.config.KnowledgeProperties;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.mapper.KnowledgeBaseMapper;
import com.smartresume.knowledge.mapper.KnowledgeChunkMapper;
import com.smartresume.knowledge.mapper.KnowledgeDocumentMapper;
import com.smartresume.knowledge.mapper.KnowledgeFileMapper;
import com.smartresume.knowledge.mapper.KnowledgeJobMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class KnowledgeBaseServiceTest {

    private KnowledgeBaseMapper baseMapper;
    private KnowledgeBaseService service;

    @BeforeEach
    void setUp() {
        baseMapper = mock(KnowledgeBaseMapper.class);
        service = new KnowledgeBaseService(
            baseMapper,
            mock(KnowledgeDocumentMapper.class),
            mock(KnowledgeFileMapper.class),
            mock(KnowledgeChunkMapper.class),
            mock(KnowledgeJobMapper.class),
            mock(KnowledgeJobService.class),
            mock(KnowledgeStorage.class),
            new KnowledgeProperties(),
            mock(JsonMapper.class)
        );
    }

    @Test
    void updateStatusPersistsClearedErrorMessageWhenNull() {
        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId("kb-1");
        entity.setStatus("PARTIAL");
        entity.setErrorMessage("MinerU failed: previous error");
        when(baseMapper.selectOneById("kb-1")).thenReturn(entity);

        service.updateStatus("kb-1", "READY", "FULL", null, null, null, null, null);

        assertThat(entity.getStatus()).isEqualTo("READY");
        assertThat(entity.getIndexMode()).isEqualTo("FULL");
        assertThat(entity.getErrorMessage()).isNull();
        verify(baseMapper).update(entity, false);
    }

    @Test
    void updateStatusPersistsNewErrorMessage() {
        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId("kb-1");
        when(baseMapper.selectOneById("kb-1")).thenReturn(entity);

        service.updateStatus("kb-1", "FAILED", null, null, null, null, null, "new failure");

        assertThat(entity.getErrorMessage()).isEqualTo("new failure");
        verify(baseMapper).update(entity, false);
    }
}
