package com.dis.common.exception;

/**
 * Thrown when the application cannot load, parse, or validate its
 * configuration — including YAML connection profile files, encryption key
 * setup, and Spring {@code @ConfigurationProperties} binding failures.
 *
 * <p>Error code prefix: {@code CFG_}.
 *
 * @since 1.0.0
 */
public class ConfigurationException extends DisException {

    /** Standard error code for configuration failures. */
    public static final String ERROR_CODE = "CFG_001";

    /**
     * Constructs a {@code ConfigurationException} with a message.
     *
     * @param message description of the configuration problem
     */
    public ConfigurationException(String message) {
        super(ERROR_CODE, message);
    }

    /**
     * Constructs a {@code ConfigurationException} with a message and cause.
     *
     * @param message description of the configuration problem
     * @param cause   originating exception (e.g. YAML parse error, missing env var)
     */
    public ConfigurationException(String message, Throwable cause) {
        super(ERROR_CODE, message, cause);
    }
}
