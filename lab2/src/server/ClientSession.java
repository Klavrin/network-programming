package server;

import java.io.IOException;
import java.util.Locale;
import net.Connection;
import net.LineTooLongException;
import shop.CoffeeShop;
import shop.Customer;
import shop.Items;

/**
 * The conversation with ONE connected client or provider: reads command lines,
 * calls the shop, writes replies. Translates between the text protocol and the shop.
 */
public class ClientSession implements Customer {
    private final Connection connection;
    private final CoffeeShop shop;
    private final Log log;

    public ClientSession(Connection connection, CoffeeShop shop, Log log) {
        this.connection = connection;
        this.shop = shop;
        this.log = log;
    }

    @Override
    public String name() {
        return connection.endpoint();
    }

    /** Used by the session itself and by worker threads (READY) and the shop (ALERT). */
    @Override
    public void notify(String message) {
        try {
            connection.send(message);
        } catch (IOException e) {
            // the read loop will notice the broken connection and clean up
        }
    }

    public void run() {
        log.log(name(), "connected");
        try {
            readCommands();
        } finally {
            shop.customerLeft(this); // cancel its orders, forget the provider role
            connection.close();
            log.log(name(), "disconnected");
        }
    }

    private void readCommands() {
        while (true) {
            String line;
            try {
                line = connection.readLine();
            } catch (LineTooLongException e) {
                error("line too long (max " + Connection.MAX_LINE + " bytes)");
                continue; // the rest of that line was already discarded
            } catch (IOException e) {
                log.log(name(), "connection lost: " + e.getMessage());
                return;
            }
            if (line == null) {
                return; // the other side closed the connection
            }
            handleLine(line);
        }
    }

    /** Any problem with one line becomes an ERROR reply; it never ends the session. */
    private void handleLine(String line) {
        try {
            runCommand(line);
        } catch (IllegalArgumentException e) {
            error(e.getMessage());
        } catch (RuntimeException e) {
            error("internal error");
            log.log(name(), "unexpected exception: " + e);
        }
    }

    private void runCommand(String line) {
        String[] words = line.trim().split("\\s+");
        String command = words[0].toUpperCase(Locale.ROOT);
        if (command.equals("MENU")) {
            noArguments(words);
            notify("MENU " + shop.menu());
        } else if (command.equals("ORDER")) {
            notify(shop.order(this, Items.parse(words, 1)));
        } else if (command.equals("PROVIDER")) {
            noArguments(words);
            shop.setProvider(this);
        } else if (command.equals("DELIVER")) {
            notify(shop.deliver(this, Items.parse(words, 1)));
        } else {
            throw new IllegalArgumentException("unknown command (use MENU, ORDER, PROVIDER, DELIVER)");
        }
    }

    private void noArguments(String[] words) {
        if (words.length != 1) {
            throw new IllegalArgumentException(words[0].toUpperCase(Locale.ROOT) + " takes no arguments");
        }
    }

    private void error(String reason) {
        notify("ERROR " + reason);
        log.log(name(), "error: " + reason);
    }
}
