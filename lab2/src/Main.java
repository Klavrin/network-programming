import client.ConsoleClient;
import java.io.IOException;
import server.ServerApp;

public class Main {

  public static void main(String[] args) throws IOException {
    // check if the arguments were provided
    if (args.length == 0) {
      usage();
      return;
    }

    String role = args[0];

    if (role.equals("server") && (args.length == 2 || args.length == 3)) {
      int port = number(args[1]);
      // if there's a third arg, use it as the nr of workers
      int workers =
        args.length == 3
          ? number(args[2])
          : Runtime.getRuntime().availableProcessors();

      ServerApp.run(port, workers);
    } else if (
      (role.equals("client") || role.equals("provider")) && args.length == 3
    ) {
      new ConsoleClient(
        args[1],
        number(args[2]),
        role.equals("provider")
      ).run();
    } else {
      usage();
    }
  }

  private static int number(String text) {
    try {
      int value = Integer.parseInt(text);
      if (value > 0 && value <= 65535) {
        return value;
      }
    } catch (NumberFormatException e) {
      // fall through to the message below
    }
    System.out.println("Not a valid number: " + text);
    System.exit(1);
    return 0;
  }

  private static void usage() {
    System.out.println("Usage:");
    System.out.println("  java -cp out Main server <port> [workers]");
    System.out.println("  java -cp out Main client <host> <port>");
    System.out.println("  java -cp out Main provider <host> <port>");
  }
}
