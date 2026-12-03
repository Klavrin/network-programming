package net;

/** Thrown by Connection.readLine() when a line is longer than the allowed maximum. */
public class LineTooLongException extends Exception {
    private static final long serialVersionUID = 1L;

    public LineTooLongException(int max) {
        super("line longer than " + max + " bytes");
    }
}
