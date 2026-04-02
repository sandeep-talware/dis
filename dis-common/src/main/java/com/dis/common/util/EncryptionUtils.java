package com.dis.common.util;

import com.dis.common.exception.ConfigurationException;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

/**
 * AES-256-GCM encryption and decryption utilities for sensitive credential storage.
 *
 * <h2>Algorithm</h2>
 * <ul>
 *   <li><strong>Cipher:</strong> AES-256 in GCM mode (authenticated encryption with
 *       associated data — AEAD).  Provides confidentiality <em>and</em> integrity.</li>
 *   <li><strong>Key derivation:</strong> PBKDF2 with HmacSHA256, 310 000 iterations
 *       (NIST recommendation as of 2023), 256-bit output key.</li>
 *   <li><strong>Salt:</strong> 16 bytes, randomly generated per encryption call.</li>
 *   <li><strong>IV:</strong> 12 bytes, randomly generated per encryption call
 *       (NIST-recommended GCM IV length).</li>
 *   <li><strong>GCM tag length:</strong> 128 bits.</li>
 * </ul>
 *
 * <h2>Ciphertext format (Base64-encoded payload)</h2>
 * <pre>
 *   [ 16 bytes salt ][ 12 bytes IV ][ N bytes GCM ciphertext + 16-byte auth tag ]
 * </pre>
 * All bytes are concatenated then Base64-encoded.
 * The salt and IV are prepended in plain (non-secret) form — this is standard
 * practice for password-based encryption.
 *
 * <h2>Usage</h2>
 * <pre>{@code
 * String appSecret = System.getenv("DIS_APP_SECRET");
 * String encrypted = EncryptionUtils.encrypt("s3cr3tpassword", appSecret);
 * String decrypted = EncryptionUtils.decrypt(encrypted, appSecret);
 * }</pre>
 *
 * @since 1.0.0
 */
public final class EncryptionUtils {

    // ── Algorithm Constants ─────────────────────────────────────────────────

    /** AES/GCM/NoPadding — the cipher transformation string. */
    private static final String CIPHER_ALGORITHM = "AES/GCM/NoPadding";

    /** AES key size in bits (256-bit = 32 bytes). */
    private static final int AES_KEY_BITS = 256;

    /** GCM authentication tag length in bits. */
    private static final int GCM_TAG_BITS = 128;

    /** GCM IV (nonce) size in bytes — NIST recommends 96 bits = 12 bytes. */
    private static final int GCM_IV_BYTES = 12;

    /** Salt size in bytes for PBKDF2 key derivation. */
    private static final int SALT_BYTES = 16;

    /** PBKDF2 iteration count — balances security and performance. */
    private static final int PBKDF2_ITERATIONS = 310_000;

    /** PBKDF2 HMAC algorithm. */
    private static final String PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256";

    /** Fixed PBKDF2 salt pepper suffix to differentiate DIS keys from other apps.
     *  This is NOT a secret — it simply ensures key-domain separation. */
    private static final byte[] KEY_DOMAIN_SUFFIX = "DIS-PLATFORM-V1".getBytes(StandardCharsets.UTF_8);

    /** Cryptographically strong random source; thread-safe. */
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private EncryptionUtils() { /* utility class */ }

    // ── Public API ──────────────────────────────────────────────────────────

    /**
     * Encrypts a plaintext string using AES-256-GCM with PBKDF2 key derivation.
     *
     * <p>Each call generates a fresh random salt and IV, so calling this method
     * twice with the same inputs produces different ciphertexts — this is the
     * correct, secure behaviour.
     *
     * @param plaintext the sensitive value to encrypt (e.g. a database password)
     * @param appSecret the application-level secret used for key derivation;
     *                  should be a high-entropy string loaded from an env var
     *                  or secret manager
     * @return Base64-encoded ciphertext in the format described in the class Javadoc
     * @throws IllegalArgumentException  if {@code plaintext} or {@code appSecret} is null/blank
     * @throws ConfigurationException    if the JVM's cryptographic providers are misconfigured
     */
    public static String encrypt(String plaintext, String appSecret) {
        requireNonBlank(plaintext,  "plaintext");
        requireNonBlank(appSecret, "appSecret");
        try {
            // 1. Generate random salt and IV
            byte[] salt = new byte[SALT_BYTES];
            byte[] iv   = new byte[GCM_IV_BYTES];
            SECURE_RANDOM.nextBytes(salt);
            SECURE_RANDOM.nextBytes(iv);

            // 2. Derive a 256-bit AES key from the app secret + salt
            SecretKey key = deriveKey(appSecret, salt);

            // 3. Encrypt with AES-256-GCM
            Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            // 4. Concatenate: salt | iv | ciphertext(+tag)
            byte[] payload = ByteBuffer.allocate(SALT_BYTES + GCM_IV_BYTES + ciphertext.length)
                .put(salt)
                .put(iv)
                .put(ciphertext)
                .array();

            return Base64.getEncoder().encodeToString(payload);

        } catch (ConfigurationException e) {
            throw e;
        } catch (Exception e) {
            throw new ConfigurationException("Encryption failed: " + e.getMessage(), e);
        }
    }

    /**
     * Decrypts a ciphertext produced by {@link #encrypt(String, String)}.
     *
     * <p>The salt and IV are extracted from the ciphertext payload — they are
     * not secret and need not be stored separately.
     *
     * @param ciphertext Base64-encoded ciphertext (from {@link #encrypt})
     * @param appSecret  the same secret used during encryption
     * @return decrypted plaintext
     * @throws IllegalArgumentException if {@code ciphertext} or {@code appSecret} is null/blank
     * @throws ConfigurationException   if decryption fails (wrong key, tampered data, etc.)
     */
    public static String decrypt(String ciphertext, String appSecret) {
        requireNonBlank(ciphertext, "ciphertext");
        requireNonBlank(appSecret,  "appSecret");
        try {
            // 1. Decode Base64 payload
            byte[] payload = Base64.getDecoder().decode(ciphertext);
            if (payload.length < SALT_BYTES + GCM_IV_BYTES + GCM_TAG_BITS / 8) {
                throw new ConfigurationException(
                    "Ciphertext is too short — expected at least "
                    + (SALT_BYTES + GCM_IV_BYTES + GCM_TAG_BITS / 8) + " bytes");
            }

            // 2. Extract salt, IV, and the encrypted bytes
            ByteBuffer buf = ByteBuffer.wrap(payload);
            byte[] salt       = new byte[SALT_BYTES];
            byte[] iv         = new byte[GCM_IV_BYTES];
            byte[] encrypted  = new byte[payload.length - SALT_BYTES - GCM_IV_BYTES];
            buf.get(salt);
            buf.get(iv);
            buf.get(encrypted);

            // 3. Re-derive the key using the extracted salt
            SecretKey key = deriveKey(appSecret, salt);

            // 4. Decrypt — GCM authentication also verifies integrity here
            Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plainBytes = cipher.doFinal(encrypted);

            return new String(plainBytes, StandardCharsets.UTF_8);

        } catch (ConfigurationException e) {
            throw e;
        } catch (Exception e) {
            throw new ConfigurationException(
                "Decryption failed — wrong key or corrupted ciphertext: " + e.getMessage(), e);
        }
    }

    // ── Private Helpers ─────────────────────────────────────────────────────

    /**
     * Derives a 256-bit AES secret key from the app secret and salt using PBKDF2.
     *
     * @param appSecret the application secret (password)
     * @param salt      the random salt bytes
     * @return derived {@link SecretKey} for AES-256
     */
    private static SecretKey deriveKey(String appSecret, byte[] salt) {
        try {
            // Combine salt with domain suffix to bind the key to this application
            byte[] combinedSalt = ByteBuffer.allocate(salt.length + KEY_DOMAIN_SUFFIX.length)
                .put(salt)
                .put(KEY_DOMAIN_SUFFIX)
                .array();

            SecretKeyFactory factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM);
            PBEKeySpec spec = new PBEKeySpec(
                appSecret.toCharArray(),
                combinedSalt,
                PBKDF2_ITERATIONS,
                AES_KEY_BITS
            );
            byte[] keyBytes = factory.generateSecret(spec).getEncoded();
            spec.clearPassword(); // zero out the password char array
            return new SecretKeySpec(keyBytes, "AES");
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new ConfigurationException(
                "Key derivation failed — JVM cryptographic provider issue: " + e.getMessage(), e);
        }
    }

    private static void requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("'" + fieldName + "' must not be null or blank");
        }
    }
}
