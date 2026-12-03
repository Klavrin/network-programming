import chat.Chat;
import chat.Message;
import cli.CommandLoop;
import cli.ConsoleView;
import crypto.AesGcmCipher;
import java.io.IOException;
import java.net.NetworkInterface;
import net.DatagramLog;
import net.InterfaceChooser;
import net.UdpNetwork;

/**
 * Command line entry point: reads the arguments, builds the objects and starts the chat.
 *     java -cp out Main <name> <port> <passphrase> [interface]
 */
public class Main {
    public static void main(String[] args) {
        if (args.length != 3 && args.length != 4) {
            usage();
            return;
        }
        String name = args[0];
        if (!Message.validName(name)) {
            System.out.println("Name must be 1 to " + Message.MAX_NAME + " letters, digits, _ or -");
            return;
        }
        int port = number(args[1]);
        String wantedInterface = args.length == 4 ? args[3] : null;
        try {
            run(name, port, args[2], wantedInterface);
        } catch (IOException e) {
            System.out.println("Cannot start: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void run(String name, int port, String passphrase, String wantedInterface) throws IOException {
        NetworkInterface nif = InterfaceChooser.choose(wantedInterface);
        System.out.println("Using interface " + InterfaceChooser.describe(nif) + ", group " + UdpNetwork.GROUP + ":" + port);

        DatagramLog log = new DatagramLog(name);
        ConsoleView view = new ConsoleView();
        UdpNetwork network = new UdpNetwork(port, nif);
        Chat chat = new Chat(name, network, new AesGcmCipher(passphrase), view, log);
        log.comment("start " + name + " port " + port);

        network.start(chat); // from now on datagrams reach chat.handle()
        if (!chat.join()) {
            network.close();
            log.close();
            System.exit(1);
        }
        System.out.println("You are " + name + ". Type text, /msg name text, /users, /quit (or Ctrl-D).");
        new CommandLoop(chat, view).run();

        chat.leave();
        network.close();
        log.close();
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
        System.out.println("Not a valid port: " + text);
        System.exit(1);
        return 0;
    }

    private static void usage() {
        System.out.println("Usage:");
        System.out.println("  java -cp out Main <name> <port> <passphrase> [interface]");
        System.out.println("Example: lab3/run.sh Ana 5000 secret en0");
    }
}
