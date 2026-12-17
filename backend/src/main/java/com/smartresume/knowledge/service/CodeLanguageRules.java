package com.smartresume.knowledge.service;

import java.util.Locale;
import java.util.Set;

public final class CodeLanguageRules {

    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(
        ".java", ".kt", ".kts", ".py", ".js", ".jsx", ".mjs", ".cjs", ".ts", ".tsx",
        ".go", ".rs", ".c", ".cc", ".cpp", ".h", ".hpp", ".cs", ".rb", ".php", ".swift",
        ".scala", ".sql", ".xml", ".yaml", ".yml", ".json", ".toml", ".gradle", ".properties",
        ".md", ".markdown", ".txt", ".html", ".htm", ".css", ".scss", ".vue", ".sh", ".bash",
        ".bat", ".ps1"
    );

    private static final Set<String> IGNORED_DIRECTORIES = Set.of(
        ".git", ".svn", "node_modules", "vendor", "dist", "build", "out", "target", ".idea",
        ".vscode", "__pycache__", ".venv", "venv", ".next", "coverage", ".gradle", "bin", "obj"
    );

    private static final Set<String> SUPPORTED_BARE_FILENAMES = Set.of(
        "dockerfile", "makefile", "mvnw", "gradlew"
    );

    private CodeLanguageRules() {
    }

    public static boolean isSupportedPath(String relativePath) {
        String lower = relativePath.toLowerCase(Locale.ROOT);
        String[] segments = lower.split("/");
        for (String segment : segments) {
            if (IGNORED_DIRECTORIES.contains(segment)) {
                return false;
            }
        }
        String filename = segments[segments.length - 1];
        if (isSensitive(filename)) {
            return false;
        }
        if (SUPPORTED_BARE_FILENAMES.contains(filename)) {
            return true;
        }
        int dot = filename.lastIndexOf('.');
        return dot >= 0 && SUPPORTED_EXTENSIONS.contains(filename.substring(dot));
    }

    public static boolean isIgnoredDirectory(String name) {
        return IGNORED_DIRECTORIES.contains(name.toLowerCase(Locale.ROOT));
    }

    public static boolean isSensitive(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.startsWith(".env") || lower.equals(".npmrc") || lower.equals(".pypirc")
            || lower.equals("id_rsa") || lower.equals("id_ed25519") || lower.startsWith("id_rsa.")
            || lower.startsWith("id_ed25519.")) {
            return true;
        }
        if (lower.endsWith(".pem") || lower.endsWith(".key") || lower.endsWith(".p12")
            || lower.endsWith(".pfx") || lower.endsWith(".jks") || lower.endsWith(".keystore")) {
            return true;
        }
        return lower.contains("secret") || lower.contains("credential");
    }

    public static String detectLanguage(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        String filename = lower.substring(lower.lastIndexOf('/') + 1);
        if (filename.equals("dockerfile")) {
            return "dockerfile";
        }
        if (filename.equals("makefile")) {
            return "makefile";
        }
        int dot = filename.lastIndexOf('.');
        String ext = dot >= 0 ? filename.substring(dot) : "";
        return switch (ext) {
            case ".java" -> "java";
            case ".kt", ".kts" -> "kotlin";
            case ".py" -> "python";
            case ".js", ".jsx", ".mjs", ".cjs" -> "javascript";
            case ".ts", ".tsx" -> "typescript";
            case ".go" -> "go";
            case ".rs" -> "rust";
            case ".c", ".h" -> "c";
            case ".cc", ".cpp", ".hpp" -> "cpp";
            case ".cs" -> "csharp";
            case ".rb" -> "ruby";
            case ".php" -> "php";
            case ".swift" -> "swift";
            case ".scala" -> "scala";
            case ".sql" -> "sql";
            case ".xml" -> "xml";
            case ".yaml", ".yml" -> "yaml";
            case ".json" -> "json";
            case ".toml" -> "toml";
            case ".gradle" -> "gradle";
            case ".properties" -> "properties";
            case ".md", ".markdown" -> "markdown";
            case ".html", ".htm" -> "html";
            case ".css", ".scss" -> "css";
            case ".vue" -> "vue";
            case ".sh", ".bash" -> "shell";
            case ".bat", ".ps1" -> "shell";
            default -> "text";
        };
    }
}
