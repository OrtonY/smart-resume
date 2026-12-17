package com.smartresume.knowledge.service;

import com.smartresume.knowledge.config.KnowledgeProperties;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class DocumentParsingService {

    private static final Logger log = LoggerFactory.getLogger(DocumentParsingService.class);
    public static final Set<String> SUPPORTED_EXTENSIONS = Set.of(
        ".pdf", ".docx", ".pptx", ".xlsx", ".md", ".markdown", ".txt", ".html", ".htm"
    );

    private final KnowledgeProperties properties;
    private final JsonMapper jsonMapper;
    private final HttpClient httpClient;

    public DocumentParsingService(KnowledgeProperties properties, JsonMapper jsonMapper) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    public boolean isSupported(String filename) {
        if (filename == null) {
            return false;
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        return dot >= 0 && SUPPORTED_EXTENSIONS.contains(lower.substring(dot));
    }

    public ParsedDocument parse(Path file, String filename, String mimeType) {
        String extension = extension(filename);
        try {
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length == 0) {
                throw new DocumentParseException("Document is empty");
            }
            return switch (extension) {
                case ".pdf" -> parsePdf(file, bytes, filename);
                case ".docx" -> new ParsedDocument(parseDocx(bytes), false, null, null, "java");
                case ".pptx" -> new ParsedDocument(parsePptx(bytes), false, null, null, "java");
                case ".xlsx" -> new ParsedDocument(parseXlsx(bytes), false, null, null, "java");
                case ".md", ".markdown", ".txt" -> new ParsedDocument(decodeText(bytes), false, null, null, "java");
                case ".html", ".htm" -> new ParsedDocument(parseHtml(decodeText(bytes)), false, null, null, "java");
                default -> throw new DocumentParseException("Unsupported document type: " + extension);
            };
        } catch (DocumentParseException e) {
            throw e;
        } catch (Exception e) {
            throw new DocumentParseException("Failed to parse " + filename + ": " + e.getMessage(), e);
        }
    }

    private ParsedDocument parsePdf(Path file, byte[] bytes, String filename) {
        String mineruUrl = properties.getMineruBaseUrl();
        String mineruError = null;
        if (mineruUrl != null && !mineruUrl.isBlank()) {
            try {
                String markdown = parsePdfWithMineru(bytes, filename, mineruUrl);
                if (markdown != null && !markdown.isBlank()) {
                    return new ParsedDocument(markdown, false, null, null, "mineru");
                }
                mineruError = "MinerU returned an empty markdown result";
            } catch (Exception e) {
                mineruError = "MinerU failed: " + e.getMessage();
                log.warn("MinerU PDF parsing failed for {}: {}", filename, e.getMessage());
            }
        }
        // Fallback: PDFBox text-layer extraction; always marked as degraded when MinerU was attempted.
        try (PDDocument document = Loader.loadPDF(bytes)) {
            int pageCount = document.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();
            StringBuilder sb = new StringBuilder();
            for (int page = 1; page <= pageCount; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(document);
                sb.append("# Page ").append(page).append("\n\n");
                if (text != null && !text.isBlank()) {
                    sb.append(text.strip()).append("\n\n");
                }
            }
            String markdown = sb.toString().strip();
            boolean hasText = pageCount > 0 && hasMeaningfulText(markdown);
            if (!hasText) {
                throw new DocumentParseException(
                    "PDF has no extractable text layer (possibly a scanned document)"
                        + (mineruError != null ? "; " + mineruError : "")
                );
            }
            // Any PDFBox fallback (MinerU failed or not configured) is a degraded parse and is
            // surfaced as PARTIAL with the warning so users know layout/tables may be missing.
            boolean degraded = true;
            String warning;
            if (mineruUrl == null || mineruUrl.isBlank()) {
                warning = "未配置 MinerU，已降级为 PDFBox 文本层提取，可能丢失表格/版面/扫描件内容";
            } else if (mineruError != null) {
                warning = mineruError + "; 已降级为 PDFBox 文本层提取，可能丢失表格/版面/扫描件内容";
            } else {
                warning = "已降级为 PDFBox 文本层提取，可能丢失表格/版面/扫描件内容";
            }
            return new ParsedDocument(markdown, degraded, warning, pageCount, "pdfbox");
        } catch (DocumentParseException e) {
            throw e;
        } catch (Exception e) {
            throw new DocumentParseException("PDFBox extraction failed: " + e.getMessage(), e);
        }
    }

    private boolean hasMeaningfulText(String markdown) {
        // Remove "# Page N" markers before checking.
        String stripped = markdown.replaceAll("(?m)^# Page \\d+\\s*$", "").strip();
        return !stripped.isBlank();
    }

    private String parsePdfWithMineru(byte[] bytes, String filename, String baseUrl) throws Exception {
        String root = baseUrl.trim();
        while (root.endsWith("/")) {
            root = root.substring(0, root.length() - 1);
        }
        String boundary = "----SmartResumeMineru" + System.currentTimeMillis();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        String safeFilename = filename == null ? "document.pdf" : filename.replaceAll("[\\r\\n\"]", "_");
        body.write(("--" + boundary + "\r\n"
            + "Content-Disposition: form-data; name=\"files\"; filename=\"" + safeFilename + "\"\r\n"
            + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(bytes);
        StringBuilder fields = new StringBuilder();
        fields.append("\r\n--").append(boundary).append("\r\n")
            .append("Content-Disposition: form-data; name=\"return_md\"\r\n\r\ntrue\r\n");
        String backend = properties.getMineruBackend() == null ? "" : properties.getMineruBackend().trim();
        if (!backend.isEmpty()) {
            if (!backend.matches("[A-Za-z0-9_-]+")) {
                throw new DocumentParseException("Invalid MinerU backend configuration: " + backend);
            }
            fields.append("--").append(boundary).append("\r\n")
                .append("Content-Disposition: form-data; name=\"backend\"\r\n\r\n")
                .append(backend).append("\r\n");
        }
        fields.append("--").append(boundary).append("--\r\n");
        body.write(fields.toString().getBytes(StandardCharsets.UTF_8));
        String url = root + "/file_parse";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(Math.max(5, properties.getMineruTimeoutSeconds())))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .header("Accept", "application/json")
            .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
            .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new DocumentParseException("MinerU HTTP " + response.statusCode() + ": " + abbreviate(response.body(), 300));
        }
        JsonNode rootNode = jsonMapper.readTree(response.body());
        String markdown = extractMineruMarkdown(rootNode);
        if (markdown == null || markdown.isBlank()) {
            throw new DocumentParseException("MinerU response did not contain markdown");
        }
        return markdown;
    }

    private String extractMineruMarkdown(JsonNode node) {
        if (node == null) {
            return null;
        }
        for (String key : List.of("md_content", "markdown", "md")) {
            JsonNode value = node.get(key);
            if (value != null && value.isString() && !value.asString().isBlank()) {
                return value.asString();
            }
        }
        JsonNode results = node.get("results");
        if (results != null && results.isObject()) {
            for (Map.Entry<String, JsonNode> entry : results.properties()) {
                String nested = extractMineruMarkdown(entry.getValue());
                if (nested != null) {
                    return nested;
                }
            }
        }
        if (node.isObject() && node.properties().size() == 1) {
            for (Map.Entry<String, JsonNode> entry : node.properties()) {
                if (entry.getValue().isObject()) {
                    return extractMineruMarkdown(entry.getValue());
                }
            }
        }
        return null;
    }

    private String parseDocx(byte[] bytes) throws IOException {
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            StringBuilder sb = new StringBuilder();
            for (IBodyElement element : document.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    String text = paragraph.getText();
                    if (text == null || text.isBlank()) {
                        continue;
                    }
                    String style = paragraph.getStyle();
                    if (style != null && (style.toLowerCase(Locale.ROOT).contains("heading") || style.contains("标题"))) {
                        String digits = style.replaceAll("\\D+", "");
                        int level = digits.isEmpty() ? 1 : Math.max(1, Math.min(6, Integer.parseInt(digits)));
                        sb.append("#".repeat(level)).append(' ').append(text.trim()).append("\n\n");
                    } else {
                        sb.append(text.trim()).append("\n\n");
                    }
                } else if (element instanceof XWPFTable table) {
                    appendDocxTable(sb, table);
                }
            }
            return sb.toString().strip();
        }
    }

    private void appendDocxTable(StringBuilder sb, XWPFTable table) {
        for (XWPFTableRow row : table.getRows()) {
            List<String> cells = new ArrayList<>();
            for (XWPFTableCell cell : row.getTableCells()) {
                String text = cell.getText();
                cells.add(text == null ? "" : text.replace("\n", " ").replace("|", "\\|").trim());
            }
            if (!cells.isEmpty()) {
                sb.append("| ").append(String.join(" | ", cells)).append(" |\n");
            }
        }
        sb.append("\n");
    }

    private String parsePptx(byte[] bytes) throws IOException {
        try (XMLSlideShow slideShow = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
            StringBuilder sb = new StringBuilder();
            int index = 1;
            for (XSLFSlide slide : slideShow.getSlides()) {
                sb.append("## Slide ").append(index++).append("\n\n");
                for (XSLFShape shape : slide.getShapes()) {
                    if (shape instanceof XSLFTextShape textShape) {
                        String text = textShape.getText();
                        if (text != null && !text.isBlank()) {
                            sb.append(text.strip()).append("\n\n");
                        }
                    }
                }
            }
            return sb.toString().strip();
        }
    }

    private String parseXlsx(byte[] bytes) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            DataFormatter formatter = new DataFormatter();
            StringBuilder sb = new StringBuilder();
            for (Sheet sheet : workbook) {
                sb.append("## ").append(sheet.getSheetName()).append("\n\n");
                int lastRow = Math.min(sheet.getLastRowNum(), 5000);
                for (int i = 0; i <= lastRow; i++) {
                    Row row = sheet.getRow(i);
                    if (row == null) {
                        continue;
                    }
                    List<String> cells = new ArrayList<>();
                    int lastCell = Math.min(row.getLastCellNum(), 100);
                    for (int j = 0; j < lastCell; j++) {
                        String value = formatter.formatCellValue(row.getCell(j));
                        if (value != null && !value.isBlank()) {
                            cells.add(value.replace("|", "\\|").strip());
                        } else {
                            cells.add("");
                        }
                    }
                    if (cells.stream().anyMatch(c -> !c.isBlank())) {
                        sb.append("| ").append(String.join(" | ", cells)).append(" |\n");
                    }
                }
                sb.append("\n");
            }
            return sb.toString().strip();
        }
    }

    private String decodeText(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == '\ufeff') {
            text = text.substring(1);
        }
        if (text.contains("\u0000")) {
            throw new DocumentParseException("Document appears to be binary, not UTF-8 text");
        }
        return text;
    }

    private String parseHtml(String html) {
        String result = html.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ");
        result = result.replaceAll("(?i)<br\\s*/?>", "\n");
        result = result.replaceAll("(?i)</(p|div|li|h[1-6]|tr|section|article)>", "\n");
        result = result.replaceAll("(?i)<h([1-6])[^>]*>", "\n\n");
        result = result.replaceAll("(?is)<[^>]+>", " ");
        result = result.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'");
        result = result.replaceAll("[\\t ]+", " ").replaceAll("\\n\\s*\\n\\s*\\n+", "\n\n");
        return result.strip();
    }

    private String extension(String filename) {
        if (filename == null) {
            return "";
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        return dot >= 0 ? lower.substring(dot) : "";
    }

    private String abbreviate(String value, int max) {
        if (value == null) {
            return "";
        }
        String normalized = value.replaceAll("\\s+", " ").trim();
        return normalized.length() <= max ? normalized : normalized.substring(0, max) + "...";
    }
}
