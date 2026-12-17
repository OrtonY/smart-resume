package com.smartresume.knowledge.service;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class CodeChunker {

    private static final int WINDOW_LINES = 60;
    private static final int WINDOW_OVERLAP = 10;
    private static final int MAX_SYMBOL_LINES = 160;
    private static final int SYMBOL_SPLIT_WINDOW = 110;
    private static final int SYMBOL_SPLIT_OVERLAP = 15;

    private static final Pattern PYTHON_SYMBOL = Pattern.compile(
        "^(?:async\\s+)?(def|class)\\s+([A-Za-z_][A-Za-z0-9_]*)"
    );
    private static final Pattern JS_TS_SYMBOL = Pattern.compile(
        "^(?:export\\s+)?(?:default\\s+)?(?:declare\\s+)?(?:async\\s+)?"
            + "(?:(function|class|interface|enum|type)\\s+([A-Za-z_$][A-Za-z0-9_$]*)"
            + "|(?:const|let|var)\\s+([A-Za-z_$][A-Za-z0-9_$]*)\\s*=)"
    );

    private final JsonMapper jsonMapper;

    public CodeChunker(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public CodeChunkResult chunk(String path, String language, String text) {
        String normalized = DocumentChunker.normalize(text);
        if (normalized.isBlank()) {
            return new CodeChunkResult(List.of(), "[]");
        }
        String[] rawLines = normalized.split("\n", -1);
        int lineCount = rawLines.length;
        if (lineCount > 0 && rawLines[lineCount - 1].isEmpty()) {
            lineCount--;
        }
        if (lineCount <= 0) {
            return new CodeChunkResult(List.of(), "[]");
        }
        List<String> lines = new ArrayList<>(lineCount);
        for (int i = 0; i < lineCount; i++) {
            lines.add(rawLines[i]);
        }
        List<Map<String, Object>> outline = new ArrayList<>();
        List<ChunkDraft> chunks = new ArrayList<>();
        switch (language) {
            case "java" -> {
                boolean parsed = chunkJava(path, lines, outline, chunks);
                if (!parsed) {
                    outline.clear();
                    chunks.clear();
                    chunkWindow(path, language, lines, 0, lineCount, null, "code", chunks, outline);
                }
            }
            case "python" -> chunkRegex(path, language, lines, PYTHON_SYMBOL, false, outline, chunks);
            case "javascript", "typescript" -> chunkRegex(path, language, lines, JS_TS_SYMBOL, true, outline, chunks);
            default -> chunkWindow(path, language, lines, 0, lineCount, null, "code", chunks, outline);
        }
        int index = 0;
        List<ChunkDraft> indexed = new ArrayList<>(chunks.size());
        for (ChunkDraft chunk : chunks) {
            indexed.add(new ChunkDraft(
                "CODE",
                chunk.sourceRef(),
                index++,
                chunk.content(),
                chunk.tokenCount(),
                chunk.lexicalText(),
                chunk.metadata()
            ));
        }
        String outlineJson;
        try {
            outlineJson = jsonMapper.writeValueAsString(outline);
        } catch (RuntimeException e) {
            outlineJson = "[]";
        }
        return new CodeChunkResult(indexed, outlineJson);
    }

    private boolean chunkJava(
        String path,
        List<String> lines,
        List<Map<String, Object>> outline,
        List<ChunkDraft> chunks
    ) {
        JavaParser parser = new JavaParser(
            new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
        );
        ParseResult<CompilationUnit> result;
        try {
            result = parser.parse(String.join("\n", lines));
        } catch (RuntimeException e) {
            return false;
        }
        if (!result.isSuccessful() || result.getResult() == null || result.getResult().isEmpty()) {
            return false;
        }
        CompilationUnit unit = result.getResult().get();
        int minLine = Integer.MAX_VALUE;
        List<TypeDeclaration<?>> types = new ArrayList<>();
        for (TypeDeclaration<?> type : unit.findAll(TypeDeclaration.class)) {
            types.add(type);
        }
        if (types.isEmpty()) {
            return false;
        }
        for (TypeDeclaration<?> type : types) {
            int typeStart = beginLine(type);
            int typeEnd = endLine(type, lines.size());
            String typeName = type.getNameAsString();
            String kind = typeKind(type);
            outline.add(outlineEntry(typeName, kind, typeStart, typeEnd, firstLine(lines, typeStart)));
            int firstMemberStart = Integer.MAX_VALUE;
            for (BodyDeclaration<?> member : type.getMembers()) {
                if (member instanceof MethodDeclaration method) {
                    int start = beginLine(method);
                    int end = endLine(method, lines.size());
                    firstMemberStart = Math.min(firstMemberStart, start);
                    String symbol = typeName + "." + method.getNameAsString();
                    outline.add(outlineEntry(method.getNameAsString(), "method", start, end,
                        method.getDeclarationAsString(false, false, false)));
                    addSymbolChunk(path, "java", lines, start, end, symbol, "method", chunks);
                } else if (member instanceof ConstructorDeclaration constructor) {
                    int start = beginLine(constructor);
                    int end = endLine(constructor, lines.size());
                    firstMemberStart = Math.min(firstMemberStart, start);
                    String symbol = typeName + "." + constructor.getNameAsString();
                    outline.add(outlineEntry(constructor.getNameAsString(), "constructor", start, end,
                        constructor.getDeclarationAsString(false, false, false)));
                    addSymbolChunk(path, "java", lines, start, end, symbol, "constructor", chunks);
                } else if (member instanceof FieldDeclaration field) {
                    int start = beginLine(field);
                    int end = endLine(field, lines.size());
                    String fieldName = field.getVariables().isEmpty()
                        ? "field"
                        : field.getVariables().get(0).getNameAsString();
                    outline.add(outlineEntry(fieldName, "field", start, end, firstLine(lines, start)));
                }
            }
            int headerEnd = firstMemberStart == Integer.MAX_VALUE
                ? typeEnd
                : Math.max(typeStart, Math.min(typeEnd, firstMemberStart - 1));
            if (headerEnd >= typeStart) {
                addSymbolChunk(path, "java", lines, typeStart, headerEnd, typeName, kind, chunks);
            }
            minLine = Math.min(minLine, typeStart);
        }
        // Imports / package declarations / top-level comments above the first type.
        if (minLine > 1) {
            addSymbolChunk(path, "java", lines, 1, minLine - 1, "<file-header>", "header", chunks);
        }
        return true;
    }

    private void chunkRegex(
        String path,
        String language,
        List<String> lines,
        Pattern pattern,
        boolean jsPattern,
        List<Map<String, Object>> outline,
        List<ChunkDraft> chunks
    ) {
        List<Symbol> symbols = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (!jsPattern && (line.isEmpty() || Character.isWhitespace(line.charAt(0)))) {
                continue;
            }
            Matcher matcher = pattern.matcher(line);
            if (!matcher.find()) {
                continue;
            }
            String kind;
            String name;
            if (jsPattern) {
                if (matcher.group(1) != null) {
                    kind = matcher.group(1);
                    name = matcher.group(2);
                } else {
                    kind = "variable";
                    name = matcher.group(3);
                }
            } else {
                kind = matcher.group(1).equals("class") ? "class" : "function";
                name = matcher.group(2);
            }
            symbols.add(new Symbol(name, kind, i + 1));
        }
        if (symbols.isEmpty()) {
            chunkWindow(path, language, lines, 0, lines.size(), null, "code", chunks, outline);
            return;
        }
        for (int i = 0; i < symbols.size(); i++) {
            Symbol symbol = symbols.get(i);
            int start = symbol.startLine();
            int end = i + 1 < symbols.size() ? symbols.get(i + 1).startLine() - 1 : lines.size();
            if (end < start) {
                continue;
            }
            outline.add(outlineEntry(symbol.name(), symbol.kind(), start, end, firstLine(lines, start)));
            addSymbolChunk(path, language, lines, start, end, symbol.name(), symbol.kind(), chunks);
            if (i == 0 && start > 1) {
                addSymbolChunk(path, language, lines, 1, start - 1, "<file-header>", "header", chunks);
            }
        }
    }

    private void addSymbolChunk(
        String path,
        String language,
        List<String> lines,
        int startLine,
        int endLine,
        String symbol,
        String kind,
        List<ChunkDraft> chunks
    ) {
        int length = endLine - startLine + 1;
        if (length <= 0) {
            return;
        }
        if (length <= MAX_SYMBOL_LINES) {
            chunks.add(makeChunk(path, language, lines, startLine, endLine, symbol, kind));
            return;
        }
        int start = startLine;
        while (start <= endLine) {
            int end = Math.min(endLine, start + SYMBOL_SPLIT_WINDOW - 1);
            chunks.add(makeChunk(path, language, lines, start, end, symbol, kind));
            if (end >= endLine) {
                break;
            }
            start = Math.max(start + 1, end - SYMBOL_SPLIT_OVERLAP + 1);
        }
    }

    private void chunkWindow(
        String path,
        String language,
        List<String> lines,
        int startLineOneBased,
        int endLineOneBased,
        String symbol,
        String kind,
        List<ChunkDraft> chunks,
        List<Map<String, Object>> outline
    ) {
        int start = Math.max(1, startLineOneBased);
        int endLimit = Math.min(lines.size(), endLineOneBased);
        while (start <= endLimit) {
            int end = Math.min(endLimit, start + WINDOW_LINES - 1);
            chunks.add(makeChunk(path, language, lines, start, end, symbol, kind));
            if (end >= endLimit) {
                break;
            }
            start = Math.max(start + 1, end - WINDOW_OVERLAP + 1);
        }
    }

    private ChunkDraft makeChunk(
        String path,
        String language,
        List<String> lines,
        int startLine,
        int endLine,
        String symbol,
        String kind
    ) {
        String content = String.join("\n", lines.subList(startLine - 1, endLine));
        String label = symbol == null || symbol.isBlank() ? path : symbol;
        String lexicalText = "// " + path + ":" + startLine + "-" + endLine + " · " + label + "\n" + content;
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("path", path);
        metadata.put("language", language);
        metadata.put("symbol", symbol);
        metadata.put("kind", kind);
        metadata.put("startLine", startLine);
        metadata.put("endLine", endLine);
        int tokenCount = Math.max(1, (int) Math.ceil(content.length() / 2.0));
        return new ChunkDraft("CODE", path, 0, content, tokenCount, lexicalText, metadata);
    }

    private Map<String, Object> outlineEntry(String name, String kind, int startLine, int endLine, String signature) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("name", name);
        entry.put("kind", kind);
        entry.put("startLine", startLine);
        entry.put("endLine", endLine);
        entry.put("signature", signature == null ? "" : signature.length() > 300 ? signature.substring(0, 300) : signature);
        return entry;
    }

    private String typeKind(TypeDeclaration<?> type) {
        if (type instanceof ClassOrInterfaceDeclaration coid) {
            return coid.isInterface() ? "interface" : "class";
        }
        String simple = type.getClass().getSimpleName();
        return switch (simple) {
            case "EnumDeclaration" -> "enum";
            case "RecordDeclaration" -> "record";
            case "AnnotationDeclaration" -> "annotation";
            default -> simple.toLowerCase();
        };
    }

    private int beginLine(com.github.javaparser.ast.Node node) {
        return node.getBegin().map(position -> position.line).orElse(1);
    }

    private int endLine(com.github.javaparser.ast.Node node, int maxLine) {
        return Math.min(maxLine, node.getEnd().map(position -> position.line).orElse(maxLine));
    }

    private String firstLine(List<String> lines, int lineNumber) {
        if (lineNumber < 1 || lineNumber > lines.size()) {
            return "";
        }
        String trimmed = lines.get(lineNumber - 1).trim();
        return trimmed.length() > 300 ? trimmed.substring(0, 300) : trimmed;
    }

    private record Symbol(String name, String kind, int startLine) {
    }

    public record CodeChunkResult(List<ChunkDraft> chunks, String outlineJson) {
    }
}
