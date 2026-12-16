package com.smartresume.system.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class UpdateVersionComparatorTest {

    @Test
    void comparesMajorMinorPatchNumerically() {
        assertThat(UpdateVersionComparator.compare("v1.4.0", "v1.3.4")).isPositive();
        assertThat(UpdateVersionComparator.compare("v1.10.0", "v1.9.9")).isPositive();
        assertThat(UpdateVersionComparator.compare("v1.3.4", "v1.3.4")).isZero();
        assertThat(UpdateVersionComparator.compare("v1.3.3", "v1.3.4")).isNegative();
    }

    @Test
    void ignoresLeadingVAndSnapshotSuffix() {
        assertThat(UpdateVersionComparator.compare("1.3.4-SNAPSHOT", "v1.3.4")).isZero();
        assertThat(UpdateVersionComparator.isUpdateAvailable("v1.3.4-SNAPSHOT", "v1.3.4")).isFalse();
        assertThat(UpdateVersionComparator.isUpdateAvailable("1.3.4", "v1.3.5")).isTrue();
        assertThat(UpdateVersionComparator.isUpdateAvailable("v1.3.4", "v1.3.4")).isFalse();
    }

    @Test
    void treatsUnknownCurrentVersionAsUpdateAvailable() {
        assertThat(UpdateVersionComparator.isUpdateAvailable("dev", "v1.3.4")).isTrue();
        assertThat(UpdateVersionComparator.isUpdateAvailable("v1.3.4", "not-a-tag")).isFalse();
    }

    @Test
    void validatesStrictRequestTagFormat() {
        assertThat(UpdateVersionComparator.isValidRequestTag("v1.4.0")).isTrue();
        assertThat(UpdateVersionComparator.isValidRequestTag("1.4.0")).isFalse();
        assertThat(UpdateVersionComparator.isValidRequestTag("v1.4")).isFalse();
        assertThat(UpdateVersionComparator.isValidRequestTag("v1.4.0-rc1")).isFalse();
        assertThat(UpdateVersionComparator.isValidRequestTag("v1.4.0; rm -rf /")).isFalse();
        assertThat(UpdateVersionComparator.isValidRequestTag(null)).isFalse();
    }

    @Test
    void normalizesVersionsForDisplay() {
        assertThat(UpdateVersionComparator.normalizeVersion("1.3.4")).isEqualTo("v1.3.4");
        assertThat(UpdateVersionComparator.normalizeVersion("v1.3.4")).isEqualTo("v1.3.4");
        assertThat(UpdateVersionComparator.normalizeVersion(null)).isEqualTo("dev");
    }
}
