package shop;

/**
 * Anyone the shop can talk to. The shop only knows this interface, never sockets,
 * so the business logic can be used (and tested) with any kind of connection.
 */
public interface Customer {
    /** Sends one message to the customer. Must never throw. */
    void notify(String message);

    /** A short name for the log, e.g. the "ip:port" of the connection. */
    String name();
}
