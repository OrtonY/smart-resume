package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartresume.knowledge.config.KnowledgeProperties;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

class DocumentParsingServiceMineruTest {

    @TempDir
    Path tempDir;

    private final KnowledgeProperties properties = new KnowledgeProperties();
    private final DocumentParsingService service = new DocumentParsingService(properties, new JsonMapper());
    private HttpServer server;
    private Path pdf;

    @BeforeEach
    void setUp() throws Exception {
        pdf = tempDir.resolve("sample.pdf");
        Files.write(pdf, createPdfWithText("MinerU fallback works"));
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void callsMineruFileParseWithConfiguredBackendAndReadsMarkdownResult() throws Exception {
        AtomicReference<String> body = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/file_parse", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1));
            respond(exchange, 200, "{\"results\":{\"sample.pdf\":{\"md_content\":\"# MinerU Title\\n\\nParsed by MinerU\"}}}");
        });
        server.start();
        properties.setMineruBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setMineruBackend("pipeline");

        ParsedDocument parsed = service.parse(pdf, "sample.pdf", "application/pdf");

        assertThat(parsed.parser()).isEqualTo("mineru");
        assertThat(parsed.degraded()).isFalse();
        assertThat(parsed.markdown()).contains("# MinerU Title").contains("Parsed by MinerU");
        assertThat(body.get()).contains("name=\"backend\"").contains("\r\npipeline\r\n");
        assertThat(body.get()).contains("name=\"return_md\"").contains("name=\"files\"; filename=\"sample.pdf\"");
    }

    @Test
    void mineruFailureFallsBackToPdfBoxAndMarksDocumentDegraded() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/file_parse", exchange -> respond(exchange, 503, "{\"error\":\"busy\"}"));
        server.start();
        properties.setMineruBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());

        ParsedDocument parsed = service.parse(pdf, "sample.pdf", "application/pdf");

        assertThat(parsed.parser()).isEqualTo("pdfbox");
        assertThat(parsed.degraded()).isTrue();
        assertThat(parsed.warning()).contains("MinerU failed").contains("PDFBox");
        assertThat(parsed.markdown()).contains("MinerU fallback works");
        assertThat(parsed.pageCount()).isEqualTo(1);
    }

    @Test
    void noMineruConfigurationUsesPdfBoxWithDegradedNotice() {
        ParsedDocument parsed = service.parse(pdf, "sample.pdf", "application/pdf");

        assertThat(parsed.parser()).isEqualTo("pdfbox");
        assertThat(parsed.degraded()).isTrue();
        assertThat(parsed.warning()).contains("未配置 MinerU");
    }

    private byte[] createPdfWithText(String text) throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(50, 700);
                stream.showText(text);
                stream.endText();
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }

    private void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
