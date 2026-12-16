package com.smartresume.system.service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small semver helper for comparing the running version with GitHub release tags.
 * Leading "v" and any pre-release/build suffix (for example "-SNAPSHOT") are ignored.
 */
public final class UpdateVersionComparator {

    private static final Pattern PARSE_PATTERN = Pattern.compile("^[vV]?(\\d+)\\.(\\d+)\\.(\\d+)(?:[-+].*)?$");
    private static final Pattern REQUEST_TAG_PATTERN = Pattern.compile("^v\\d+\\.\\d+\\.\\d+$");

    private UpdateVersionComparator() {
    }

    public static boolean isValidRequestTag(String tag) {
        return tag != null && REQUEST_TAG_PATTERN.matcher(tag).matches();
    }

    public static boolean isParsable(String version) {
        return parse(version) != null;
    }

    public static boolean isUpdateAvailable(String currentVersion, String latestVersion) {
        SemVer latest = parse(latestVersion);
        if (latest == null) {
            return false;
        }
        SemVer current = parse(currentVersion);
        if (current == null) {
            return true;
        }
        return latest.compareTo(current) > 0;
    }

    public static int compare(String left, String right) {
        SemVer leftVersion = parse(left);
        SemVer rightVersion = parse(right);
        if (leftVersion == null || rightVersion == null) {
            throw new IllegalArgumentException("Unsupported version format");
        }
        return leftVersion.compareTo(rightVersion);
    }

    public static String normalizeVersion(String raw) {
        if (raw == null) {
            return "dev";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return "dev";
        }
        if (REQUEST_TAG_PATTERN.matcher(trimmed).matches()) {
            return trimmed;
        }
        if (trimmed.matches("\\d+\\.\\d+\\.\\d+")) {
            return "v" + trimmed;
        }
        return trimmed;
    }

    private static SemVer parse(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher matcher = PARSE_PATTERN.matcher(raw.trim());
        if (!matcher.matches()) {
            return null;
        }
        try {
            return new SemVer(
                Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2)),
                Integer.parseInt(matcher.group(3))
            );
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private record SemVer(int major, int minor, int patch) implements Comparable<SemVer> {

        @Override
        public int compareTo(SemVer other) {
            int result = Integer.compare(major, other.major);
            if (result != 0) {
                return result;
            }
            result = Integer.compare(minor, other.minor);
            if (result != 0) {
                return result;
            }
            return Integer.compare(patch, other.patch);
        }
    }
}
