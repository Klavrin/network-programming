package chat;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * One chat message = one datagram. Text (UTF-8), fields separated by "|":
 *     LANCHAT1|TYPE|peerId|name|payload
 * The payload is the last field, so it may contain "|" itself (split with limit 5).
 * decode() checks everything and throws IllegalArgumentException for anything that is not a valid message.
 */
public record Message(Type type, String peerId, String name, String payload) {
    public static final int MAX_TEXT = 500;      // characters in one chat message
    public static final int MAX_DATAGRAM = 3000; // bytes: 500 characters can be 2000 UTF-8 bytes, ~2750 once encrypted + Base64
    public static final int MAX_NAME = 20;
    private static final String MAGIC = "LANCHAT1";

    public enum Type { JOIN, WELCOME, TAKEN, HEARTBEAT, LEAVE, GENERAL, PRIVATE }

    public byte[] encode() {
        String text = MAGIC + "|" + type + "|" + peerId + "|" + name + "|" + payload;
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_DATAGRAM) {
            throw new IllegalArgumentException("message too long to send (" + data.length + " bytes, limit " + MAX_DATAGRAM + ")");
        }
        return data;
    }

    public static Message decode(byte[] data) {
        if (data.length > MAX_DATAGRAM) {
            throw new IllegalArgumentException("too long (" + data.length + " bytes)");
        }
        String text = toText(data);
        if (!text.startsWith(MAGIC + "|")) {
            throw new IllegalArgumentException("not a chat message");
        }
        String[] fields = text.split("\\|", 5);
        if (fields.length != 5) {
            throw new IllegalArgumentException("wrong number of fields");
        }
        Type type = toType(fields[1]);
        if (!fields[2].matches("[0-9a-f]{8}")) {
            throw new IllegalArgumentException("bad peer id");
        }
        if (!validName(fields[3])) {
            throw new IllegalArgumentException("bad name");
        }
        if (type == Type.GENERAL) {
            checkText(fields[4]);
        }
        return new Message(type, fields[2], fields[3], fields[4]);
    }

    /** Name rule: 1 to 20 letters, digits, "_" or "-". Also keeps "|" and control characters out. */
    public static boolean validName(String name) {
        return name.matches("[A-Za-z0-9_-]{1," + MAX_NAME + "}");
    }

    /** Throws IllegalArgumentException if the text is not allowed in a chat message. */
    public static void checkText(String text) {
        if (text.isEmpty()) {
            throw new IllegalArgumentException("empty message");
        }
        if (text.codePointCount(0, text.length()) > MAX_TEXT) {
            throw new IllegalArgumentException("message too long (max " + MAX_TEXT + " characters)");
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.isISOControl(text.charAt(i))) {
                throw new IllegalArgumentException("message contains control characters");
            }
        }
    }

    /**
     * The part of a message that is not secret but must not be changed: type and sender name.
     * It is given to AES-GCM as "associated data", so a changed sender name makes decryption fail.
     */
    public static String header(Type type, String senderName) {
        return type + "|" + senderName;
    }

    private static String toText(byte[] data) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("not UTF-8 text");
        }
    }

    private static Type toType(String word) {
        try {
            return Type.valueOf(word);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown type");
        }
    }
}
