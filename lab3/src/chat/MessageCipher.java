package chat;

/** Encrypts and decrypts the text of private messages. */
public interface MessageCipher {
    /** Returns the encrypted text as Base64. "header" is protected too, but not hidden (see Message.header). */
    String encrypt(String text, String header);

    /** Reverses encrypt. Throws DecryptException if the key is wrong or anything was changed. */
    String decrypt(String payload, String header) throws DecryptException;
}
