package com.dis.config.encryption;
import com.dis.common.exceptions.ConfigException;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.stereotype.Component;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.security.Security;
import java.util.Base64;
/**
 * AES-256-GCM implementation. Key loaded from DIS_ENCRYPTION_KEY env var.
 * IV is randomly generated per encryption and prepended to ciphertext.
 */
@Slf4j
@Component
public class AesGcmCredentialEncryptor implements CredentialEncryptor {
    private static final String ALGORITHM   = "AES/GCM/NoPadding";
    private static final int    GCM_TAG_LEN = 128;
    private static final int    IV_LEN      = 12;
    private static final String ENC_PREFIX  = "ENC(";
    private static final String ENC_SUFFIX  = ")";
    static { Security.addProvider(new BouncyCastleProvider()); }
    private final SecretKeySpec secretKey;
    public AesGcmCredentialEncryptor() {
        String keyEnv = System.getenv("DIS_ENCRYPTION_KEY");
        if (keyEnv == null || keyEnv.isBlank()) {
            log.warn("DIS_ENCRYPTION_KEY not set — encryption disabled");
            this.secretKey = null; return;
        }
        byte[] keyBytes = Base64.getDecoder().decode(keyEnv);
        if (keyBytes.length != 32) throw new ConfigException("DIS_ENCRYPTION_KEY must be 32-byte Base64 (AES-256)");
        this.secretKey = new SecretKeySpec(keyBytes, "AES");
    }
    @Override
    public String encrypt(String plaintext) {
        ensureKey();
        try {
            byte[] iv = new byte[IV_LEN]; new SecureRandom().nextBytes(iv);
            Cipher c = Cipher.getInstance(ALGORITHM, "BC");
            c.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_LEN, iv));
            byte[] ct = c.doFinal(plaintext.getBytes());
            byte[] out = new byte[IV_LEN + ct.length];
            System.arraycopy(iv, 0, out, 0, IV_LEN);
            System.arraycopy(ct, 0, out, IV_LEN, ct.length);
            return ENC_PREFIX + Base64.getEncoder().encodeToString(out) + ENC_SUFFIX;
        } catch (Exception e) { throw new ConfigException("Encryption failed", e); }
    }
    @Override
    public String decrypt(String val) {
        ensureKey();
        if (!isEncrypted(val)) return val;
        try {
            byte[] ivAndCt = Base64.getDecoder().decode(val.substring(ENC_PREFIX.length(), val.length() - ENC_SUFFIX.length()));
            byte[] iv = new byte[IV_LEN]; byte[] ct = new byte[ivAndCt.length - IV_LEN];
            System.arraycopy(ivAndCt, 0, iv, 0, IV_LEN);
            System.arraycopy(ivAndCt, IV_LEN, ct, 0, ct.length);
            Cipher c = Cipher.getInstance(ALGORITHM, "BC");
            c.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_LEN, iv));
            return new String(c.doFinal(ct));
        } catch (Exception e) { throw new ConfigException("Decryption failed", e); }
    }
    @Override public boolean isEncrypted(String v) { return v != null && v.startsWith(ENC_PREFIX) && v.endsWith(ENC_SUFFIX); }
    private void ensureKey() { if (secretKey == null) throw new ConfigException("DIS_ENCRYPTION_KEY not configured"); }
}
