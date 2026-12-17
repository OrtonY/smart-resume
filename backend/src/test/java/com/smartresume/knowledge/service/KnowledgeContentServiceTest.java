package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.smartresume.common.exception.AppException;
import com.smartresume.common.security.CurrentUserContext;
import com.smartresume.knowledge.config.KnowledgeProperties;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.domain.KnowledgeChunkEntity;
import com.smartresume.knowledge.domain.KnowledgeDocumentEntity;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeDocumentContentResponse;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeFileContentResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;

class KnowledgeContentServiceTest {

    private static final long USER_ID = 7L;
    private static final String KB_ID = "kb-1";

    @TempDir
    Path tempDir;

    private KnowledgeBaseService knowledgeBaseService;
    private com.smartresume.knowledge.mapper.KnowledgeDocumentMapper documentMapper;
    private com.smartresume.knowledge.mapper.KnowledgeChunkMapper chunkMapper;
    private KnowledgeStorage storage;
    private KnowledgeContentService service;

    @BeforeEach
    void setUp() {
        knowledgeBaseService = mock(KnowledgeBaseService.class);
        documentMapper = mock(com.smartresume.knowledge.mapper.KnowledgeDocumentMapper.class);
        chunkMapper = mock(com.smartresume.knowledge.mapper.KnowledgeChunkMapper.class);
        KnowledgeProperties properties = new KnowledgeProperties();
        properties.setRootDir(tempDir.toString());
        storage = new KnowledgeStorage(properties);
        service = new KnowledgeContentService(knowledgeBaseService, documentMapper, chunkMapper, storage);
        CurrentUserContext.set(new CurrentUserContext.AuthenticatedUser(USER_ID, "tester", false));
    }

    @AfterEach
    void tearDown() {
        CurrentUserContext.clear();
    }

    private KnowledgeBaseEntity base(String type) {
        KnowledgeBaseEntity kb = new KnowledgeBaseEntity();
        kb.setId(KB_ID);
        kb.setUserId(USER_ID);
        kb.setType(type);
        return kb;
    }

    @Test
    void readsRepositoryFileWithLanguageAndSize() throws Exception {
        when(knowledgeBaseService.requireOwned(KB_ID, USER_ID)).thenReturn(base("CODE"));
        Path repoRoot = storage.repositoryRoot(USER_ID, KB_ID);
        Files.createDirectories(repoRoot.resolve("src"));
        Files.writeString(repoRoot.resolve("src/App.java"), "class App {}\n", StandardCharsets.UTF_8);

        KnowledgeFileContentResponse response = service.readRepositoryFile(KB_ID, "src/App.java");

        assertThat(response.path()).isEqualTo("src/App.java");
        assertThat(response.language()).isEqualTo("java");
        assertThat(response.content()).isEqualTo("class App {}\n");
        assertThat(response.truncated()).isFalse();
        assertThat(response.sizeBytes()).isEqualTo(13);
    }

    @Test
    void truncatesLargeRepositoryFiles() throws Exception {
        when(knowledgeBaseService.requireOwned(KB_ID, USER_ID)).thenReturn(base("CODE"));
        Path repoRoot = storage.repositoryRoot(USER_ID, KB_ID);
        Files.createDirectories(repoRoot);
        byte[] big = new byte[KnowledgeContentService.MAX_FILE_VIEW_BYTES + 128];
        java.util.Arrays.fill(big, (byte) 'a');
        Files.write(repoRoot.resolve("big.txt"), big);

        KnowledgeFileContentResponse response = service.readRepositoryFile(KB_ID, "big.txt");

        assertThat(response.truncated()).isTrue();
        assertThat(response.content().length()).isEqualTo(KnowledgeContentService.MAX_FILE_VIEW_BYTES);
        assertThat(response.sizeBytes()).isEqualTo(big.length);
    }

    @Test
    void rejectsTraversalAbsoluteAndDrivePaths() {
        when(knowledgeBaseService.requireOwned(KB_ID, USER_ID)).thenReturn(base("CODE"));

        assertBadRequest(() -> service.readRepositoryFile(KB_ID, "../secret.txt"), "error.knowledge.pathEscape");
        assertBadRequest(() -> service.readRepositoryFile(KB_ID, "/etc/passwd"), "error.knowledge.pathEscape");
        assertBadRequest(() -> service.readRepositoryFile(KB_ID, "C:\\temp\\a.txt"), "error.knowledge.pathEscape");
        assertBadRequest(() -> service.readRepositoryFile(KB_ID, " "), "error.knowledge.pathEscape");
    }

    @Test
    void rejectsBinaryAndMissingRepositoryFiles() throws Exception {
        when(knowledgeBaseService.requireOwned(KB_ID, USER_ID)).thenReturn(base("CODE"));
        Path repoRoot = storage.repositoryRoot(USER_ID, KB_ID);
        Files.createDirectories(repoRoot);
        Files.write(repoRoot.resolve("data.bin"), new byte[] {1, 0, 2, 3});

        AppException binary = org.junit.jupiter.api.Assertions.assertThrows(
            AppException.class, () -> service.readRepositoryFile(KB_ID, "data.bin"));
        assertThat(binary.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(binary.getMessageKey()).isEqualTo("error.knowledge.fileNotViewable");

        AppException missing = org.junit.jupiter.api.Assertions.assertThrows(
            AppException.class, () -> service.readRepositoryFile(KB_ID, "missing.txt"));
        assertThat(missing.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missing.getMessageKey()).isEqualTo("error.knowledge.fileNotFound");
    }

    @Test
    void rejectsFileViewOnDocumentKnowledgeBase() {
        when(knowledgeBaseService.requireOwned(KB_ID, USER_ID)).thenReturn(base("DOCUMENT"));

        assertBadRequest(() -> service.readRepositoryFile(KB_ID, "src/App.java"),
            "error.knowledge.codeKbViewRequired");
    }

    @Test
    void aggregatesDocumentChunksInReturnedOrder() {
        when(knowledgeBaseService.requireOwned(KB_ID, USER_ID)).thenReturn(base("DOCUMENT"));
        KnowledgeDocumentEntity document = new KnowledgeDocumentEntity();
        document.setId("doc-1");
        document.setKbId(KB_ID);
        document.setUserId(USER_ID);
        document.setFilename("notes.pdf");
        document.setStatus("PARTIAL");
        document.setErrorMessage("fallback warning");
        when(documentMapper.selectOneById("doc-1")).thenReturn(document);
        when(chunkMapper.selectListByQuery(any())).thenReturn(List.of(chunk("first"), chunk("second")));

        KnowledgeDocumentContentResponse response = service.readDocumentContent(KB_ID, "doc-1");

        assertThat(response.id()).isEqualTo("doc-1");
        assertThat(response.filename()).isEqualTo("notes.pdf");
        assertThat(response.status()).isEqualTo("PARTIAL");
        assertThat(response.errorMessage()).isEqualTo("fallback warning");
        assertThat(response.content()).isEqualTo("first\n\nsecond");
    }

    @Test
    void rejectsDocumentContentForMissingOrForeignDocument() {
        when(knowledgeBaseService.requireOwned(KB_ID, USER_ID)).thenReturn(base("DOCUMENT"));
        KnowledgeDocumentEntity foreign = new KnowledgeDocumentEntity();
        foreign.setId("doc-2");
        foreign.setKbId("other-kb");
        foreign.setUserId(USER_ID);
        when(documentMapper.selectOneById("doc-2")).thenReturn(foreign);

        AppException notFound = org.junit.jupiter.api.Assertions.assertThrows(
            AppException.class, () -> service.readDocumentContent(KB_ID, "doc-2"));
        assertThat(notFound.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notFound.getMessageKey()).isEqualTo("error.knowledge.documentNotFound");
    }

    @Test
    void rejectsDocumentContentViewOnCodeKnowledgeBase() {
        when(knowledgeBaseService.requireOwned(KB_ID, USER_ID)).thenReturn(base("CODE"));

        assertBadRequest(() -> service.readDocumentContent(KB_ID, "doc-1"),
            "error.knowledge.documentKbViewRequired");
    }

    private KnowledgeChunkEntity chunk(String content) {
        KnowledgeChunkEntity chunk = new KnowledgeChunkEntity();
        chunk.setContent(content);
        return chunk;
    }

    private void assertBadRequest(org.junit.jupiter.api.function.Executable action, String messageKey) {
        AppException exception = org.junit.jupiter.api.Assertions.assertThrows(AppException.class, action);
        assertThat(exception.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(exception.getMessageKey()).isEqualTo(messageKey);
    }
}
