package net;

/** What to do with a new connection. TcpServer calls it in its own thread, one per connection. */
public interface ConnectionHandler {
    void handle(Connection connection);
}
