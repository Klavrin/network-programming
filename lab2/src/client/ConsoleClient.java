package client;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Scanner;
import net.Connection;
import net.LineTooLongException;

/**
 * Interactive console program for the "client" and "provider" roles.
 * One thread prints everything the server sends (as soon as it arrives),
 * the main thread reads what the user types and sends it.
 */
public class ConsoleClient {
  private final String host;
  private final int port;
  private final boolean provider;
  private volatile boolean quitting = false; // true when WE close the connection (no "server gone" message)

  public ConsoleClient(String host, int port, boolean provider) {
    this.host = host;
    this.port = port;
    this.provider = provider;
  }

  public void run() {
    Connection connection = connect();
    if (connection == null) {
      return;
    }
    System.out.println("Connected to " + host + ":" + port + ". Commands: MENU, ORDER coffee 1 tea 2, "
        + "DELIVER coffee 10 (provider only). Ctrl-D to quit.");

    Thread receiver = new Thread(() -> printServerMessages(connection), "receiver");
    receiver.setDaemon(true);
    receiver.start();

    if (provider) {
      send(connection, "PROVIDER"); // tell the server who we are
    }
    readKeyboard(connection);
    quitting = true;
    connection.close();
  }

  private Connection connect() {
    try {
      Socket socket = new Socket();
      socket.connect(new InetSocketAddress(host, port), 5000);
      return new Connection(socket);
    } catch (IOException e) {
      System.out.println("Cannot connect to " + host + ":" + port + " (" + e.getMessage() + ")");
      return null;
    }
  }

  /**
   * Runs in its own thread, so messages show up even while the user is typing.
   */
  private void printServerMessages(Connection connection) {
    while (true) {
      try {
        String line = connection.readLine();
        if (line == null) {
          break;
        }
        System.out.println("server> " + line);
      } catch (LineTooLongException e) {
        System.out.println("(received a line that is too long, skipped)");
      } catch (IOException e) {
        break;
      }
    }
    if (!quitting) {
      System.out.println("Server disconnected.");
    }
    System.exit(0); // the main thread may be blocked waiting for keyboard input
  }

  private void readKeyboard(Connection connection) {
    Scanner keyboard = new Scanner(System.in);
    while (keyboard.hasNextLine()) {
      String line = keyboard.nextLine();
      if (!line.isBlank()) {
        send(connection, line);
      }
    }
  }

  private void send(Connection connection, String line) {
    try {
      connection.send(line);
    } catch (IOException e) {
      System.out.println("Cannot send, server is gone.");
      System.exit(0);
    }
  }
}
