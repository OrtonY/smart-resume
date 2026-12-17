package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CodeLanguageRulesTest {

    @Test
    void ignoresBuildOutputsSensitiveFilesAndMissingExtensions() {
        assertThat(CodeLanguageRules.isSupportedPath("backend/src/main/java/Demo.java")).isTrue();
        assertThat(CodeLanguageRules.isSupportedPath("frontend/src/App.tsx")).isTrue();
        assertThat(CodeLanguageRules.isSupportedPath("node_modules/pkg/index.js")).isFalse();
        assertThat(CodeLanguageRules.isSupportedPath("backend/target/classes/A.class")).isFalse();
        assertThat(CodeLanguageRules.isSupportedPath(".env")).isFalse();
        assertThat(CodeLanguageRules.isSupportedPath("backend/src/main/resources/.env")).isFalse();
        assertThat(CodeLanguageRules.isSupportedPath("config/application-secret.yml")).isFalse();
        assertThat(CodeLanguageRules.isSupportedPath("certs/server.key")).isFalse();
        assertThat(CodeLanguageRules.isSupportedPath("binary.jar")).isFalse();
    }

    @Test
    void detectsLanguages() {
        assertThat(CodeLanguageRules.detectLanguage("A.java")).isEqualTo("java");
        assertThat(CodeLanguageRules.detectLanguage("cache.py")).isEqualTo("python");
        assertThat(CodeLanguageRules.detectLanguage("src/App.tsx")).isEqualTo("typescript");
        assertThat(CodeLanguageRules.detectLanguage("Dockerfile")).isEqualTo("dockerfile");
    }
}
