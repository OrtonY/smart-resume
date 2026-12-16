package com.smartresume.system.service;

import com.smartresume.system.dto.SystemUpdateDtos.VersionResponse;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Properties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Component;

@Component
public class UpdateVersionProvider {

    private static final String FALLBACK_VERSION = "dev";
    private static final String POM_PROPERTIES_PATH = "/META-INF/maven/com.smartresume/backend/pom.properties";

    private final ObjectProvider<BuildProperties> buildPropertiesProvider;

    public UpdateVersionProvider(ObjectProvider<BuildProperties> buildPropertiesProvider) {
        this.buildPropertiesProvider = buildPropertiesProvider;
    }

    public VersionResponse current() {
        BuildProperties buildProperties = buildPropertiesProvider.getIfAvailable();
        if (buildProperties != null) {
            return new VersionResponse(
                UpdateVersionComparator.normalizeVersion(buildProperties.getVersion()),
                formatTime(buildProperties.getTime()),
                buildProperties.getArtifact() == null ? "backend" : buildProperties.getArtifact()
            );
        }

        Properties pomProperties = loadPomProperties();
        if (pomProperties != null) {
            return new VersionResponse(
                UpdateVersionComparator.normalizeVersion(pomProperties.getProperty("version")),
                null,
                pomProperties.getProperty("artifactId", "backend")
            );
        }

        return new VersionResponse(FALLBACK_VERSION, null, "backend");
    }

    private String formatTime(Instant time) {
        if (time == null) {
            return null;
        }
        return DateTimeFormatter.ISO_INSTANT.format(time.truncatedTo(ChronoUnit.SECONDS));
    }

    private Properties loadPomProperties() {
        try (InputStream stream = UpdateVersionProvider.class.getResourceAsStream(POM_PROPERTIES_PATH)) {
            if (stream == null) {
                return null;
            }
            Properties properties = new Properties();
            properties.load(stream);
            return properties;
        } catch (IOException exception) {
            return null;
        }
    }
}
