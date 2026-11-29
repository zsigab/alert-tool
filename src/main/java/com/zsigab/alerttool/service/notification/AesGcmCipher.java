package com.zsigab.alerttool.service.notification;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Encrypts secrets with AES-256-GCM. The key is 32 random bytes in Base64 (setting
 * {@code alerttool.encryption.key}, environment variable {@code ALERTTOOL_ENCRYPTION_KEY}).
 * The output is {@code v1:} and Base64 of (12-byte random IV + cipher text + tag). The app does
 * not start if the key is missing or not valid.
 */
@Component
public class AesGcmCipher {

    private static final String PREFIX = "v1:";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public AesGcmCipher(@Value("${alerttool.encryption.key:}") String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalStateException(
                "ALERTTOOL_ENCRYPTION_KEY is not set. Use 32 random bytes in Base64, for example: openssl rand -base64 32");
        }
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("ALERTTOOL_ENCRYPTION_KEY is not valid Base64.", e);
        }
        if (raw.length != KEY_BYTES) {
            throw new IllegalStateException(
                "ALERTTOOL_ENCRYPTION_KEY must be " + KEY_BYTES + " bytes. It has " + raw.length + " bytes.");
        }
        this.key = new SecretKeySpec(raw, "AES");
    }

    /** Encrypts the text. Each call uses a new random IV, so the result is different each time. */
    public String encrypt(String plain) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            ByteBuffer out = ByteBuffer.allocate(iv.length + encrypted.length);
            out.put(iv).put(encrypted);
            return PREFIX + Base64.getEncoder().encodeToString(out.array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed.", e);
        }
    }

    /** Decrypts text from {@link #encrypt}. Throws {@link IllegalStateException} if the text or the key is wrong. */
    public String decrypt(String encrypted) {
        if (!encrypted.startsWith(PREFIX)) {
            throw new IllegalStateException("The encrypted value has an unknown format.");
        }
        try {
            byte[] data = Base64.getDecoder().decode(encrypted.substring(PREFIX.length()));
            if (data.length < IV_BYTES + TAG_BITS / 8) {
                throw new IllegalStateException("The encrypted value is too short.");
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES));
            return new String(cipher.doFinal(data, IV_BYTES, data.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Decryption failed. The key or the value is not correct.", e);
        }
    }
}
