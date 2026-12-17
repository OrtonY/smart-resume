package com.smartresume.knowledge.service;

public record ParsedDocument(
    String markdown,
    boolean degraded,
    String warning,
    Integer pageCount,
    String parser
) {
}
