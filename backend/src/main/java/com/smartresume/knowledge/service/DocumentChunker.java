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

        for (String line : lines) {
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

    private List<String> splitBlocks(String body) {
        List<String> blocks = new ArrayList<>();
        for (String candidate : body.split("\\n\\s*\\n")) {
            String block = candidate.strip();
            if (!block.isEmpty()) {
                blocks.add(block);
            }
        }
        return blocks;
    }

    private List<String> pack(List<String> blocks) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String block : blocks) {
            if (block.length() > MAX_CHARS) {
                if (!current.isEmpty()) {
                    result.add(current.toString());
                    current.setLength(0);
                }
                result.addAll(slidingWindow(block));
                continue;
            }
            if (current.length() > 0 && current.length() + 2 + block.length() > MAX_CHARS) {
                result.add(current.toString());
                String previous = current.toString();
                current.setLength(0);
                // Small overlap from the tail of the previous chunk keeps section context continuous.
                if (previous.length() > OVERLAP_CHARS) {
                    current.append(previous.substring(previous.length() - OVERLAP_CHARS)).append("\n\n");
                }
            }
            if (!current.isEmpty()) {
                current.append("\n\n");
            }
            current.append(block);
            if (current.length() >= MIN_CHARS * 2) {
                // keep packing until MAX_CHARS; no forced flush needed
            }
        }
        if (!current.isEmpty()) {
            result.add(current.toString());
        }
        return result;
    }

    private List<String> slidingWindow(String text) {
        List<String> result = new ArrayList<>();
        int start = 0;
        int size = MAX_CHARS - 100;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + size);
            result.add(text.substring(start, end));
            if (end >= text.length()) {
                break;
            }
            start = Math.max(end - OVERLAP_CHARS, start + 1);
        }
        return result;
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
