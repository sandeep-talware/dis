package com.dis.config.encryption;
/** AES-256-GCM encryption/decryption for stored database credentials. */
public interface CredentialEncryptor {
    String encrypt(String plaintext);
    String decrypt(String encryptedValue);
    boolean isEncrypted(String value);
}
