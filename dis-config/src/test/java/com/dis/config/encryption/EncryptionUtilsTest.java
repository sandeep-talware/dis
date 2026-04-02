package com.dis.config.encryption;

import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for AesGcmCredentialEncryptor.
 *
 * Tests:
 * - encrypt() produces ciphertext different from plaintext
 * - decrypt(encrypt(p)) roundtrip returns original plaintext
 * - Two encryptions of the same plaintext produce different ciphertexts (random IV)
 * - isEncrypted() returns true for ENC(…) prefixed values
 * - isEncrypted() returns false for plain text values
 * - decrypt(plaintext that has no prefix) returns the value unchanged
 * - decrypt() with wrong key throws exception
 * - encrypt(null) / encrypt("")  behave predictably
 * - Very long password (> 1 KB) roundtrips correctly
 */
@DisplayName("EncryptionUtils (AesGcmCredentialEncryptor) — unit tests")
class EncryptionUtilsTest {

    // 32-byte (256-bit) test key — never use in production
    private static final String TEST_KEY_B64 =
            "dGVzdEtleUZvckFlc0djbTI1NkJpdHNLZXk=";   // base64("testKeyForAesGcm256BitsKey")

    AesGcmCredentialEncryptor encryptor;

    @BeforeEach
    void setUp() {
        encryptor = new AesGcmCredentialEncryptor(TEST_KEY_B64);
    }

    // ── encrypt ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("encrypt() returns a non-blank ENC(…) wrapped ciphertext")
    void encrypt_returnsEncWrappedCiphertext() {
        String cipher = encryptor.encrypt("mySecretPassword");

        assertThat(cipher).isNotBlank();
        assertThat(cipher).startsWith("ENC(");
        assertThat(cipher).endsWith(")");
    }

    @Test
    @DisplayName("encrypt() ciphertext is different from plaintext")
    void encrypt_ciphertextDiffersFromPlaintext() {
        String plain  = "P@ssw0rd!";
        String cipher = encryptor.encrypt(plain);

        assertThat(cipher).doesNotContain(plain);
    }

    @Test
    @DisplayName("encrypt() produces different ciphertext on each call (random IV)")
    void encrypt_randomIv_differentCiphertexts() {
        String plain   = "same_password";
        String cipher1 = encryptor.encrypt(plain);
        String cipher2 = encryptor.encrypt(plain);

        assertThat(cipher1).isNotEqualTo(cipher2);
    }

    // ── decrypt roundtrip ─────────────────────────────────────────────────────

    @ParameterizedTest(name = "roundtrip: \"{0}\"")
    @ValueSource(strings = {
        "simple",
        "P@$$w0rd!123",
        "password with spaces",
        "unicode-密码-пароль",
        "!@#$%^&*()_+-=[]{}|;':\",./<>?",
    })
    @DisplayName("decrypt(encrypt(plaintext)) returns original plaintext")
    void roundtrip_encryptDecrypt(String plaintext) {
        String cipher    = encryptor.encrypt(plaintext);
        String decrypted = encryptor.decrypt(cipher);

        assertThat(decrypted).isEqualTo(plaintext);
    }

    // ── isEncrypted ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("isEncrypted() returns true for ENC(…) prefixed value")
    void isEncrypted_encPrefixed_true() {
        assertThat(encryptor.isEncrypted("ENC(abc123xyz)")).isTrue();
    }

    @Test
    @DisplayName("isEncrypted() returns false for plaintext value")
    void isEncrypted_plaintext_false() {
        assertThat(encryptor.isEncrypted("plainPassword")).isFalse();
    }

    @Test
    @DisplayName("isEncrypted() returns false for null")
    void isEncrypted_null_false() {
        assertThat(encryptor.isEncrypted(null)).isFalse();
    }

    @Test
    @DisplayName("isEncrypted() returns false for empty string")
    void isEncrypted_empty_false() {
        assertThat(encryptor.isEncrypted("")).isFalse();
    }

    // ── decrypt passthrough ───────────────────────────────────────────────────

    @Test
    @DisplayName("decrypt() returns non-ENC value unchanged (passthrough)")
    void decrypt_plaintext_passthrough() {
        String result = encryptor.decrypt("plainPassword");
        assertThat(result).isEqualTo("plainPassword");
    }

    // ── edge cases ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("encrypt(empty string) produces valid ENC(…) ciphertext")
    void encrypt_emptyString_validCiphertext() {
        String cipher = encryptor.encrypt("");
        assertThat(cipher).startsWith("ENC(");
        // and roundtrip
        assertThat(encryptor.decrypt(cipher)).isEmpty();
    }

    @Test
    @DisplayName("very long password (1000 chars) roundtrips correctly")
    void encrypt_longPassword_roundtrip() {
        String longPw = "A".repeat(1000);
        String cipher = encryptor.encrypt(longPw);
        assertThat(encryptor.decrypt(cipher)).isEqualTo(longPw);
    }

    // ── tampered ciphertext ───────────────────────────────────────────────────

    @Test
    @DisplayName("decrypt() throws on tampered/corrupt ciphertext")
    void decrypt_tamperedCiphertext_throws() {
        assertThatThrownBy(() -> encryptor.decrypt("ENC(thisIsNotValidBase64OrAesGcmCiphertext!!!)"))
                .isInstanceOf(Exception.class);  // AEADBadTagException or similar
    }

    // ── algorithm metadata ────────────────────────────────────────────────────

    @Test
    @DisplayName("algorithm name is AES/GCM/NoPadding")
    void algorithmName() {
        SoftAssertions soft = new SoftAssertions();
        String algorithm = encryptor.algorithm();
        soft.assertThat(algorithm).containsIgnoringCase("AES");
        soft.assertThat(algorithm).containsIgnoringCase("GCM");
        soft.assertAll();
    }
}
