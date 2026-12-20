package com.smartresume.knowledge.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class DocumentChunker {

    private static final int MAX_CHARS = 900;
    private static final int MIN_CHARS = 260;
    private static final int OVERLAP_CHARS = 100;
    private static final int LONG_BLOCK_WINDOW = MAX_CHARS - OVERLAP_CHARS - 2;
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*#*\\s*$");

    public List<ChunkDraft> chunk(String documentId, String filename, String markdown) {
        String normalized = normalize(markdown);
        if (normalized.isBlank()) {
            return List.of();
        }
        List<Section> sections = splitSections(normalized);
        List<ChunkDraft> chunks = new ArrayList<>();
        int index = 0;
        for (Section section : sections) {
            List<String> blocks = splitBlocks(section.body());
            List<String> packed = pack(blocks);
            for (String body : packed) {
                if (body.isBlank()) {
                    continue;
                }
                String headingPath = section.headingPath();
                String header = headingPath.isBlank() ? filename : filename + " > " + headingPath;
                String content = header + "\n\n" + body;
                Map<String, Object> metadata = new LinkedHashMap<>();
                metadata.put("documentId", documentId);
                metadata.put("filename", filename);
                metadata.put("headingPath", headingPath);
                chunks.add(new ChunkDraft(
                    "DOCUMENT",
                    filename,
                    index++,
                    content,
                    estimateTokens(content),
                    content,
                    metadata
                ));
            }
        }
        return chunks;
    }

    private List<Section> splitSections(String markdown) {
        String[] lines = markdown.split("\n", -1);
        List<String> headingStack = new ArrayList<>();
        List<Section> sections = new ArrayList<>();
        StringBuilder body = new StringBuilder();
        String currentPath = "";
        String fenceMarker = null;

        for (String line : lines) {
            String strippedLeading = line.stripLeading();
            if (fenceMarker != null) {
                // Fenced code may contain '#' comments and blank lines; keep it in the current
                // section verbatim so headings inside code never rewrite the heading path.
                body.append(line).append('\n');
                if (isClosingFence(strippedLeading, fenceMarker)) {
                    fenceMarker = null;
                }
                continue;
            }
            String marker = fenceMarker(strippedLeading);
            if (marker != null) {
                fenceMarker = marker;
                body.append(line).append('\n');
                continue;
            }
            Matcher matcher = HEADING.matcher(line);
            if (matcher.matches()) {
                if (!body.toString().isBlank()) {
                    sections.add(new Section(currentPath, body.toString().strip()));
                }
                body.setLength(0);
                int level = matcher.group(1).length();
                String title = matcher.group(2).trim();
                while (headingStack.size() < level) {
                    headingStack.add("");
                }
                while (headingStack.size() > level) {
                    headingStack.remove(headingStack.size() - 1);
                }
                headingStack.set(level - 1, title);
                currentPath = String.join(" > ", headingStack.stream().filter(s -> !s.isBlank()).toList());
            } else {
                body.append(line).append('\n');
            }
        }
        if (!body.toString().isBlank()) {
            sections.add(new Section(currentPath, body.toString().strip()));
        }
        return sections;
    }

    /**
     * Splits a section into blank-line separated blocks, keeping fenced code blocks (including
     * their internal blank lines) as a single block.
     */
    private List<String> splitBlocks(String body) {
        List<String> blocks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        String fenceMarker = null;
        for (String line : body.split("\n", -1)) {
            String strippedLeading = line.stripLeading();
            if (fenceMarker != null) {
                appendLine(current, line);
                if (isClosingFence(strippedLeading, fenceMarker)) {
                    fenceMarker = null;
                }
                continue;
            }
            if (line.isBlank()) {
                flushBlock(current, blocks);
                continue;
            }
            String marker = fenceMarker(strippedLeading);
            if (marker != null) {
                fenceMarker = marker;
            }
            appendLine(current, line);
        }
        flushBlock(current, blocks);
        return blocks;
    }

    private void appendLine(StringBuilder block, String line) {
        if (!block.isEmpty()) {
            block.append('\n');
        }
        block.append(line);
    }

    private void flushBlock(StringBuilder block, List<String> blocks) {
        String value = block.toString().strip();
        if (!value.isEmpty()) {
            blocks.add(value);
        }
        block.setLength(0);
    }

    private List<String> pack(List<String> blocks) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String rawBlock : blocks) {
            String block = rawBlock.strip();
            if (block.isEmpty()) {
                continue;
            }
            if (block.length() > MAX_CHARS) {
                String previousChunk = null;
                if (!current.isEmpty()) {
                    previousChunk = current.toString();
                    result.add(previousChunk);
                    current.setLength(0);
                }
                for (String window : splitLongBlock(block)) {
                    String chunk = window;
                    if (previousChunk != null) {
                        String overlap = tail(previousChunk, OVERLAP_CHARS);
                        if (!overlap.isEmpty() && overlap.length() + 2 + window.length() <= MAX_CHARS) {
                            chunk = overlap + "\n\n" + window;
                        }
                    }
                    result.add(chunk);
                    previousChunk = chunk;
                }
                continue;
            }
            appendBlock(result, current, block);
        }
        if (!current.isEmpty()) {
            result.add(current.toString());
        }
        return result;
    }

    private void appendBlock(List<String> result, StringBuilder current, String block) {
        if (current.isEmpty()) {
            current.append(block);
            return;
        }
        if (current.length() + 2 + block.length() <= MAX_CHARS) {
            current.append("\n\n").append(block);
            return;
        }
        String previous = current.toString();
        result.add(previous);
        current.setLength(0);
        String overlap = tail(previous, OVERLAP_CHARS);
        if (!overlap.isEmpty() && overlap.length() + 2 + block.length() <= MAX_CHARS) {
            current.append(overlap).append("\n\n").append(block);
        } else {
            current.append(block);
        }
    }

    /**
     * Splits an over-long block on sentence/line boundaries when possible, falling back to a
     * whitespace or hard cut. Every window fits into a chunk together with the overlap prefix.
     */
    private List<String> splitLongBlock(String block) {
        List<String> windows = new ArrayList<>();
        int length = block.length();
        int start = 0;
        while (start < length) {
            if (length - start <= LONG_BLOCK_WINDOW) {
                String tail = block.substring(start).strip();
                if (!tail.isEmpty()) {
                    windows.add(tail);
                }
                break;
            }
            int hardEnd = start + LONG_BLOCK_WINDOW;
            int end = findBoundary(block, start, hardEnd);
            if (end <= start) {
                end = hardEnd;
            }
            String window = block.substring(start, end).strip();
            if (!window.isEmpty()) {
                windows.add(window);
            }
            start = end;
            while (start < length && Character.isWhitespace(block.charAt(start))) {
                start++;
            }
        }
        return windows;
    }

    private int findBoundary(String text, int start, int hardEnd) {
        int floor = Math.max(start + MIN_CHARS, hardEnd - 240);
        for (int i = hardEnd - 1; i >= floor; i--) {
            char c = text.charAt(i);
            if (isCjkSentenceEnd(c) || c == '\n') {
                return i + 1;
            }
            if (isAsciiSentenceEnd(c)
                && (i + 1 >= text.length() || Character.isWhitespace(text.charAt(i + 1)) || isCjk(text.charAt(i + 1)))) {
                return i + 1;
            }
        }
        int whitespaceFloor = Math.max(start + 1, hardEnd - 40);
        for (int i = hardEnd - 1; i >= whitespaceFloor; i--) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i + 1;
            }
        }
        return -1;
    }

    private boolean isCjkSentenceEnd(char c) {
        return c == '。' || c == '！' || c == '？' || c == '；';
    }

    private boolean isAsciiSentenceEnd(char c) {
        return c == '.' || c == '!' || c == '?' || c == ';';
    }

    private boolean isCjk(char c) {
        return c >= '\u4e00' && c <= '\u9fff';
    }

    private String tail(String value, int maxChars) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return value.length() <= maxChars ? value : value.substring(value.length() - maxChars);
    }

    private String fenceMarker(String strippedLeading) {
        if (strippedLeading.startsWith("```")) {
            return runOf(strippedLeading, '`');
        }
        if (strippedLeading.startsWith("~~~")) {
            return runOf(strippedLeading, '~');
        }
        return null;
    }

    private String runOf(String value, char marker) {
        int end = 0;
        while (end < value.length() && value.charAt(end) == marker) {
            end++;
        }
        return value.substring(0, end);
    }

    private boolean isClosingFence(String strippedLeading, String fenceMarker) {
        if (strippedLeading.isEmpty() || fenceMarker == null || fenceMarker.isEmpty()) {
            return false;
        }
        char markerChar = fenceMarker.charAt(0);
        if (strippedLeading.charAt(0) != markerChar) {
            return false;
        }
        int run = 0;
        while (run < strippedLeading.length() && strippedLeading.charAt(run) == markerChar) {
            run++;
        }
        return run >= fenceMarker.length() && strippedLeading.substring(run).isBlank();
    }

    private int estimateTokens(String content) {
        return Math.max(1, (int) Math.ceil(content.length() / 2.0));
    }

    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String result = value.replace("\r\n", "\n").replace('\r', '\n');
        if (!result.isEmpty() && result.charAt(0) == '\ufeff') {
            result = result.substring(1);
        }
        return result;
    }

    private record Section(String headingPath, String body) {
    }
}
