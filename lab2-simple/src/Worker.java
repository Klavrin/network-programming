public class Worker extends Thread {

  int number;

  Worker(int number) {
    this.number = number;
    setDaemon(true); // do not keep the program alive on its own
  }

  @Override
  public void run() {
    while (true) {
      Order order;
      try {
        order = Shop.queue.take(); // waits until there is an order (oldest first)
      } catch (InterruptedException e) {
        return;
      }

      String who = order.client.endpoint;
      Log.log(
        who,
        "worker " +
          number +
          " starts order " +
          order.id +
          " (" +
          order.seconds +
          "s)"
      );

      if (order.prepare()) {
        order.client.send("READY " + order.id);
        Log.log(who, "order " + order.id + " ready (worker " + number + ")");
      } else {
        Log.log(
          who,
          "worker " + number + " stops order " + order.id + " (cancelled)"
        );
      }
    }
  }
}
