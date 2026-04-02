package com.dis.config.model;
import org.springframework.boot.context.properties.ConfigurationProperties;
/** Bound to the dis.connections section of application.yml. */
@ConfigurationProperties(prefix = "dis.connections")
public record ProfilesConfig(
    String profilesDir, String activeProfile, EncryptionConfig encryption
) {
    public record EncryptionConfig(boolean enabled, String algorithm, String keyEnvVar) {}
}
