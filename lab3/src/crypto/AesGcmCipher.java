package crypto;

import chat.DecryptException;
import chat.MessageCipher;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypts private messages with AES-256-GCM. The key comes from the passphrase with PBKDF2.
 * Payload = Base64( nonce (12 bytes) + ciphertext + tag (16 bytes) ).
 */
public class AesGcmCipher implements MessageCipher {
    // All peers must get the same key from the same passphrase, so the salt cannot be random per peer.
    // Trade-off: a fixed salt means one precomputed table works against every chat; the 200 000 iterations slow that down.
    private static final byte[] SALT = "lab3-lanchat-fixed-salt".getBytes(StandardCharsets.UTF_8);
    private static final int ITERATIONS = 200_000;
    private static final int KEY_BITS = 256;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public AesGcmCipher(String passphrase) {
        this.key = deriveKey(passphrase);
    }

    private static SecretKey deriveKey(String passphrase) {
        try {
            PBEKeySpec spec = new PBEKeySpec(passphrase.toCharArray(), SALT, ITERATIONS, KEY_BITS);
            byte[] bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return new SecretKeySpec(bytes, "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("cannot derive the key: " + e);
        }
    }

    @Override
    public String encrypt(String text, String header) {
        try {
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce); // a new nonce for every message: never reuse one with the same key
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(header.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[NONCE_BYTES + encrypted.length];
            System.arraycopy(nonce, 0, all, 0, NONCE_BYTES);
            System.arraycopy(encrypted, 0, all, NONCE_BYTES, encrypted.length);
            return Base64.getEncoder().encodeToString(all);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("cannot encrypt: " + e);
        }
    }

    @Override
    public String decrypt(String payload, String header) throws DecryptException {
        try {
            byte[] all = Base64.getDecoder().decode(payload);
            if (all.length < NONCE_BYTES + TAG_BITS / 8) {
                throw new DecryptException("too short");
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, NONCE_BYTES));
            cipher.updateAAD(header.getBytes(StandardCharsets.UTF_8));
            byte[] plain = cipher.doFinal(all, NONCE_BYTES, all.length - NONCE_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new DecryptException("wrong key or changed data"); // GCM tag did not match, or bad Base64
        }
    }
}
