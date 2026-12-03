package chat;

/** A private message could not be decrypted: wrong passphrase, damaged or changed data. */
public class DecryptException extends Exception {
    private static final long serialVersionUID = 1L;

    public DecryptException(String reason) {
        super(reason);
    }
}
