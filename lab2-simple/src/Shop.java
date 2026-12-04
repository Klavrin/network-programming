import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * The shop's shared data and rules: stock, orders, the provider, deliveries and alerts.
 *
 * Several threads use this data at the same time, so it is protected by ONE lock: "lock".
 * The queue is the exception: LinkedBlockingQueue is thread-safe by itself.
 */
public class Shop {

  static final int LOW_STOCK = 5; // below this, the provider gets an ALERT

  static final Object lock = new Object(); // protects the 4 fields below
  static int[] stock = new int[3]; // how many of each product we have
  static int lastOrderId = 0;
  static ClientThread provider = null; // the connection that said PROVIDER
  static boolean[] pendingAlert = new boolean[3]; // alerts kept while no provider is connected

  static LinkedBlockingQueue<Order> queue = new LinkedBlockingQueue<>(); // orders waiting for a worker (FIFO)

  /** At start: a random amount from 10 to 50 of each product. */
  static void fillStock() {
    Random random = new Random();
    for (int i = 0; i < 3; i++) {
      stock[i] = 10 + random.nextInt(41);
    }
  }

  /** "coffee(4s)=28 tea(3s)=22 croissant(2s)=16" */
  static String menu() {
    synchronized (lock) {
      return (
        "coffee(4s)=" +
        stock[0] +
        " tea(3s)=" +
        stock[1] +
        " croissant(2s)=" +
        stock[2]
      );
    }
  }

  // ------------------------------------------------------------------ ORDER

  /** Takes the products at once and queues the order, or refuses it. Returns the answer for the client. */
  static String order(ClientThread client, int[] items) {
    String missing = "";
    int id = 0;

    synchronized (lock) {
      // check AND take under one lock: two clients cannot both get the last croissant
      for (int i = 0; i < 3; i++) {
        if (items[i] > stock[i]) {
          if (!missing.isEmpty()) {
            missing += ", ";
          }
          missing += Products.NAMES[i] + ": only " + stock[i] + " left";
        }
      }

      if (missing.isEmpty()) {
        for (int i = 0; i < 3; i++) {
          stock[i] -= items[i];
        }
        lastOrderId++;
        id = lastOrderId;
      }
    }

    if (!missing.isEmpty()) {
      Log.log(
        client.endpoint,
        "order refused (" + Products.text(items) + "): " + missing
      );
      return "REFUSED " + missing;
    }

    Order order = new Order(id, client, items);
    client.orders.removeIf(o -> o.isFinished()); // forget old orders
    client.orders.add(order); // remembered, so it can be cancelled if the client leaves
    queue.add(order); // a free worker will take it
    Log.log(
      client.endpoint,
      "order " +
        id +
        " accepted (" +
        Products.text(items) +
        "), prep " +
        order.seconds +
        "s, orders waiting: " +
        queue.size()
    );
    alertIfLow(items);
    return "ACCEPTED " + id + " " + order.seconds + "s"; // answered at once; READY comes later
  }

  /** After an order: tell the provider about every ordered product that is now below LOW_STOCK. */
  static void alertIfLow(int[] items) {
    for (int i = 0; i < 3; i++) {
      if (items[i] == 0) {
        continue;
      }
      ClientThread target;
      int left;
      synchronized (lock) {
        left = stock[i];
        if (left >= LOW_STOCK) {
          continue;
        }
        target = provider;
        if (target == null) {
          pendingAlert[i] = true; // sent when a provider connects
        }
      }
      String name = Products.NAMES[i];
      if (target == null) {
        Log.log(
          "server",
          "low stock of " + name + ", no provider connected: alert kept"
        );
      } else {
        target.send("ALERT " + name + " " + left); // outside the lock: sending can be slow
        Log.log(target.endpoint, "alert sent: " + name + " " + left);
      }
    }
  }

  // ------------------------------------------------------------------ PROVIDER and DELIVER

  /** Makes this client the provider and sends it the alerts it missed. */
  static void becomeProvider(ClientThread client) {
    List<String> alerts = new ArrayList<>();
    synchronized (lock) {
      if (provider != null && provider != client) {
        throw new IllegalArgumentException("a provider is already connected");
      }
      provider = client;
      for (int i = 0; i < 3; i++) {
        if (pendingAlert[i] && stock[i] < LOW_STOCK) {
          // only alerts that are still true
          alerts.add(Products.NAMES[i] + " " + stock[i]);
        }
        pendingAlert[i] = false;
      }
    }
    client.send("OK you are the provider");
    Log.log(client.endpoint, "became the provider");
    for (String alert : alerts) {
      client.send("ALERT " + alert);
      Log.log(client.endpoint, "alert sent: " + alert);
    }
  }

  /** Only the provider may add products to the stock. Returns the answer for the client. */
  static String deliver(ClientThread client, int[] items) {
    synchronized (lock) {
      if (provider != client) {
        throw new IllegalArgumentException("only the provider can deliver");
      }
      for (int i = 0; i < 3; i++) {
        stock[i] += items[i];
      }
    }
    Log.log(client.endpoint, "delivery (" + Products.text(items) + ")");
    return "DELIVERED " + Products.text(items);
  }

  // ------------------------------------------------------------------ a client is gone

  /** Forgets the provider role and cancels all the client's orders: their products go back to the stock. */
  static void clientLeft(ClientThread client) {
    boolean wasProvider = false;
    synchronized (lock) {
      if (provider == client) {
        provider = null;
        wasProvider = true;
      }
    }
    if (wasProvider) {
      Log.log(client.endpoint, "provider left, the shop continues");
    }
    for (Order order : client.orders) {
      if (order.cancel()) {
        // true only once, so the products go back only once
        synchronized (lock) {
          for (int i = 0; i < 3; i++) {
            stock[i] += order.items[i];
          }
        }
        Log.log(
          client.endpoint,
          "order " +
            order.id +
            " cancelled, products back in stock (" +
            Products.text(order.items) +
            ")"
        );
      }
    }
  }
}
